package pt.aguiarvieira.vigilum.auth

import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.account.AccountRepository
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.net.ApiException
import pt.aguiarvieira.vigilum.net.Discovery
import pt.aguiarvieira.vigilum.net.OAuthClient
import pt.aguiarvieira.vigilum.net.OAuthException
import pt.aguiarvieira.vigilum.net.Origin
import pt.aguiarvieira.vigilum.net.ServerGuard
import pt.aguiarvieira.vigilum.net.ServerInfo
import pt.aguiarvieira.vigilum.net.VigilumApi
import java.io.IOException
import java.util.UUID

/** What the sign-in screen shows while the browser part is going on. */
sealed interface SignInProgress {
    data object Idle : SignInProgress
    /** Back from the browser, exchanging the code. */
    data object Completing : SignInProgress
    data class Failed(val error: SignInError, val detail: String = "") : SignInProgress
}

enum class SignInError { Cancelled, Expired, StateMismatch, Server, Network }

/** A sign-in started in the browser, kept on disk in case the app is killed meanwhile. */
@Serializable
internal data class PendingSignIn(
    val state: String,
    val verifier: String,
    val server: ServerInfo,
    val createdAt: Long,
)

/**
 * OAuth authorization code + PKCE in a Custom Tab: [authorizationUri] starts,
 * [handleRedirect] finishes when the browser returns to the app.
 */
class SignInManager(
    private val discovery: Discovery,
    private val oauth: OAuthClient,
    private val api: VigilumApi,
    private val session: Session,
    private val accounts: AccountRepository,
    private val guard: ServerGuard,
    private val store: DataStore<Preferences>,
    private val json: Json,
    private val scope: CoroutineScope,
    /** pt.aguiarvieira.vigilum[.debug]:/oauth/callback */
    val redirectUri: String,
    private val deviceName: () -> String,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _progress = MutableStateFlow<SignInProgress>(SignInProgress.Idle)
    val progress: StateFlow<SignInProgress> = _progress.asStateFlow()

    suspend fun discover(input: String): ServerInfo = discovery.discover(input)

    /** Creates and remembers a sign-in request; open the result in a Custom Tab. */
    suspend fun authorizationUri(server: ServerInfo): Uri {
        val pending = PendingSignIn(Pkce.randomToken(), Pkce.newVerifier(), server, now())
        store.edit { it[PENDING] = json.encodeToString(PendingSignIn.serializer(), pending) }
        _progress.value = SignInProgress.Idle
        return Uri.parse(server.authorizationEndpoint).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", OAuthClient.CLIENT_ID)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("code_challenge", Pkce.challenge(pending.verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", pending.state)
            .appendQueryParameter("device_name", deviceName())
            .build()
    }

    /** Returns true if [uri] is the OAuth redirect; the sign-in then completes in the background. */
    fun handleRedirect(uri: Uri): Boolean {
        if (!uri.toString().startsWith("$redirectUri?") && uri.toString() != redirectUri) return false
        _progress.value = SignInProgress.Completing
        scope.launch { _progress.value = complete(uri) }
        return true
    }

    /** The user came back from the browser without finishing. */
    fun clearError() {
        if (_progress.value is SignInProgress.Failed) _progress.value = SignInProgress.Idle
    }

    internal suspend fun complete(uri: Uri): SignInProgress {
        val pending = store.data.first()[PENDING]?.let { runCatching { json.decodeFromString(PendingSignIn.serializer(), it) }.getOrNull() }
        store.edit { it.remove(PENDING) }
        if (pending == null || now() - pending.createdAt > PENDING_TTL_MS) {
            return SignInProgress.Failed(SignInError.Expired)
        }
        if (uri.getQueryParameter("state") != pending.state) return SignInProgress.Failed(SignInError.StateMismatch)
        uri.getQueryParameter("error")?.let { error ->
            return if (error == "access_denied") SignInProgress.Failed(SignInError.Cancelled)
            else SignInProgress.Failed(SignInError.Server, uri.getQueryParameter("error_description") ?: error)
        }
        val code = uri.getQueryParameter("code") ?: return SignInProgress.Failed(SignInError.Server, "no code")
        val server = pending.server
        // The process may have been restarted while in the browser.
        Origin.of(server.publicUrl)?.let(guard::add)
        return try {
            val tokens = oauth.exchangeCode(server.tokenEndpoint, code, pending.verifier, redirectUri)
            val user = api.me(server.apiBase, tokens.accessToken)
            // Signing in again as the same user on the same server keeps the
            // account (and its data).
            val existing = accounts.registry.first().accounts
                .firstOrNull { it.serverUrl == server.publicUrl && it.userId == user.id }
            val account = Account(
                id = existing?.id ?: UUID.randomUUID().toString(),
                serverUrl = server.publicUrl,
                apiBase = server.apiBase,
                tokenEndpoint = server.tokenEndpoint,
                revocationEndpoint = server.revocationEndpoint,
                userId = user.id,
                email = user.email,
                name = user.name,
                createdAt = existing?.createdAt ?: now(),
            )
            session.signIn(account, tokens)
            SignInProgress.Idle
        } catch (e: OAuthException) {
            SignInProgress.Failed(SignInError.Server, e.description.ifBlank { e.error })
        } catch (e: ApiException) {
            SignInProgress.Failed(SignInError.Server, e.message.orEmpty())
        } catch (e: IOException) {
            SignInProgress.Failed(SignInError.Network, e.message.orEmpty())
        }
    }

    private companion object {
        val PENDING = stringPreferencesKey("pending_signin")
        const val PENDING_TTL_MS = 15 * 60 * 1000L
    }
}
