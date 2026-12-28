package pt.aguiarvieira.vigilum.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import pt.aguiarvieira.vigilum.account.TokenStore
import pt.aguiarvieira.vigilum.account.Tokens
import java.io.File
import java.util.concurrent.ConcurrentHashMap

val testJson = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

class FakeTokenStore : TokenStore {
    val tokens = ConcurrentHashMap<String, Tokens>()
    override suspend fun get(accountId: String) = tokens[accountId]
    override suspend fun put(accountId: String, tokens: Tokens) { this.tokens[accountId] = tokens }
    override suspend fun delete(accountId: String) { tokens.remove(accountId) }
}

fun dataStore(dir: File, name: String, scope: CoroutineScope): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(scope = scope) { File(dir, "$name.preferences_pb") }

fun jsonResponse(body: String, code: Int = 200): MockResponse =
    MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

/** A well-known document for [server] (its URL without trailing slash). */
fun wellKnown(server: String, clientIds: String = "\"vigilum-android\"", tokenHost: String = server) = """
    {"server":"vigilum","version":"1.0.0","public_url":"$server","registration":"closed",
     "sso":{"label":"Authentik"},
     "oauth":{"authorization_endpoint":"$server/oauth/authorize","token_endpoint":"$tokenHost/oauth/token",
              "revocation_endpoint":"$server/oauth/revoke","client_ids":[$clientIds]},
     "api":{"base":"$server/api/v1","openapi":"$server/api/v1/openapi.yaml"},
     "push":{"unifiedpush":{"vapid_public_key":"BKey"},"polling":{"min_interval_seconds":900}},
     "something_new":true}
""".trimIndent()

fun tokenJson(access: String, refresh: String) =
    """{"access_token":"$access","token_type":"Bearer","expires_in":3600,"refresh_token":"$refresh"}"""

fun MockWebServer.base(): String = url("/").toString().trimEnd('/')

fun plainClient(): OkHttpClient = OkHttpClient()

fun testAccount(apiBase: String, id: String = "a") = pt.aguiarvieira.vigilum.account.Account(
    id = id, serverUrl = apiBase.removeSuffix("/api/v1"), apiBase = apiBase,
    tokenEndpoint = "$apiBase/../oauth/token", revocationEndpoint = "$apiBase/../oauth/revoke",
    userId = 1, email = "me@example.org", name = "Me", createdAt = 0,
)

/** An entry as /sync returns it. */
fun entryJson(
    id: Long,
    feedId: Long = 10,
    read: Boolean = false,
    starred: Boolean = false,
    publishedAt: Long = 1_000L * id,
    title: String = "Article $id",
) = """{"id":$id,"feed_id":$feedId,"feed":"Feed $feedId","url":"https://site.example/$id","title":"$title",
    "summary":"Summary $id","content":"<p>Body $id</p>","image":"","icon":"","enclosures":[],
    "published_at":$publishedAt,"read":$read,"starred":$starred,"read_at":0,"starred_at":0,"updated_at":$id}"""

fun syncJson(
    full: Boolean = false,
    cursor: String = "c",
    more: Boolean = false,
    folders: String = "",
    subscriptions: String = "",
    entries: List<String> = emptyList(),
    deletedEntries: String = "",
    deletedSubscriptions: String = "",
) = """{"full":$full,"cursor":"$cursor","more":$more,"folders":[$folders],"subscriptions":[$subscriptions],
    "entries":[${entries.joinToString(",")}],
    "deleted":{"folders":[],"subscriptions":[$deletedSubscriptions],"entries":[$deletedEntries]},"unread":0,"starred":0}"""

fun subscriptionJson(id: Long, feedId: Long, folderId: Long? = null, title: String = "Feed $feedId") =
    """{"id":$id,"feed_id":$feedId,"folder_id":${folderId ?: "null"},"title":"$title","custom_title":"",
    "feed_url":"https://site.example/$feedId.xml","site_url":"https://site.example","icon":"","push":false,"unread":0,
    "last_success_at":0,"error_count":0,"last_error":"","updated_at":1}"""

/** "Mon, 28 Dec 2026 12:00:00 GMT" */
const val SERVER_DATE_HEADER = "Mon, 28 Dec 2026 12:00:00 GMT"
const val SERVER_DATE_MS = 1_798_459_200_000L

fun syncResponse(body: String): MockResponse = MockResponse.Builder().code(200)
    .addHeader("Content-Type", "application/json").addHeader("Date", SERVER_DATE_HEADER).body(body).build()
