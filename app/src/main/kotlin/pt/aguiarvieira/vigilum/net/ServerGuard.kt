package pt.aguiarvieira.vigilum.net

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

/** Scheme, host and port: what the guard compares. */
data class Origin(val scheme: String, val host: String, val port: Int) {
    override fun toString() = "$scheme://$host:$port"

    companion object {
        fun of(url: HttpUrl) = Origin(url.scheme, url.host.lowercase(), url.port)
        fun of(url: String): Origin? = url.toHttpUrlOrNull()?.let(::of)
    }
}

/** A request to a host other than the Vigilum server was refused. */
class BlockedHostException(val origin: Origin) : IOException("refused to contact $origin: not the Vigilum server")

/**
 * Refuses every request (and redirect hop: it is a network interceptor) that
 * is not for an allowed origin: the signed-in server, and during sign-in the
 * server being checked. The app never contacts websites itself.
 */
class ServerGuard : Interceptor {
    private val allowed = AtomicReference<Set<Origin>>(emptySet())

    val origins: Set<Origin> get() = allowed.get()

    fun set(origins: Set<Origin>) = allowed.set(origins)

    fun add(origin: Origin) {
        allowed.updateAndGet { it + origin }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val origin = Origin.of(chain.request().url)
        if (origin !in allowed.get()) throw BlockedHostException(origin)
        return chain.proceed(chain.request())
    }
}
