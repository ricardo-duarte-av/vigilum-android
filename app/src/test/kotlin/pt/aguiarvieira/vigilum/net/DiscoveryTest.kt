package pt.aguiarvieira.vigilum.net

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import pt.aguiarvieira.vigilum.testing.base
import pt.aguiarvieira.vigilum.testing.jsonResponse
import pt.aguiarvieira.vigilum.testing.testJson
import pt.aguiarvieira.vigilum.testing.wellKnown

class DiscoveryTest {
    private val server = MockWebServer()
    private val other = MockWebServer()
    private val guard = ServerGuard()
    private val client = OkHttpClient.Builder().addNetworkInterceptor(guard).build()
    private val discovery = Discovery(client, guard, testJson)

    @Before fun start() { server.start(); other.start() }
    @After fun stop() { server.close(); other.close() }

    @Test
    fun normalizesAddresses() {
        assertThat(Discovery.normalize("vigilum.example.org")?.toString()).isEqualTo("https://vigilum.example.org/")
        assertThat(Discovery.normalize("  https://vigilum.example.org/  ")?.toString()).isEqualTo("https://vigilum.example.org/")
        assertThat(Discovery.normalize("http://192.168.1.5:8080")?.toString()).isEqualTo("http://192.168.1.5:8080/")
        assertThat(Discovery.normalize("example.org/vigilum/?x=1#top")?.toString()).isEqualTo("https://example.org/vigilum")
        assertThat(Discovery.normalize("")).isNull()
        assertThat(Discovery.normalize("not an address")).isNull()
        assertThat(Discovery.normalize("ftp://example.org")).isNull()
    }

    @Test
    fun discoversAServer() = runTest {
        server.enqueue(jsonResponse(wellKnown(server.base())))
        val info = discovery.discover(server.base())
        assertThat(info.publicUrl).isEqualTo(server.base())
        assertThat(info.tokenEndpoint).isEqualTo(server.base() + "/oauth/token")
        assertThat(info.apiBase).isEqualTo(server.base() + "/api/v1")
        assertThat(info.ssoLabel).isEqualTo("Authentik")
        assertThat(info.insecure).isTrue() // MockWebServer is plain http
        assertThat(server.takeRequest().url.encodedPath).isEqualTo("/.well-known/vigilum")
    }

    @Test
    fun rejectsOtherServers() = runTest {
        server.enqueue(jsonResponse("""{"server":"something-else"}"""))
        assertThrows(DiscoveryException.NotVigilum::class.java) { kotlinx.coroutines.runBlocking { discovery.discover(server.base()) } }

        server.enqueue(jsonResponse("<html>", code = 404))
        assertThrows(DiscoveryException.NotVigilum::class.java) { kotlinx.coroutines.runBlocking { discovery.discover(server.base()) } }

        server.enqueue(jsonResponse(wellKnown(server.base(), clientIds = "\"other-app\"")))
        assertThrows(DiscoveryException.AppsNotSupported::class.java) { kotlinx.coroutines.runBlocking { discovery.discover(server.base()) } }
    }

    @Test
    fun refusesEndpointsOnAnotherHost() = runTest {
        server.enqueue(jsonResponse(wellKnown(server.base(), tokenHost = other.base())))
        assertThrows(DiscoveryException.Misconfigured::class.java) { kotlinx.coroutines.runBlocking { discovery.discover(server.base()) } }
    }

    @Test
    fun guardBlocksHostsThatAreNotTheServer() = runTest {
        server.enqueue(jsonResponse(wellKnown(server.base())))
        discovery.discover(server.base())
        // The server is allowed now; any other host is not, even via a redirect.
        guard.set(setOf(Origin.of(server.url("/"))))
        assertThrows(BlockedHostException::class.java) {
            client.newCall(Request.Builder().url(other.url("/x")).build()).execute()
        }
        server.enqueue(jsonResponse("", code = 302).newBuilder().addHeader("Location", other.url("/tracker").toString()).build())
        assertThrows(BlockedHostException::class.java) {
            client.newCall(Request.Builder().url(server.url("/redirect")).build()).execute()
        }
        assertThat(other.requestCount).isEqualTo(0)
    }
}
