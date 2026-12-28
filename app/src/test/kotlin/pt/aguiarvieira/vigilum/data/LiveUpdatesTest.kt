package pt.aguiarvieira.vigilum.data

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.sync.LiveUpdates
import pt.aguiarvieira.vigilum.testing.base
import pt.aguiarvieira.vigilum.testing.plainClient
import pt.aguiarvieira.vigilum.testing.testAccount
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LiveUpdatesTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val changes = AtomicInteger()
    private val foreground = MutableStateFlow(true)
    private lateinit var account: MutableStateFlow<Account?>

    @Before
    fun setUp() {
        server.start()
        account = MutableStateFlow(testAccount(server.base() + "/api/v1"))
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
    }

    private fun stream(body: String) = MockResponse.Builder().code(200)
        .addHeader("Content-Type", "text/event-stream").body(body).build()

    private fun start() = LiveUpdates(
        client = plainClient(), account = account, foreground = foreground, scope = scope,
        onChange = { changes.incrementAndGet() }, minBackoffMs = 50, maxBackoffMs = 200,
    ).start()

    private fun waitFor(what: String, check: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!check()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("timed out waiting for $what")
            Thread.sleep(10)
        }
    }

    @Test
    fun syncsOnConnectAndOnEventsAndReconnects() {
        server.enqueue(stream("retry: 5000\n: connected\n\nevent: changed\ndata: {}\n\n: ping\n\nevent: new\ndata: {}\n\n"))
        server.enqueue(MockResponse.Builder().code(500).build())
        server.enqueue(stream(": connected\n\n"))
        start()

        val first = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertThat(first.url.encodedPath).isEqualTo("/api/v1/events")
        assertThat(first.headers["Accept"]).isEqualTo("text/event-stream")
        // Connect (catch up) + "changed" + "new"; pings are ignored.
        waitFor("three changes") { changes.get() >= 3 }
        // The stream ended: it reconnects, backs off after the 500, then connects again.
        server.takeRequest(5, TimeUnit.SECONDS)!!
        server.takeRequest(5, TimeUnit.SECONDS)!!
        waitFor("the catch-up after reconnecting") { changes.get() >= 4 }
    }

    @Test
    fun onlyInTheForegroundAndWhileSignedIn() {
        foreground.value = false
        start()
        Thread.sleep(200)
        assertThat(server.requestCount).isEqualTo(0)

        server.enqueue(stream(": connected\n\n"))
        foreground.value = true
        waitFor("a connection") { server.requestCount >= 1 }

        account.value = null
        val count = server.requestCount
        Thread.sleep(300)
        assertThat(server.requestCount).isEqualTo(count)
    }

    @Test
    fun aRefusedStreamIsNotAChange() {
        server.enqueue(MockResponse.Builder().code(404).body("off").build())
        server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body("{}").build())
        start()
        server.takeRequest(5, TimeUnit.SECONDS)!!
        server.takeRequest(5, TimeUnit.SECONDS)!!
        assertThat(changes.get()).isEqualTo(0)
    }
}
