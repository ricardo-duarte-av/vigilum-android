package pt.aguiarvieira.vigilum.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

@Serializable
data class WellKnown(
    val server: String = "",
    val version: String = "",
    @SerialName("public_url") val publicUrl: String = "",
    val registration: String = "",
    val sso: Sso? = null,
    val oauth: OAuth? = null,
    val api: Api? = null,
    val push: Push = Push(),
) {
    @Serializable data class Sso(val label: String = "")

    @Serializable
    data class OAuth(
        @SerialName("authorization_endpoint") val authorizationEndpoint: String,
        @SerialName("token_endpoint") val tokenEndpoint: String,
        @SerialName("revocation_endpoint") val revocationEndpoint: String,
        @SerialName("client_ids") val clientIds: List<String> = emptyList(),
    )

    @Serializable data class Api(val base: String)

    @Serializable
    data class Push(
        val fcm: Fcm? = null,
        val unifiedpush: UnifiedPush? = null,
        val polling: Polling = Polling(),
    )

    @Serializable data class Fcm(@SerialName("project_id") val projectId: String)
    @Serializable data class UnifiedPush(@SerialName("vapid_public_key") val vapidPublicKey: String = "")
    @Serializable data class Polling(@SerialName("min_interval_seconds") val minIntervalSeconds: Int = 900)
}

/** A checked Vigilum server, ready to sign in to. */
@Serializable
data class ServerInfo(
    val publicUrl: String,
    val version: String,
    val ssoLabel: String?,
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val revocationEndpoint: String,
    val apiBase: String,
    /** The address the user typed, if it differs from [publicUrl]. */
    val enteredUrl: String,
    /** The Firebase project the server pushes through, if any. */
    val fcmProjectId: String? = null,
    /** The server's VAPID key when it supports UnifiedPush. */
    val unifiedPushVapid: String? = null,
) {
    /** Tokens and articles would travel unencrypted. */
    val insecure: Boolean get() = publicUrl.startsWith("http://")
    val host: String get() = publicUrl.toHttpUrlOrNull()?.host ?: publicUrl
}

/** Why an address is not a usable Vigilum server. */
sealed class DiscoveryException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class InvalidAddress : DiscoveryException("not a valid address")
    class Unreachable(cause: Throwable) : DiscoveryException("server unreachable", cause)
    class NotVigilum : DiscoveryException("not a Vigilum server")
    class AppsNotSupported : DiscoveryException("server does not support app sign-in")
    class Misconfigured(detail: String) : DiscoveryException(detail)
}

/** Reads and checks a server's `/.well-known/vigilum`. */
class Discovery(
    private val client: OkHttpClient,
    private val guard: ServerGuard,
    private val json: Json,
) {
    suspend fun discover(input: String): ServerInfo = withContext(Dispatchers.IO) {
        val base = normalize(input) ?: throw DiscoveryException.InvalidAddress()
        guard.add(Origin.of(base))
        val url = base.newBuilder().addPathSegments(".well-known/vigilum").build()
        val doc = try {
            client.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { resp ->
                if (!resp.isSuccessful) throw DiscoveryException.NotVigilum()
                runCatching { json.decodeFromString(WellKnown.serializer(), resp.body.string()) }.getOrElse { throw DiscoveryException.NotVigilum() }
            }
        } catch (e: DiscoveryException) {
            throw e
        } catch (e: IOException) {
            throw DiscoveryException.Unreachable(e)
        }
        check(doc, base)
    }

    private fun check(doc: WellKnown, entered: HttpUrl): ServerInfo {
        if (doc.server != "vigilum") throw DiscoveryException.NotVigilum()
        val oauth = doc.oauth ?: throw DiscoveryException.AppsNotSupported()
        val api = doc.api ?: throw DiscoveryException.AppsNotSupported()
        if (OAuthClient.CLIENT_ID !in oauth.clientIds) throw DiscoveryException.AppsNotSupported()
        val public = doc.publicUrl.toHttpUrlOrNull() ?: throw DiscoveryException.Misconfigured("server has no valid public URL")
        // Everything must be on the server's own address: the app talks to
        // nothing else.
        val origin = Origin.of(public)
        for (endpoint in listOf(oauth.authorizationEndpoint, oauth.tokenEndpoint, oauth.revocationEndpoint, api.base)) {
            if (Origin.of(endpoint) != origin) throw DiscoveryException.Misconfigured("server endpoint $endpoint is not on $origin")
        }
        guard.add(origin)
        return ServerInfo(
            publicUrl = public.toString().trimEnd('/'),
            version = doc.version,
            ssoLabel = doc.sso?.label?.takeIf { it.isNotBlank() },
            authorizationEndpoint = oauth.authorizationEndpoint,
            tokenEndpoint = oauth.tokenEndpoint,
            revocationEndpoint = oauth.revocationEndpoint,
            apiBase = api.base.trimEnd('/'),
            enteredUrl = entered.toString().trimEnd('/'),
            fcmProjectId = doc.push.fcm?.projectId?.takeIf { it.isNotBlank() },
            unifiedPushVapid = doc.push.unifiedpush?.vapidPublicKey?.takeIf { it.isNotBlank() },
        )
    }

    companion object {
        /**
         * Turns what the user typed into a base URL: https:// unless a scheme
         * is given; query and fragment dropped; a path (a server under a
         * sub-path) kept.
         */
        fun normalize(input: String): HttpUrl? {
            val trimmed = input.trim().trimEnd('/')
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
            val withScheme = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(trimmed)) trimmed else "https://$trimmed"
            val url = withScheme.toHttpUrlOrNull() ?: return null
            if (url.host.isEmpty()) return null
            return url.newBuilder().query(null).fragment(null)
                .encodedPath(url.encodedPath.trimEnd('/').ifEmpty { "/" })
                .build()
        }
    }
}
