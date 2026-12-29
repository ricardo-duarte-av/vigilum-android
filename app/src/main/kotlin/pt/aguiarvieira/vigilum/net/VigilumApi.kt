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

/** A feed the server found on a website. */
@Serializable
data class FeedChoice(val url: String, val title: String = "")

sealed interface SubscribeResult {
    data class Subscribed(val subscription: ApiSubscription) : SubscribeResult
    /** The website has several feeds: subscribe again with one of them. */
    data class Choices(val choices: List<FeedChoice>) : SubscribeResult
}

@Serializable
data class OpmlResult(val added: Int = 0, val skipped: Int = 0, val failed: Int = 0)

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

/** The Matrix bot as the user sees it: linked accounts and the rooms that get articles. */
@Serializable
data class ApiMatrix(
    val enabled: Boolean = false,
    @SerialName("bot_id") val botId: String = "",
    val links: List<String> = emptyList(),
    val rooms: List<ApiMatrixRoom> = emptyList(),
)

@Serializable
data class ApiMatrixRoom(
    @SerialName("room_id") val roomId: String,
    val name: String = "",
    @SerialName("matrix_user") val matrixUser: String = "",
    val paused: Boolean = false,
    val quiet: Boolean = false,
    val reactions: Boolean = false,
    /** One digest when more than this many arrive at once; 0 always, -1 never. */
    @SerialName("digest_over") val digestOver: Int = 15,
    /** Only these feeds and folders (both empty: all feeds). */
    @SerialName("feed_ids") val feedIds: List<Long> = emptyList(),
    @SerialName("folder_ids") val folderIds: List<Long> = emptyList(),
    @SerialName("muted_feed_ids") val mutedFeedIds: List<Long> = emptyList(),
) {
    val limited: Boolean get() = feedIds.isNotEmpty() || folderIds.isNotEmpty()
}

/** The bot's state, for admins. */
@Serializable
data class ApiMatrixStatus(
    @SerialName("user_id") val userId: String = "",
    val homeserver: String = "",
    @SerialName("device_id") val deviceId: String = "",
    val running: Boolean = false,
    @SerialName("last_error") val lastError: String = "",
    @SerialName("last_error_at") val lastErrorAt: Long = 0,
    val users: Int = 0,
    val links: Int = 0,
    val rooms: Int = 0,
    val posts: Int = 0,
)

@Serializable
private data class ApiErrorBody(val error: String = "", val message: String = "")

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

    /** Stops push to this install. */
    suspend fun unregisterPush(apiBase: String) = send(apiBase, "/push", "DELETE", null)

    /**
     * Subscribes to a feed or website. The server looks for feeds on
     * websites and may answer with several to choose from.
     */
    suspend fun subscribe(apiBase: String, url: String, folderId: Long?): SubscribeResult = withContext(Dispatchers.IO) {
        val body = json.encodeToString(SubscribeBody.serializer(), SubscribeBody(url, folderId))
        val req = Request.Builder().url("$apiBase/subscriptions").header("Accept", "application/json")
            .post(body.toRequestBody(JSON)).build()
        client.newCall(req).execute().use { resp ->
            val text = resp.body.string()
            when {
                resp.code == 201 -> SubscribeResult.Subscribed(json.decodeFromString(ApiSubscription.serializer(), text))
                resp.isSuccessful -> SubscribeResult.Choices(json.decodeFromString(ChoicesBody.serializer(), text).choices)
                else -> throw error(resp.code, text)
            }
        }
    }

    /** Changes a subscription; null fields are kept. [folderId] 0 is no folder. */
    suspend fun updateSubscription(apiBase: String, id: Long, title: String? = null, folderId: Long? = null, push: Boolean? = null) =
        send(apiBase, "/subscriptions/$id", "PATCH",
            json.encodeToString(SubscriptionPatch.serializer(), SubscriptionPatch(title, folderId, push)))

    suspend fun unsubscribe(apiBase: String, id: Long) = send(apiBase, "/subscriptions/$id", "DELETE", null)

    /** Asks the server to fetch the feed soon. */
    suspend fun refreshSubscription(apiBase: String, id: Long) = send(apiBase, "/subscriptions/$id/refresh", "POST", "{}")

    suspend fun createFolder(apiBase: String, name: String) =
        send(apiBase, "/folders", "POST", json.encodeToString(FolderBody.serializer(), FolderBody(name)))

    suspend fun renameFolder(apiBase: String, id: Long, name: String) =
        send(apiBase, "/folders/$id", "PATCH", json.encodeToString(FolderBody.serializer(), FolderBody(name)))

    /** Deletes a folder; its feeds move to no folder. */
    suspend fun deleteFolder(apiBase: String, id: Long) = send(apiBase, "/folders/$id", "DELETE", null)

    /** The subscriptions as OPML. */
    suspend fun exportOpml(apiBase: String): ByteArray = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url("$apiBase/opml").build()).execute().use { resp ->
            if (!resp.isSuccessful) throw error(resp.code, resp.body.string())
            resp.body.bytes()
        }
    }

    suspend fun importOpml(apiBase: String, opml: ByteArray): OpmlResult = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$apiBase/opml").header("Accept", "application/json")
            .post(opml.toRequestBody("text/x-opml".toMediaType())).build()
        client.newCall(req).execute().use { resp ->
            val text = resp.body.string()
            if (!resp.isSuccessful) throw error(resp.code, text)
            json.decodeFromString(OpmlResult.serializer(), text)
        }
    }

    @Serializable
    private data class SubscribeBody(val url: String, @SerialName("folder_id") val folderId: Long? = null)

    @Serializable
    private data class ChoicesBody(val choices: List<FeedChoice> = emptyList())

    @Serializable
    private data class SubscriptionPatch(
        val title: String? = null,
        @SerialName("folder_id") val folderId: Long? = null,
        val push: Boolean? = null,
    )

    @Serializable
    private data class FolderBody(val name: String)

    /** Sets a subscription's layout in apps ("" for none). */
    suspend fun setSubscriptionView(apiBase: String, id: Long, viewApp: String) =
        send(apiBase, "/subscriptions/$id", "PATCH", json.encodeToString(ViewPatch.serializer(), ViewPatch(viewApp)))

    @Serializable
    private data class ViewPatch(@SerialName("view_app") val viewApp: String)

    suspend fun matrix(apiBase: String): ApiMatrix = get(apiBase, "/matrix", null)

    /** Sets all of a room's settings (only its own fields of [room] are sent). */
    suspend fun updateMatrixRoom(apiBase: String, room: ApiMatrixRoom) =
        send(apiBase, "/matrix/rooms/" + segment(room.roomId), "PUT", json.encodeToString(MatrixRoomBody.serializer(), MatrixRoomBody(
            room.paused, room.quiet, room.reactions, room.digestOver, room.feedIds, room.folderIds, room.mutedFeedIds,
        )))

    /** The bot stops posting to the room and leaves it. */
    suspend fun removeMatrixRoom(apiBase: String, roomId: String) = send(apiBase, "/matrix/rooms/" + segment(roomId), "DELETE", null)

    suspend fun unlinkMatrix(apiBase: String, matrixUser: String) = send(apiBase, "/matrix/links/" + segment(matrixUser), "DELETE", null)

    /** The bot's state; 403 for people who aren't admins, 404 when the server runs no bot. */
    suspend fun matrixStatus(apiBase: String): ApiMatrixStatus = get(apiBase, "/admin/matrix", null)

    @Serializable
    private data class MatrixRoomBody(
        val paused: Boolean,
        val quiet: Boolean,
        val reactions: Boolean,
        @SerialName("digest_over") val digestOver: Int,
        @SerialName("feed_ids") val feedIds: List<Long>,
        @SerialName("folder_ids") val folderIds: List<Long>,
        @SerialName("muted_feed_ids") val mutedFeedIds: List<Long>,
    )

    /** [value] as one encoded path segment (Matrix IDs hold ! @ : and maybe more). */
    private fun segment(value: String): String =
        "http://x/".toHttpUrl().newBuilder().addPathSegment(value).build().encodedPath.removePrefix("/")

    private suspend fun send(apiBase: String, path: String, method: String, body: String?) = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(apiBase + path).method(method, body?.toRequestBody(JSON)).build()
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
