package pt.aguiarvieira.vigilum.net

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import pt.aguiarvieira.vigilum.testing.base
import pt.aguiarvieira.vigilum.testing.jsonResponse
import pt.aguiarvieira.vigilum.testing.plainClient
import pt.aguiarvieira.vigilum.testing.subscriptionJson
import pt.aguiarvieira.vigilum.testing.testJson

class VigilumApiTest {
    private val server = MockWebServer()
    private lateinit var api: VigilumApi
    private lateinit var base: String

    @Before
    fun setUp() {
        server.start()
        base = server.base() + "/api/v1"
        api = VigilumApi(plainClient(), testJson)
    }

    @After
    fun tearDown() = server.close()

    @Test
    fun subscribingAnswersWithTheFeedOrChoices() = runTest {
        server.enqueue(jsonResponse(subscriptionJson(5, 50, title = "Blog"), code = 201))
        val done = api.subscribe(base, "https://blog.example", folderId = 3)
        assertThat((done as SubscribeResult.Subscribed).subscription.title).isEqualTo("Blog")
        val sent = server.takeRequest()
        assertThat(sent.method).isEqualTo("POST")
        assertThat(sent.body?.utf8()).isEqualTo("""{"url":"https://blog.example","folder_id":3}""")

        server.enqueue(jsonResponse("""{"choices":[{"url":"https://blog.example/a.xml","title":"A"},{"url":"https://blog.example/b.xml"}]}"""))
        val choices = api.subscribe(base, "https://blog.example", folderId = null)
        assertThat((choices as SubscribeResult.Choices).choices.map { it.url })
            .containsExactly("https://blog.example/a.xml", "https://blog.example/b.xml").inOrder()
        assertThat(server.takeRequest().body?.utf8()).isEqualTo("""{"url":"https://blog.example"}""")

        server.enqueue(jsonResponse("""{"error":"exists","message":"already subscribed"}""", code = 409))
        val e = runCatching { api.subscribe(base, "https://blog.example", null) }.exceptionOrNull()
        assertThat((e as ApiException).serverMessage).isEqualTo("already subscribed")
    }

    @Test
    fun subscriptionChangesSendOnlyWhatChanged() = runTest {
        server.enqueue(jsonResponse("", code = 204))
        api.updateSubscription(base, 7, push = false)
        val sent = server.takeRequest()
        assertThat(sent.method).isEqualTo("PATCH")
        assertThat(sent.url.encodedPath).isEqualTo("/api/v1/subscriptions/7")
        assertThat(sent.body?.utf8()).isEqualTo("""{"push":false}""")

        server.enqueue(jsonResponse("", code = 204))
        api.updateSubscription(base, 7, folderId = 0)
        assertThat(server.takeRequest().body?.utf8()).isEqualTo("""{"folder_id":0}""")

        server.enqueue(jsonResponse("", code = 204))
        api.unregisterPush(base)
        assertThat(server.takeRequest().method).isEqualTo("DELETE")
    }

    @Test
    fun opmlGoesBothWays() = runTest {
        server.enqueue(jsonResponse("""{"added":2,"skipped":1,"failed":0}"""))
        val r = api.importOpml(base, "<opml/>".toByteArray())
        assertThat(r).isEqualTo(OpmlResult(2, 1, 0))
        val sent = server.takeRequest()
        assertThat(sent.headers["Content-Type"]).startsWith("text/x-opml")

        server.enqueue(jsonResponse("<opml version=\"2.0\"/>"))
        assertThat(String(api.exportOpml(base))).isEqualTo("<opml version=\"2.0\"/>")
    }

    @Test
    fun matrixRoomsAreReadAndSetWithEncodedIds() = runTest {
        server.enqueue(jsonResponse("""{"enabled":true,"bot_id":"@bot:example.org","links":["@me:example.org"],
            "rooms":[{"room_id":"!dm:example.org","name":"Direct chat","matrix_user":"@me:example.org","digest_over":15,
            "feed_ids":[],"folder_ids":[2],"muted_feed_ids":[9],"quiet":true}]}"""))
        val m = api.matrix(base)
        val room = m.rooms.single()
        assertThat(room.quiet).isTrue()
        assertThat(room.limited).isTrue()
        assertThat(room.mutedFeedIds).containsExactly(9L)
        server.takeRequest()

        server.enqueue(jsonResponse("", code = 204))
        api.updateMatrixRoom(base, room.copy(paused = true, digestOver = -1))
        val sent = server.takeRequest()
        assertThat(sent.method).isEqualTo("PUT")
        assertThat(sent.url.encodedPath).isEqualTo("/api/v1/matrix/rooms/!dm:example.org")
        assertThat(sent.body?.utf8()).isEqualTo(
            """{"paused":true,"quiet":true,"reactions":false,"digest_over":-1,"feed_ids":[],"folder_ids":[2],"muted_feed_ids":[9]}""",
        )

        server.enqueue(jsonResponse("", code = 204))
        api.unlinkMatrix(base, "@me/odd:example.org")
        val unlink = server.takeRequest()
        assertThat(unlink.method).isEqualTo("DELETE")
        assertThat(unlink.url.encodedPath).isEqualTo("/api/v1/matrix/links/@me%2Fodd:example.org")

        server.enqueue(jsonResponse("""{"error":"forbidden","message":"only admins can see this"}""", code = 403))
        val e = runCatching { api.matrixStatus(base) }.exceptionOrNull()
        assertThat((e as ApiException).status).isEqualTo(403)
    }
}
