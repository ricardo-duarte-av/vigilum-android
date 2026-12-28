package pt.aguiarvieira.vigilum.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlinx.serialization.json.JsonArray
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
data class ApiUser(
    val id: Long,
    val email: String,
    val name: String = "",
    @SerialName("is_admin") val isAdmin: Boolean = false,
)

@Serializable
data class ApiFolder(val id: Long, val name: String, val position: Int = 0, @SerialName("updated_at") val updatedAt: Long = 0)

@Serializable
data class ApiSubscription(
    val id: Long,
    @SerialName("feed_id") val feedId: Long,
    @SerialName("folder_id") val folderId: Long? = null,
    val title: String = "",
    @SerialName("custom_title") val customTitle: String = "",
    @SerialName("feed_url") val feedUrl: String = "",
    @SerialName("site_url") val siteUrl: String = "",
    val icon: String = "",
    val push: Boolean = false,
    val unread: Int = 0,
    @SerialName("last_success_at") val lastSuccessAt: Long = 0,
    @SerialName("error_count") val errorCount: Int = 0,
    @SerialName("last_error") val lastError: String = "",
    @SerialName("view_app") val viewApp: String = "",
)

@Serializable
data class ApiEntry(
    val id: Long,
    @SerialName("feed_id") val feedId: Long,
    val feed: String = "",
    val url: String = "",
    val title: String = "",
    val author: String = "",
    val summary: String = "",
    val content: String? = null,
    val image: String = "",
    val icon: String = "",
    val enclosures: JsonArray? = null,
    @SerialName("published_at") val publishedAt: Long = 0,
    val read: Boolean = false,
    val starred: Boolean = false,
    @SerialName("read_at") val readAt: Long = 0,
    @SerialName("starred_at") val starredAt: Long = 0,
    @SerialName("updated_at") val updatedAt: Long = 0,
)

@Serializable
data class ApiDeleted(
    val folders: List<Long> = emptyList(),
    val subscriptions: List<Long> = emptyList(),
    val entries: List<Long> = emptyList(),
)

@Serializable
data class ApiSync(
    val full: Boolean = false,
    val cursor: String = "",
    val more: Boolean = false,
    val folders: List<ApiFolder> = emptyList(),
    val subscriptions: List<ApiSubscription> = emptyList(),
    val entries: List<ApiEntry> = emptyList(),
    val deleted: ApiDeleted = ApiDeleted(),
    val unread: Int = 0,
    val starred: Int = 0,
)

/** A sync page and the server's clock when it answered. */
data class SyncPage(val sync: ApiSync, val serverTime: Long)

@Serializable
private data class EntriesPatch(val ids: List<Long>, val read: Boolean? = null, val starred: Boolean? = null)

@Serializable
private data class MarkAllBody(
    @SerialName("feed_id") val feedId: Long = 0,
    @SerialName("folder_id") val folderId: Long = 0,
    val starred: Boolean = false,
    @SerialName("up_to") val upTo: Long = 0,
)

@Serializable
private data class ApiErrorBody(val error: String = "", val message: String = "")

/** An API error response ({"error": …, "message": …}). */
/** An error answer from the API; [serverMessage] is the server's explanation, for people. */
class ApiException(val status: Int, val error: String, val serverMessage: String) :
    IOException("$status $error: $serverMessage")

/** The Vigilum REST API (/api/v1). Grows with the following milestones. */
class VigilumApi(private val client: OkHttpClient, private val json: Json) {
    private companion object {
        val JSON = "application/json".toMediaType()
    }


    /** The signed-in user; [token] is passed explicitly during sign-in. */
    suspend fun me(apiBase: String, token: String? = null): ApiUser = get(apiBase, "/me", token)

    /** One page of changes since [cursor] (null: full sync). */
    suspend fun sync(apiBase: String, cursor: String?, limit: Int, content: Boolean): SyncPage = withContext(Dispatchers.IO) {
        val url = (apiBase + "/sync").toHttpUrl().newBuilder()
            .apply { cursor?.let { addQueryParameter("cursor", it) } }
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("content", content.toString())
            .build()
        client.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { resp ->
            val text = resp.body.string()
            if (!resp.isSuccessful) throw error(resp.code, text)
            SyncPage(json.decodeFromString(ApiSync.serializer(), text), resp.headers.getDate("Date")?.time ?: System.currentTimeMillis())
        }
    }

    /** Marks entries read/unread and/or starred/unstarred (at most 1000). */
    suspend fun updateEntries(apiBase: String, ids: List<Long>, read: Boolean? = null, starred: Boolean? = null) =
        send(apiBase, "/entries", "PATCH", json.encodeToString(EntriesPatch.serializer(), EntriesPatch(ids, read, starred)))

    /** Marks unread entries read (0 = any feed/folder), only those the server had at [upTo]. */
    suspend fun markAllRead(apiBase: String, feedId: Long, folderId: Long, starredOnly: Boolean, upTo: Long) =
        send(apiBase, "/entries/mark-all-read", "POST",
            json.encodeToString(MarkAllBody.serializer(), MarkAllBody(feedId, folderId, starredOnly, upTo)))

    /** Registers this install for push: an FCM token or UnifiedPush endpoint, and our Web Push keys. */
    suspend fun registerPush(apiBase: String, kind: String, endpoint: String, p256dh: String, auth: String) =
        send(apiBase, "/push", "PUT", json.encodeToString(PushBody.serializer(), PushBody(kind, endpoint, p256dh, auth)))

    /** Asks the server to push a test notification to this install. */
    suspend fun testPush(apiBase: String) = send(apiBase, "/push/test", "POST", "{}")

    @Serializable
    private data class PushBody(val kind: String, val endpoint: String, val p256dh: String, val auth: String)

    /** Sets a subscription's layout in apps ("" for none). */
    suspend fun setSubscriptionView(apiBase: String, id: Long, viewApp: String) =
        send(apiBase, "/subscriptions/$id", "PATCH", json.encodeToString(ViewPatch.serializer(), ViewPatch(viewApp)))

    @Serializable
    private data class ViewPatch(@SerialName("view_app") val viewApp: String)

    private suspend fun send(apiBase: String, path: String, method: String, body: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(apiBase + path).method(method, body.toRequestBody(JSON)).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw error(resp.code, resp.body.string())
        }
    }

    private fun error(code: Int, text: String): ApiException {
        val err = runCatching { json.decodeFromString(ApiErrorBody.serializer(), text) }.getOrNull()
        return ApiException(code, err?.error.orEmpty(), err?.message.orEmpty())
    }

    private suspend inline fun <reified T> get(apiBase: String, path: String, token: String?): T = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(apiBase + path).header("Accept", "application/json")
        token?.let { req.header("Authorization", "Bearer $it") }
        client.newCall(req.build()).execute().use { resp ->
            val text = resp.body.string()
            if (!resp.isSuccessful) throw error(resp.code, text)
            json.decodeFromString(serializer<T>(), text)
        }
    }
}
