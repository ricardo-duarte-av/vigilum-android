package pt.aguiarvieira.vigilum.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pt.aguiarvieira.vigilum.net.OAuthClient
import pt.aguiarvieira.vigilum.net.OAuthException
import pt.aguiarvieira.vigilum.net.Origin
import pt.aguiarvieira.vigilum.net.ServerGuard
import pt.aguiarvieira.vigilum.net.TokenResponse
import java.io.IOException

sealed interface SessionState {
    data object Loading : SessionState
    /** [expired] when the server ended the session (sign in again). */
    data class SignedOut(val expired: Boolean = false) : SessionState
    data class SignedIn(val account: Account) : SessionState
}

/**
 * The current account and its tokens. Tokens are cached in memory for the
 * HTTP interceptor; a refresh happens at most once at a time.
 */
class Session(
    private val accounts: AccountRepository,
    private val tokens: TokenStore,
    private val oauth: OAuthClient,
    private val guard: ServerGuard,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val mutex = Mutex()
    @Volatile private var account: Account? = null
    @Volatile private var cached: Tokens? = null

    init {
        scope.launch {
            val current = accounts.current()
            val t = current?.let { tokens.get(it.id) }
            if (current != null && t != null) activate(current, t) else _state.value = SessionState.SignedOut()
        }
    }

    val currentAccount: Account? get() = account

    /** The access token for requests, or null when signed out. */
    fun accessToken(): String? = cached?.accessToken

    /** Stores a new account and its tokens and makes it current. */
    suspend fun signIn(account: Account, response: TokenResponse) = mutex.withLock {
        val t = response.toTokens()
        tokens.put(account.id, t)
        accounts.add(account)
        activate(account, t)
    }

    /**
     * Called after a request failed with 401 using [failedToken]. Returns a
     * token to retry with, or null if the user must sign in again. Concurrent
     * callers share one refresh.
     */
    suspend fun refreshAfter(failedToken: String): String? = mutex.withLock {
        val acc = account ?: return null
        val current = cached ?: return null
        if (current.accessToken != failedToken) return current.accessToken // already refreshed
        try {
            val t = oauth.refresh(acc.tokenEndpoint, current.refreshToken).toTokens()
            tokens.put(acc.id, t)
            cached = t
            t.accessToken
        } catch (e: OAuthException) {
            if (e.isInvalidGrant || e.status == 400 || e.status == 401) {
                endLocally(acc, expired = true)
            }
            null
        } catch (_: IOException) {
            null // offline: keep the session, retry later
        }
    }

    /** Signs out: revokes the tokens on the server (best effort) and forgets them. */
    suspend fun signOut() {
        val (acc, t) = mutex.withLock {
            val acc = account ?: return
            val t = cached
            endLocally(acc, expired = false)
            acc to t
        }
        t?.let { oauth.revoke(acc.revocationEndpoint, it.refreshToken) }
    }

    private suspend fun endLocally(acc: Account, expired: Boolean) {
        tokens.delete(acc.id)
        accounts.remove(acc.id)
        account = null
        cached = null
        // Keep the origin allowed until revocation is sent; it is replaced
        // on the next sign-in.
        _state.value = SessionState.SignedOut(expired)
    }

    private fun activate(acc: Account, t: Tokens) {
        account = acc
        cached = t
        Origin.of(acc.serverUrl)?.let { guard.set(setOf(it)) }
        _state.value = SessionState.SignedIn(acc)
    }

    private fun TokenResponse.toTokens() = Tokens(accessToken, refreshToken, now() + expiresIn * 1000)
}
