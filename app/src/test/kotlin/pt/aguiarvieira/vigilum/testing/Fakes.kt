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
