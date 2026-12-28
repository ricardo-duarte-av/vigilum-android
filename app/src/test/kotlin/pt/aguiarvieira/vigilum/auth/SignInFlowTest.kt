package pt.aguiarvieira.vigilum.auth

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pt.aguiarvieira.vigilum.account.AccountRepository
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.account.SessionState
import pt.aguiarvieira.vigilum.net.AuthInterceptor
import pt.aguiarvieira.vigilum.net.Discovery
import pt.aguiarvieira.vigilum.net.OAuthClient
import pt.aguiarvieira.vigilum.net.ServerGuard
import pt.aguiarvieira.vigilum.net.TokenAuthenticator
import pt.aguiarvieira.vigilum.net.VigilumApi
import pt.aguiarvieira.vigilum.testing.FakeTokenStore
import pt.aguiarvieira.vigilum.testing.base
import pt.aguiarvieira.vigilum.testing.dataStore
import pt.aguiarvieira.vigilum.testing.jsonResponse
import pt.aguiarvieira.vigilum.testing.testJson
import pt.aguiarvieira.vigilum.testing.tokenJson
import pt.aguiarvieira.vigilum.testing.wellKnown

/** Sign-in from address to authenticated API calls, against a mock server. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SignInFlowTest {
    @get:Rule val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val redirect = "pt.aguiarvieira.vigilum.debug:/oauth/callback"

    private lateinit var guard: ServerGuard
    private lateinit var tokens: FakeTokenStore
    private lateinit var accounts: AccountRepository
    private lateinit var session: Session
    private lateinit var manager: SignInManager
    private lateinit var apiClient: OkHttpClient

    @Before
    fun setUp() {
        server.start()
        guard = ServerGuard()
        val base = OkHttpClient.Builder().addNetworkInterceptor(guard).build()
        val oauth = OAuthClient(base, testJson)
        tokens = FakeTokenStore()
        accounts = AccountRepository(dataStore(tmp.root, "accounts", scope), testJson)
        session = Session(accounts, tokens, oauth, guard, scope)
        apiClient = base.newBuilder().addInterceptor(AuthInterceptor(session)).authenticator(TokenAuthenticator(session)).build()
        manager = SignInManager(
            Discovery(base, guard, testJson), oauth, VigilumApi(apiClient, testJson), session, accounts, guard,
            dataStore(tmp.root, "signin", scope), testJson, scope, redirect, deviceName = { "Pixel 10 Pro" },
        )
        runBlocking { withTimeout(5_000) { session.state.first { it !is SessionState.Loading } } }
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
    }

    private fun startSignIn(): Uri = runBlocking {
        server.enqueue(jsonResponse(wellKnown(server.base())))
        manager.authorizationUri(manager.discover(server.base())).also { server.takeRequest() }
    }

    private fun finish(redirectUri: Uri): SignInProgress = runBlocking { manager.complete(redirectUri) }

    @Test
    fun signsInAndUsesTheApi() {
        val auth = startSignIn()
        assertThat(auth.path).isEqualTo("/oauth/authorize")
        assertThat(auth.getQueryParameter("client_id")).isEqualTo("vigilum-android")
        assertThat(auth.getQueryParameter("redirect_uri")).isEqualTo(redirect)
        assertThat(auth.getQueryParameter("code_challenge_method")).isEqualTo("S256")
        assertThat(auth.getQueryParameter("device_name")).isEqualTo("Pixel 10 Pro")
        val state = auth.getQueryParameter("state")!!

        server.enqueue(jsonResponse(tokenJson("access-1", "refresh-1")))
        server.enqueue(jsonResponse("""{"id":7,"email":"me@example.org","name":"Me","is_admin":false}"""))
        val result = finish(Uri.parse("$redirect?code=the-code&state=$state"))
        assertThat(result).isEqualTo(SignInProgress.Idle)

        val tokenRequest = server.takeRequest()
        assertThat(tokenRequest.url.encodedPath).isEqualTo("/oauth/token")
        val form = tokenRequest.body!!.utf8()
        assertThat(form).contains("grant_type=authorization_code")
        assertThat(form).contains("code=the-code")
        assertThat(form).contains("code_verifier=")
        assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("Bearer access-1")

        val signedIn = session.state.value as SessionState.SignedIn
        assertThat(signedIn.account.userId).isEqualTo(7)
        assertThat(signedIn.account.serverUrl).isEqualTo(server.base())
        assertThat(tokens.tokens[signedIn.account.id]?.refreshToken).isEqualTo("refresh-1")

        // An expired access token is refreshed once, then the call is retried.
        server.enqueue(jsonResponse("""{"error":"invalid_token","message":"expired"}""", code = 401))
        server.enqueue(jsonResponse(tokenJson("access-2", "refresh-2")))
        server.enqueue(jsonResponse("""{"id":7,"email":"me@example.org"}"""))
        val me = apiClient.newCall(Request.Builder().url(signedIn.account.apiBase + "/me").build()).execute()
        assertThat(me.code).isEqualTo(200)
        me.close()
        assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("Bearer access-1")
        assertThat(server.takeRequest().body!!.utf8()).contains("refresh_token=refresh-1")
        assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("Bearer access-2")

        // A rejected refresh token signs the account out.
        server.enqueue(jsonResponse("""{"error":"invalid_token"}""", code = 401))
        server.enqueue(jsonResponse("""{"error":"invalid_grant","error_description":"refresh token reused"}""", code = 400))
        val gone = apiClient.newCall(Request.Builder().url(signedIn.account.apiBase + "/me").build()).execute()
        assertThat(gone.code).isEqualTo(401)
        gone.close()
        assertThat(session.state.value).isEqualTo(SessionState.SignedOut(expired = true))
        assertThat(tokens.tokens).isEmpty()
        assertThat(runBlocking { accounts.current() }).isNull()
    }

    @Test
    fun rejectsAForeignRedirect() {
        startSignIn()
        assertThat(finish(Uri.parse("$redirect?code=x&state=forged")))
            .isEqualTo(SignInProgress.Failed(SignInError.StateMismatch))
        // The pending request is used up: replaying the real one fails too.
        assertThat(finish(Uri.parse("$redirect?code=x&state=forged")))
            .isEqualTo(SignInProgress.Failed(SignInError.Expired))
        assertThat(session.state.value).isEqualTo(SessionState.SignedOut())
    }

    @Test
    fun reportsCancellation() {
        val state = startSignIn().getQueryParameter("state")
        assertThat(finish(Uri.parse("$redirect?error=access_denied&state=$state")))
            .isEqualTo(SignInProgress.Failed(SignInError.Cancelled))
    }

    @Test
    fun ignoresOtherLinks() {
        assertThat(manager.handleRedirect(Uri.parse("https://example.org/oauth/callback?code=x"))).isFalse()
    }

    @Test
    fun signOutRevokesOnTheServer() {
        val state = startSignIn().getQueryParameter("state")
        server.enqueue(jsonResponse(tokenJson("access-1", "refresh-1")))
        server.enqueue(jsonResponse("""{"id":7,"email":"me@example.org"}"""))
        finish(Uri.parse("$redirect?code=c&state=$state"))
        server.takeRequest(); server.takeRequest()

        server.enqueue(jsonResponse("{}"))
        runBlocking { session.signOut() }
        val revoke = server.takeRequest()
        assertThat(revoke.url.encodedPath).isEqualTo("/oauth/revoke")
        assertThat(revoke.body!!.utf8()).isEqualTo("token=refresh-1")
        assertThat(session.state.value).isEqualTo(SessionState.SignedOut())
    }
}
