package pt.aguiarvieira.vigilum.net

import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import pt.aguiarvieira.vigilum.account.Session

/** Adds the access token to requests for the signed-in server's API. */
class AuthInterceptor(private val session: Session) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val account = session.currentAccount
        val token = session.accessToken()
        if (account == null || token == null || request.header("Authorization") != null ||
            !request.url.toString().startsWith(account.apiBase + "/")
        ) {
            return chain.proceed(request)
        }
        return chain.proceed(request.newBuilder().header("Authorization", "Bearer $token").build())
    }
}

/** On 401, refreshes the token once and retries; gives up if that fails. */
class TokenAuthenticator(private val session: Session) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val sent = response.request.header("Authorization")?.removePrefix("Bearer ") ?: return null
        if (response.priorResponse != null) return null // already retried once
        val fresh = runBlocking { session.refreshAfter(sent) } ?: return null
        return response.request.newBuilder().header("Authorization", "Bearer $fresh").build()
    }
}
