package pt.aguiarvieira.vigilum.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** PKCE (RFC 7636) with the S256 method. */
object Pkce {
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    /** A random 43-character verifier (32 bytes). */
    fun newVerifier(): String = randomToken(32)

    fun challenge(verifier: String): String =
        encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    /** A random URL-safe string, e.g. for the OAuth state. */
    fun randomToken(bytes: Int = 16): String = encoder.encodeToString(ByteArray(bytes).also(random::nextBytes))
}
