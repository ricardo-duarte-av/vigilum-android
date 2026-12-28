package pt.aguiarvieira.vigilum.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String,
    @SerialName("expires_in") val expiresIn: Long,
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
private data class OAuthErrorBody(
    val error: String = "",
    @SerialName("error_description") val description: String = "",
)

/** The server answered with an OAuth error, e.g. invalid_grant. */
class OAuthException(val status: Int, val error: String, val description: String) :
    IOException("$error: $description") {
    /** The code or refresh token is no longer valid: the user must sign in again. */
    val isInvalidGrant: Boolean get() = error == "invalid_grant"
}

/** Calls the token and revocation endpoints (RFC 6749, 7636, 7009). */
class OAuthClient(private val client: OkHttpClient, private val json: Json) {

    suspend fun exchangeCode(tokenEndpoint: String, code: String, verifier: String, redirectUri: String): TokenResponse =
        token(tokenEndpoint, FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("client_id", CLIENT_ID)
            .add("code", code)
            .add("code_verifier", verifier)
            .add("redirect_uri", redirectUri)
            .build())

    suspend fun refresh(tokenEndpoint: String, refreshToken: String): TokenResponse =
        token(tokenEndpoint, FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("client_id", CLIENT_ID)
            .add("refresh_token", refreshToken)
            .build())

    /** Revokes a token, signing this app out on the server. Errors are ignored. */
    suspend fun revoke(revocationEndpoint: String, token: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(Request.Builder().url(revocationEndpoint).post(FormBody.Builder().add("token", token).build()).build())
                    .execute().close()
            }
        }
    }

    private suspend fun token(endpoint: String, body: FormBody): TokenResponse = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(endpoint).post(body).build()).execute().use { resp ->
            val text = resp.body.string()
            if (!resp.isSuccessful) {
                val err = runCatching { json.decodeFromString(OAuthErrorBody.serializer(), text) }.getOrNull()
                throw OAuthException(resp.code, err?.error.orEmpty().ifEmpty { "http_${resp.code}" }, err?.description.orEmpty())
            }
            json.decodeFromString(TokenResponse.serializer(), text)
        }
    }

    companion object {
        const val CLIENT_ID = "vigilum-android"
    }
}
