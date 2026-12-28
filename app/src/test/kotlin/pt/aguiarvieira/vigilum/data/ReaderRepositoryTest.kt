package pt.aguiarvieira.vigilum.data

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.db.DatabaseProvider
import pt.aguiarvieira.vigilum.data.db.EntryEntity
import pt.aguiarvieira.vigilum.data.db.FolderEntity
import pt.aguiarvieira.vigilum.data.db.PendingChange
import pt.aguiarvieira.vigilum.data.db.PendingFeedView
import pt.aguiarvieira.vigilum.data.db.SubscriptionEntity
import pt.aguiarvieira.vigilum.data.db.SyncStateEntity
import pt.aguiarvieira.vigilum.data.db.VigilumDatabase
import pt.aguiarvieira.vigilum.testing.testAccount

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderRepositoryTest {
    private val account = MutableStateFlow<Account?>(testAccount("https://vigilum.example/api/v1"))
    private lateinit var databases: DatabaseProvider
    private lateinit var db: VigilumDatabase
    private lateinit var repo: ReaderRepository
    private var flushes = 0

    @Before
    fun setUp() = runTest {
        databases = DatabaseProvider(ApplicationProvider.getApplicationContext(), inMemory = true)
        db = databases.get("a")
        repo = ReaderRepository(account, databases, onLocalChange = { flushes++ }, now = { 777 })
        db.feeds().upsertFolders(listOf(FolderEntity(1, "Tech", 0)))
        db.feeds().upsertSubscriptions(listOf(sub(5, feedId = 10, folderId = 1), sub(6, feedId = 20, folderId = null)))
        db.entries().upsert(listOf(entry(1, 10), entry(2, 10), entry(3, 20), entry(4, 20, read = true, starred = true)))
        db.syncState().put(SyncStateEntity(cursor = "c", serverTime = 4242, lastSyncAt = 1))
    }

    @Test
    fun overviewGroupsFeedsAndCountsUnread() = runTest {
        val o = repo.overview.first()
        assertThat(o.unread).isEqualTo(3)
        assertThat(o.starred).isEqualTo(1)
        assertThat(o.folders.single().feeds.single().subscription.feedId).isEqualTo(10)
        assertThat(o.folders.single().unread).isEqualTo(2)
        assertThat(o.unfiled.single().unread).isEqualTo(1)
    }

    @Test
    fun listsBySource() = runTest {
        assertThat(repo.entries(Source.Folder(1, "Tech"), unreadOnly = false).first().map { it.id }).containsExactly(1L, 2L)
        assertThat(repo.entries(Source.Feed(20, "B"), unreadOnly = true).first().map { it.id }).containsExactly(3L)
        assertThat(repo.entries(Source.Starred, unreadOnly = true).first().map { it.id }).containsExactly(4L)
    }

    @Test
    fun aTapAppliesAtOnceAndQueuesTheChange() = runTest {
        repo.setRead(listOf(1), true)
        repo.setStarred(2, true)
        assertThat(db.entries().entry(1).first()!!.read).isTrue()
        assertThat(db.entries().entry(2).first()!!.starred).isTrue()
        assertThat(db.outbox().changes()).containsExactly(
            PendingChange(1, PendingChange.FIELD_READ, true, 777),
            PendingChange(2, PendingChange.FIELD_STARRED, true, 777),
        )
        assertThat(flushes).isEqualTo(2)

        // Toggling back replaces the queued change rather than adding one.
        repo.setRead(listOf(1), false)
        assertThat(db.outbox().changes().filter { it.entryId == 1L }.single().value).isFalse()
    }

    @Test
    fun markAllReadCoversOnlyTheSourceAndCanBeUndone() = runTest {
        repo.setRead(listOf(2), false) // an earlier tap the mark-all supersedes
        val undo = repo.markAllRead(Source.Folder(1, "Tech"))!!
        assertThat(undo.ids).containsExactly(1L, 2L)
        assertThat(db.entries().entry(3).first()!!.read).isFalse()
        assertThat(db.outbox().changes()).isEmpty()
        assertThat(db.outbox().markAlls().single().let { Triple(it.folderId, it.feedId, it.upTo) })
            .isEqualTo(Triple(1L, 0L, 4242L))

        // Undone before it was sent: nothing goes to the server.
        repo.undoMarkAll(undo)
        assertThat(db.outbox().markAlls()).isEmpty()
        assertThat(db.outbox().changes()).isEmpty()
        assertThat(repo.entries(Source.Folder(1, "Tech"), unreadOnly = true).first()).hasSize(2)
    }

    @Test
    fun undoAfterSendingMarksUnreadAgain() = runTest {
        val undo = repo.markAllRead(Source.All)!!
        db.outbox().deleteMarkAll(undo.opId) // the sync sent it
        repo.undoMarkAll(undo)
        assertThat(db.outbox().changes().map { it.entryId to it.value }).containsExactly(1L to false, 2L to false, 3L to false)
    }

    @Test
    fun nothingToMarkGivesNoUndo() = runTest {
        assertThat(repo.markAllRead(Source.Starred)).isNull() // the starred one is already read
    }

    @Test
    fun aFeedsLayoutIsKeptAndQueuedForTheServer() = runTest {
        assertThat(repo.feedLayout(10).first()).isNull()
        repo.setFeedLayout(10, ListLayout.Gallery)
        assertThat(repo.feedLayout(10).first()).isEqualTo(ListLayout.Gallery)
        assertThat(repo.feedLayout(20).first()).isNull()
        assertThat(db.outbox().feedViews()).containsExactly(PendingFeedView(5, "gallery"))
        assertThat(flushes).isEqualTo(1)
        // Back to the app's layout.
        repo.setFeedLayout(10, null)
        assertThat(repo.feedLayout(10).first()).isNull()
        assertThat(db.outbox().feedViews()).containsExactly(PendingFeedView(5, ""))
    }

    @Test
    fun theReaderPagesThroughItsList() = runTest {
        // Newest first; unread only keeps the one opened even though it is read now.
        repo.setRead(listOf(2), true)
        assertThat(repo.pagerIds(Source.All, unreadOnly = true, include = 2)).containsExactly(3L, 2L, 1L).inOrder()
        assertThat(repo.pagerIds(Source.All, unreadOnly = true, include = 3)).containsExactly(3L, 1L).inOrder()
        assertThat(repo.pagerIds(Source.Feed(10, "A"), unreadOnly = false, include = 1)).containsExactly(2L, 1L).inOrder()
        // Opened from somewhere the list no longer has it: it still comes first.
        assertThat(repo.pagerIds(Source.Starred, unreadOnly = false, include = 1)).containsExactly(1L, 4L).inOrder()
    }

    @Test
    fun signedOutDoesNothing() = runTest {
        account.value = null
        repo.setRead(listOf(1), true)
        assertThat(db.outbox().changes()).isEmpty()
        assertThat(flushes).isEqualTo(0)
    }

    private fun sub(id: Long, feedId: Long, folderId: Long?) = SubscriptionEntity(
        id = id, feedId = feedId, folderId = folderId, title = "Feed $feedId", customTitle = "", feedUrl = "", siteUrl = "",
        icon = "", push = false, lastSuccessAt = 0, errorCount = 0, lastError = "",
    )

    private fun entry(id: Long, feedId: Long, read: Boolean = false, starred: Boolean = false) = EntryEntity(
        id = id, feedId = feedId, feedTitle = "Feed $feedId", url = "", title = "Article $id", author = "", summary = "",
        content = null, image = "", icon = "", enclosures = "[]", publishedAt = id, read = read, starred = starred,
        readAt = 0, starredAt = 0, updatedAt = 0,
    )
}
