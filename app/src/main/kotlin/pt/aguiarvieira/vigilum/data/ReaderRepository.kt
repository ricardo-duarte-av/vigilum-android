package pt.aguiarvieira.vigilum.data

import androidx.room.withTransaction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.db.DatabaseProvider
import pt.aguiarvieira.vigilum.data.db.EntryEntity
import pt.aguiarvieira.vigilum.data.db.EntryListItem
import pt.aguiarvieira.vigilum.data.db.FolderEntity
import pt.aguiarvieira.vigilum.data.db.PendingChange
import pt.aguiarvieira.vigilum.data.db.PendingFeedView
import pt.aguiarvieira.vigilum.data.db.PendingMarkAll
import pt.aguiarvieira.vigilum.data.db.SubscriptionEntity
import pt.aguiarvieira.vigilum.data.db.VigilumDatabase

/** What an article list shows. */
@Serializable
sealed interface Source {
    @Serializable data object All : Source
    @Serializable data object Starred : Source
    @Serializable data class Folder(val id: Long, val name: String) : Source
    @Serializable data class Feed(val feedId: Long, val name: String) : Source
}

/** [latest]: the feed's newest article, shown on its card. */
data class FeedItem(val subscription: SubscriptionEntity, val unread: Int, val latest: EntryListItem? = null)
data class FolderItem(val folder: FolderEntity, val feeds: List<FeedItem>) {
    val unread: Int get() = feeds.sumOf { it.unread }
    val latest: EntryListItem? get() = feeds.mapNotNull { it.latest }.maxByOrNull { it.publishedAt }
}

/** The sources screen: totals, folders with their feeds, and feeds in no folder. */
data class SourcesOverview(
    val unread: Int,
    val starred: Int,
    val folders: List<FolderItem>,
    val unfiled: List<FeedItem>,
    val latest: EntryListItem? = null,
    val latestStarred: EntryListItem? = null,
) {
    val isEmpty: Boolean get() = folders.isEmpty() && unfiled.isEmpty()
}

/** Undo information for a "mark all as read". */
data class MarkAllUndo(val ids: List<Long>, val opId: Long)

/**
 * What the screens read and do, on the current account's database. Changes
 * apply locally at once and go to the outbox; [onLocalChange] asks for them
 * to be sent soon.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderRepository(
    private val account: StateFlow<Account?>,
    private val databases: DatabaseProvider,
    private val onLocalChange: () -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** The current account's database, following sign-in and sign-out. */
    private val db: Flow<VigilumDatabase?> = account.map { it?.id }.distinctUntilChanged().map { id -> id?.let(databases::get) }

    private fun current(): VigilumDatabase? = account.value?.let { databases.get(it.id) }

    val overview: Flow<SourcesOverview> = db.flatMapLatest { db ->
        if (db == null) return@flatMapLatest flowOf(SourcesOverview(0, 0, emptyList(), emptyList()))
        val totals = combine(db.entries().unreadTotal(), db.entries().starredTotal(), db.entries().latestStarred()) { u, s, ls ->
            Triple(u, s, ls)
        }
        combine(
            db.feeds().folders(), db.feeds().subscriptions(), db.entries().unreadByFeed(), db.entries().latestByFeed(), totals,
        ) { folders, subs, counts, latest, (unread, starred, latestStarred) ->
            val byFeed = counts.associate { it.feedId to it.unread }
            val latestByFeed = latest.associateBy { it.feedId }
            val items = subs.map { FeedItem(it, byFeed[it.feedId] ?: 0, latestByFeed[it.feedId]) }
            val folderIds = folders.map { it.id }.toSet()
            SourcesOverview(
                unread = unread,
                starred = starred,
                folders = folders.map { f -> FolderItem(f, items.filter { it.subscription.folderId == f.id }) },
                unfiled = items.filter { it.subscription.folderId == null || it.subscription.folderId !in folderIds },
                latest = latest.maxByOrNull { it.publishedAt },
                latestStarred = latestStarred,
            )
        }
    }

    fun entries(source: Source, unreadOnly: Boolean): Flow<List<EntryListItem>> = db.flatMapLatest { db ->
        if (db == null) return@flatMapLatest emptyFlow()
        val dao = db.entries()
        when (source) {
            Source.All -> dao.all(unreadOnly)
            Source.Starred -> dao.starred()
            is Source.Folder -> dao.byFolder(source.id, unreadOnly)
            is Source.Feed -> dao.byFeed(source.feedId, unreadOnly)
        }
    }

    /**
     * The articles a reader pages through when opened from [source]: the
     * list's order, unread ones only if [unreadOnly], always with [include].
     */
    suspend fun pagerIds(source: Source, unreadOnly: Boolean, include: Long): List<Long> {
        val all = entries(source, unreadOnly = false).first()
        val ids = all.filter { !unreadOnly || !it.read || it.id == include }.map { it.id }
        return if (include in ids) ids else listOf(include) + ids
    }

    fun entry(id: Long): Flow<EntryEntity?> = db.flatMapLatest { it?.entries()?.entry(id) ?: flowOf(null) }

    suspend fun setRead(ids: List<Long>, read: Boolean) = change(ids, PendingChange.FIELD_READ, read)

    suspend fun setStarred(id: Long, starred: Boolean) = change(listOf(id), PendingChange.FIELD_STARRED, starred)

    /** The layout a feed is set to in the app; null when it has none. */
    /** A feed's icon path ("" when it has none). */
    fun feedIcon(feedId: Long): Flow<String> = db.flatMapLatest { db ->
        db?.feeds()?.subscriptionOf(feedId)?.map { it?.icon.orEmpty() } ?: flowOf("")
    }.distinctUntilChanged()

    fun feedLayout(feedId: Long): Flow<ListLayout?> = db.flatMapLatest { db ->
        db?.feeds()?.subscriptionOf(feedId)?.map { it?.viewApp?.let(ListLayout::fromApi) } ?: flowOf(null)
    }.distinctUntilChanged()

    /** Sets a feed's layout in the app (null: follow the app's), here and on the server. */
    suspend fun setFeedLayout(feedId: Long, layout: ListLayout?) {
        val db = current() ?: return
        val sub = db.feeds().subscriptionOf(feedId).first() ?: return
        val view = layout?.apiName.orEmpty()
        db.withTransaction {
            db.feeds().setViewApp(sub.id, view)
            db.outbox().putFeedView(PendingFeedView(sub.id, view))
        }
        onLocalChange()
    }

    private suspend fun change(ids: List<Long>, field: String, value: Boolean) {
        val db = current() ?: return
        if (ids.isEmpty()) return
        val at = now()
        db.withTransaction {
            if (field == PendingChange.FIELD_READ) db.entries().setRead(ids, value, at)
            else db.entries().setStarred(ids, value, at)
            db.outbox().put(ids.map { PendingChange(it, field, value, at) })
        }
        onLocalChange()
    }

    /**
     * Marks the unread articles of [source] read, only those the server had at
     * the last sync. Returns what [undoMarkAll] needs.
     */
    suspend fun markAllRead(source: Source): MarkAllUndo? {
        val db = current() ?: return null
        val (feedId, folderId, starred) = when (source) {
            Source.All -> Triple(0L, 0L, false)
            Source.Starred -> Triple(0L, 0L, true)
            is Source.Folder -> Triple(0L, source.id, false)
            is Source.Feed -> Triple(source.feedId, 0L, false)
        }
        val undo = db.withTransaction {
            val ids = db.entries().unreadIds(feedId, folderId, starred)
            if (ids.isEmpty()) return@withTransaction null
            val upTo = db.syncState().get()?.serverTime ?: now()
            db.entries().setRead(ids, true, now())
            db.outbox().dropReadChanges(ids)
            val op = db.outbox().putMarkAll(PendingMarkAll(feedId = feedId, folderId = folderId, starredOnly = starred, upTo = upTo, createdAt = now()))
            MarkAllUndo(ids, op)
        }
        if (undo != null) onLocalChange()
        return undo
    }

    /** Undoes a mark-all: cancelled if not sent yet, else the articles are marked unread again. */
    suspend fun undoMarkAll(undo: MarkAllUndo) {
        val db = current() ?: return
        val cancelled = db.outbox().deleteMarkAll(undo.opId) > 0
        if (cancelled) {
            db.entries().setRead(undo.ids, false, now())
        } else {
            setRead(undo.ids, false)
        }
    }
}
