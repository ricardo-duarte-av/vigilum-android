package pt.aguiarvieira.vigilum.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pt.aguiarvieira.vigilum.data.db.EntryEntity
import pt.aguiarvieira.vigilum.data.db.PendingChange
import pt.aguiarvieira.vigilum.data.db.PendingFeedView
import pt.aguiarvieira.vigilum.data.db.PendingMarkAll
import pt.aguiarvieira.vigilum.data.db.VigilumDatabase
import pt.aguiarvieira.vigilum.data.sync.SyncEngine
import pt.aguiarvieira.vigilum.data.sync.SyncStatus
import pt.aguiarvieira.vigilum.net.VigilumApi
import pt.aguiarvieira.vigilum.testing.SERVER_DATE_MS
import pt.aguiarvieira.vigilum.testing.base
import pt.aguiarvieira.vigilum.testing.entryJson
import pt.aguiarvieira.vigilum.testing.plainClient
import pt.aguiarvieira.vigilum.testing.subscriptionJson
import pt.aguiarvieira.vigilum.testing.syncJson
import pt.aguiarvieira.vigilum.testing.syncResponse
import pt.aguiarvieira.vigilum.testing.testAccount
import pt.aguiarvieira.vigilum.testing.testJson

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncEngineTest {
    private val server = MockWebServer()
    private lateinit var db: VigilumDatabase
    private lateinit var engine: SyncEngine
    private var clock = 5_000_000L

    private val account get() = testAccount(server.base() + "/api/v1")

    @Before
    fun setUp() {
        server.start()
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), VigilumDatabase::class.java)
            .allowMainThreadQueries().build()
        engine = SyncEngine(VigilumApi(plainClient(), testJson), now = { clock })
    }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    private fun no204() = MockResponse.Builder().code(204).build()

    @Test
    fun fullSyncThenChanges() = runTest {
        server.enqueue(syncResponse(syncJson(
            full = true, cursor = "c1",
            folders = """{"id":1,"name":"Tech","position":0,"updated_at":1}""",
            subscriptions = subscriptionJson(5, feedId = 10, folderId = 1),
            entries = listOf(entryJson(1), entryJson(2)),
        )))
        assertThat(engine.sync(account, db)).isTrue()

        val first = server.takeRequest()
        assertThat(first.url.encodedPath).isEqualTo("/api/v1/sync")
        assertThat(first.url.queryParameter("cursor")).isNull()
        assertThat(first.url.queryParameter("limit")).isEqualTo("100")
        assertThat(db.entries().all(unreadOnly = false).first().map { it.id }).containsExactly(2L, 1L).inOrder()
        assertThat(db.feeds().subscriptions().first().single().folderId).isEqualTo(1L)
        val state = db.syncState().get()!!
        assertThat(state.cursor).isEqualTo("c1")
        assertThat(state.serverTime).isEqualTo(SERVER_DATE_MS)

        server.enqueue(syncResponse(syncJson(cursor = "c2", entries = listOf(entryJson(2, read = true)), deletedEntries = "1")))
        assertThat(engine.sync(account, db)).isTrue()
        assertThat(server.takeRequest().url.queryParameter("cursor")).isEqualTo("c1")
        val left = db.entries().all(unreadOnly = false).first()
        assertThat(left.map { it.id }).containsExactly(2L)
        assertThat(left.single().read).isTrue()
        assertThat(db.syncState().get()!!.cursor).isEqualTo("c2")
        assertThat(engine.status.value).isEqualTo(SyncStatus.Idle)
    }

    @Test
    fun followsPagesAndOnlyClearsOnTheFirst() = runTest {
        // Something stale from before a full resync.
        db.entries().upsert(listOf(stale(99)))
        server.enqueue(syncResponse(syncJson(full = true, cursor = "p1", more = true, entries = listOf(entryJson(1)))))
        server.enqueue(syncResponse(syncJson(full = true, cursor = "p2", entries = listOf(entryJson(2)))))
        assertThat(engine.sync(account, db)).isTrue()
        server.takeRequest()
        assertThat(server.takeRequest().url.queryParameter("cursor")).isEqualTo("p1")
        assertThat(db.entries().all(unreadOnly = false).first().map { it.id }).containsExactly(2L, 1L)
        assertThat(db.syncState().get()!!.cursor).isEqualTo("p2")
    }

    @Test
    fun sendsTheOutboxGroupedThenSyncs() = runTest {
        db.outbox().put(listOf(
            PendingChange(1, PendingChange.FIELD_READ, true, 1),
            PendingChange(2, PendingChange.FIELD_READ, true, 1),
            PendingChange(3, PendingChange.FIELD_STARRED, true, 1),
        ))
        server.enqueue(no204())
        server.enqueue(no204())
        server.enqueue(syncResponse(syncJson(cursor = "c")))
        assertThat(engine.sync(account, db)).isTrue()

        val bodies = listOf(server.takeRequest(), server.takeRequest()).map {
            assertThat(it.method).isEqualTo("PATCH")
            assertThat(it.url.encodedPath).isEqualTo("/api/v1/entries")
            it.body!!.utf8()
        }
        assertThat(bodies).containsExactly("""{"ids":[1,2],"read":true}""", """{"ids":[3],"starred":true}""")
        assertThat(server.takeRequest().url.encodedPath).isEqualTo("/api/v1/sync")
        assertThat(db.outbox().changes()).isEmpty()
    }

    @Test
    fun sendsFeedLayoutsAndTakesTheServersAfterwards() = runTest {
        db.outbox().putFeedView(PendingFeedView(5, "gallery"))
        server.enqueue(no204())
        val sub = subscriptionJson(5, 10).replace("\"push\":false", "\"push\":false,\"view_app\":\"gallery\"")
        server.enqueue(syncResponse(syncJson(subscriptions = sub)))
        assertThat(engine.sync(account, db)).isTrue()

        val patch = server.takeRequest()
        assertThat(patch.method).isEqualTo("PATCH")
        assertThat(patch.url.encodedPath).isEqualTo("/api/v1/subscriptions/5")
        assertThat(patch.body!!.utf8()).isEqualTo("""{"view_app":"gallery"}""")
        assertThat(db.outbox().feedViews()).isEmpty()
        assertThat(db.feeds().subscriptionOf(10).first()!!.viewApp).isEqualTo("gallery")
    }

    @Test
    fun dropsChangesTheServerRefusesForGood() = runTest {
        db.outbox().put(listOf(PendingChange(1, PendingChange.FIELD_STARRED, true, 1)))
        server.enqueue(MockResponse.Builder().code(404).body("""{"error":"not_found","message":"not found"}""").build())
        server.enqueue(syncResponse(syncJson()))
        assertThat(engine.sync(account, db)).isTrue()
        assertThat(db.outbox().changes()).isEmpty()
    }

    @Test
    fun keepsTheOutboxWhenTheServerFails() = runTest {
        db.outbox().put(listOf(PendingChange(1, PendingChange.FIELD_READ, true, 1)))
        server.enqueue(MockResponse.Builder().code(500).body("""{"error":"server_error","message":"boom"}""").build())
        assertThat(engine.sync(account, db)).isFalse()
        assertThat(engine.status.value).isEqualTo(SyncStatus.Failed(offline = false, message = "boom"))
        assertThat(db.outbox().changes()).hasSize(1)
        assertThat(server.requestCount).isEqualTo(1) // no pull after a failed send
    }

    @Test
    fun offlineKeepsEverything() = runTest {
        db.outbox().put(listOf(PendingChange(1, PendingChange.FIELD_READ, true, 1)))
        val offline = testAccount("http://127.0.0.1:1/api/v1")
        assertThat(engine.sync(offline, db)).isFalse()
        assertThat((engine.status.value as SyncStatus.Failed).offline).isTrue()
        assertThat(db.outbox().changes()).hasSize(1)
    }

    @Test
    fun sendsMarkAllWithTheServersTime() = runTest {
        db.outbox().putMarkAll(PendingMarkAll(feedId = 10, folderId = 0, starredOnly = false, upTo = 12_345, createdAt = 1))
        server.enqueue(MockResponse.Builder().code(200).body("""{"marked":3}""").build())
        server.enqueue(syncResponse(syncJson()))
        assertThat(engine.sync(account, db)).isTrue()
        val req = server.takeRequest()
        assertThat(req.url.encodedPath).isEqualTo("/api/v1/entries/mark-all-read")
        assertThat(req.body!!.utf8()).isEqualTo("""{"feed_id":10,"up_to":12345}""")
        assertThat(db.outbox().markAlls()).isEmpty()
    }

    @Test
    fun aTapDuringTheSyncWinsOverTheServersCopy() = runTest {
        server.enqueue(syncResponse(syncJson(full = true, cursor = "c1", entries = listOf(entryJson(1)))))
        engine.sync(account, db)
        server.takeRequest()

        // The user stars article 1 while the next /sync is on its way.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                runBlocking {
                    db.entries().setStarred(listOf(1), true, 1)
                    db.outbox().put(listOf(PendingChange(1, PendingChange.FIELD_STARRED, true, 1)))
                }
                return syncResponse(syncJson(cursor = "c2", entries = listOf(entryJson(1, starred = false))))
            }
        }
        assertThat(engine.sync(account, db)).isTrue()
        assertThat(db.entries().entry(1).first()!!.starred).isTrue()
        assertThat(db.outbox().changes()).hasSize(1) // sent next time
    }

    @Test
    fun anUnsubscribedFeedKeepsOnlyStarredArticles() = runTest {
        server.enqueue(syncResponse(syncJson(
            full = true, subscriptions = subscriptionJson(5, feedId = 10),
            entries = listOf(entryJson(1), entryJson(2, starred = true)),
        )))
        engine.sync(account, db)
        server.enqueue(syncResponse(syncJson(deletedSubscriptions = "5")))
        engine.sync(account, db)
        assertThat(db.feeds().subscriptions().first()).isEmpty()
        assertThat(db.entries().all(unreadOnly = false).first().map { it.id }).containsExactly(2L)
    }

    @Test
    fun prunesOldReadArticles() = runTest {
        clock = SyncEngine.RETENTION_MS + 10_000
        db.entries().upsert(listOf(
            stale(1, read = true, publishedAt = 1),
            stale(2, read = true, starred = true, publishedAt = 1),
            stale(3, read = false, publishedAt = 1),
            stale(4, read = true, publishedAt = clock),
        ))
        server.enqueue(syncResponse(syncJson()))
        engine.sync(account, db)
        assertThat(db.entries().all(unreadOnly = false).first().map { it.id }).containsExactly(4L, 3L, 2L)
    }

    private fun stale(id: Long, read: Boolean = false, starred: Boolean = false, publishedAt: Long = id) = EntryEntity(
        id = id, feedId = 10, feedTitle = "Feed", url = "", title = "Old $id", author = "", summary = "", content = null,
        image = "", icon = "", enclosures = "[]", publishedAt = publishedAt, read = read, starred = starred,
        readAt = 0, starredAt = 0, updatedAt = 0,
    )
}
