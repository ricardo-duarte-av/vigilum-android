package pt.aguiarvieira.vigilum.data.sync

import androidx.room.withTransaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.db.EntryEntity
import pt.aguiarvieira.vigilum.data.db.FolderEntity
import pt.aguiarvieira.vigilum.data.db.PendingChange
import pt.aguiarvieira.vigilum.data.db.SubscriptionEntity
import pt.aguiarvieira.vigilum.data.db.SyncStateEntity
import pt.aguiarvieira.vigilum.data.db.VigilumDatabase
import pt.aguiarvieira.vigilum.net.ApiEntry
import pt.aguiarvieira.vigilum.net.ApiException
import pt.aguiarvieira.vigilum.net.ApiSync
import pt.aguiarvieira.vigilum.net.VigilumApi
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Running : SyncStatus
    data class Failed(val offline: Boolean, val message: String) : SyncStatus
}

/**
 * Keeps an account's database in step with the server: sends the outbox,
 * then applies /sync pages. One sync at a time per engine.
 */
class SyncEngine(
    private val api: VigilumApi,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /** Sends the outbox and syncs. Returns false if it failed (see [status]). */
    suspend fun sync(account: Account, db: VigilumDatabase): Boolean = mutex.withLock {
        _status.value = SyncStatus.Running
        try {
            flushOutbox(account, db)
            pull(account, db)
            db.entries().prune(now() - RETENTION_MS)
            _status.value = SyncStatus.Idle
            true
        } catch (e: ApiException) {
            _status.value = SyncStatus.Failed(offline = false, message = e.serverMessage.ifBlank { "HTTP ${e.status}" })
            false
        } catch (e: IOException) {
            _status.value = SyncStatus.Failed(offline = true, message = e.message.orEmpty())
            false
        } catch (e: CancellationException) {
            _status.value = SyncStatus.Idle
            throw e
        } catch (e: Exception) {
            // An answer we could not read, or a database error: report it,
            // never crash the app from a background sync.
            _status.value = SyncStatus.Failed(offline = false, message = e.message ?: e.javaClass.simpleName)
            false
        }
    }

    /** Runs [block] while no sync runs, e.g. to delete an account's database. */
    suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

    /** Sends only the outbox (after a tap); a full sync follows later. */
    suspend fun flush(account: Account, db: VigilumDatabase): Boolean = mutex.withLock {
        try {
            flushOutbox(account, db)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false // network, server or database trouble; retried later
        }
    }

    private suspend fun flushOutbox(account: Account, db: VigilumDatabase) {
        val outbox = db.outbox()
        for (op in outbox.markAlls()) {
            api.markAllRead(account.apiBase, op.feedId, op.folderId, op.starredOnly, op.upTo)
            outbox.deleteMarkAll(op.id)
        }
        for (v in outbox.feedViews()) {
            try {
                api.setSubscriptionView(account.apiBase, v.subscriptionId, v.view)
            } catch (e: ApiException) {
                if (e.status !in 400..499 || e.status == 401 || e.status == 429) throw e
            }
            outbox.deleteFeedView(v.subscriptionId, v.view)
        }
        val changes = outbox.changes()
        // Group by (field, value) so each group is one request.
        for ((key, group) in changes.groupBy { it.field to it.value }) {
            for (chunk in group.chunked(MAX_IDS)) {
                val ids = chunk.map { it.entryId }
                try {
                    when (key.first) {
                        PendingChange.FIELD_READ -> api.updateEntries(account.apiBase, ids, read = key.second)
                        else -> api.updateEntries(account.apiBase, ids, starred = key.second)
                    }
                } catch (e: ApiException) {
                    // A change the server refuses for good (e.g. the article
                    // is gone) must not block the queue forever.
                    if (e.status !in 400..499 || e.status == 401 || e.status == 429) throw e
                }
                // Only drop changes that were not replaced meanwhile.
                db.withTransaction { chunk.forEach { outbox.deleteIfUnchanged(it.entryId, it.field, it.createdAt) } }
            }
        }
    }

    private suspend fun pull(account: Account, db: VigilumDatabase) {
        var cursor = db.syncState().get()?.cursor
        var first = true
        var pages = 0
        do {
            val page = api.sync(account.apiBase, cursor, PAGE_SIZE, content = true)
            apply(db, page.sync, clear = page.sync.full && first, serverTime = page.serverTime)
            cursor = page.sync.cursor
            first = false
            pages++
        } while (page.sync.more && pages < MAX_PAGES)
    }

    private suspend fun apply(db: VigilumDatabase, s: ApiSync, clear: Boolean, serverTime: Long) = db.withTransaction {
        val feeds = db.feeds()
        val entries = db.entries()
        if (clear) {
            entries.clear()
            feeds.clearSubscriptions()
            feeds.clearFolders()
        }
        if (s.deleted.folders.isNotEmpty()) {
            feeds.unfileFolders(s.deleted.folders)
            feeds.deleteFolders(s.deleted.folders)
        }
        if (s.deleted.subscriptions.isNotEmpty()) {
            val feedIds = feeds.feedIdsOf(s.deleted.subscriptions)
            feeds.deleteSubscriptions(s.deleted.subscriptions)
            if (feedIds.isNotEmpty()) entries.deleteUnstarredOfFeeds(feedIds)
        }
        if (s.deleted.entries.isNotEmpty()) entries.delete(s.deleted.entries)

        feeds.upsertFolders(s.folders.map { FolderEntity(it.id, it.name, it.position) })
        feeds.upsertSubscriptions(s.subscriptions.map {
            SubscriptionEntity(
                id = it.id, feedId = it.feedId, folderId = it.folderId, title = it.title, customTitle = it.customTitle,
                feedUrl = it.feedUrl, siteUrl = it.siteUrl, icon = it.icon, push = it.push,
                lastSuccessAt = it.lastSuccessAt, errorCount = it.errorCount, lastError = it.lastError,
                viewApp = it.viewApp,
            )
        })
        for (v in db.outbox().feedViews()) feeds.setViewApp(v.subscriptionId, v.view)
        entries.upsert(s.entries.map { it.toEntity() })

        // Changes the user made that the server has not seen yet win.
        val pending = db.outbox().changes()
        if (pending.isNotEmpty()) {
            val at = now()
            for ((key, group) in pending.groupBy { it.field to it.value }) {
                val ids = group.map { it.entryId }
                if (key.first == PendingChange.FIELD_READ) entries.setRead(ids, key.second, at)
                else entries.setStarred(ids, key.second, at)
            }
        }
        db.syncState().put(SyncStateEntity(cursor = s.cursor, serverTime = serverTime, lastSyncAt = now()))
    }

    private fun ApiEntry.toEntity() = EntryEntity(
        id = id, feedId = feedId, feedTitle = feed, url = url, title = title, author = author, summary = summary,
        content = content, image = image, icon = icon, enclosures = enclosures?.toString() ?: "[]",
        publishedAt = publishedAt, read = read, starred = starred, readAt = readAt, starredAt = starredAt,
        updatedAt = updatedAt,
    )

    companion object {
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 50
        const val MAX_IDS = 1000
        /** Read, unstarred articles older than this are removed locally. */
        const val RETENTION_MS = 14L * 24 * 60 * 60 * 1000
    }
}
