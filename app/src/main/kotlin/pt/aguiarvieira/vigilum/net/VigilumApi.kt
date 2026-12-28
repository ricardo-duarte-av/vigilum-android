package pt.aguiarvieira.vigilum.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

@Serializable
data class ApiUser(
    val id: Long,
    val email: String,
    val name: String = "",
    @SerialName("is_admin") val isAdmin: Boolean = false,
)

@Serializable
private data class ApiErrorBody(val error: String = "", val message: String = "")

/** An API error response ({"error": …, "message": …}). */
class ApiException(val status: Int, val error: String, message: String) : IOException("$status $error: $message")

/** The Vigilum REST API (/api/v1). Grows with the following milestones. */
class VigilumApi(private val client: OkHttpClient, private val json: Json) {

    /** The signed-in user; [token] is passed explicitly during sign-in. */
    suspend fun me(apiBase: String, token: String? = null): ApiUser = get(apiBase, "/me", token)

    private suspend inline fun <reified T> get(apiBase: String, path: String, token: String?): T = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(apiBase + path).header("Accept", "application/json")
        token?.let { req.header("Authorization", "Bearer $it") }
        client.newCall(req.build()).execute().use { resp ->
            val text = resp.body.string()
            if (!resp.isSuccessful) {
                val err = runCatching { json.decodeFromString(ApiErrorBody.serializer(), text) }.getOrNull()
                throw ApiException(resp.code, err?.error.orEmpty(), err?.message.orEmpty())
            }
            json.decodeFromString(serializer<T>(), text)
        }
    }
}
