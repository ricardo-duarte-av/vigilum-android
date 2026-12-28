package pt.aguiarvieira.vigilum.account

import kotlinx.serialization.Serializable

/**
 * A signed-in account: one user on one Vigilum server. Everything the app
 * stores (tokens, cache, settings) is keyed by [id], so several accounts can
 * coexist later.
 */
@Serializable
data class Account(
    val id: String,
    /** The server's public URL, without a trailing slash. */
    val serverUrl: String,
    val apiBase: String,
    val tokenEndpoint: String,
    val revocationEndpoint: String,
    val userId: Long,
    val email: String,
    val name: String,
    val createdAt: Long,
) {
    val displayName: String get() = name.ifBlank { email }
    val insecure: Boolean get() = serverUrl.startsWith("http://")
}

/** All accounts on this install and which one is in use. */
@Serializable
data class AccountRegistry(
    val accounts: List<Account> = emptyList(),
    val currentId: String? = null,
) {
    val current: Account? get() = accounts.firstOrNull { it.id == currentId }
}

/** Tokens of one account. Times are Unix milliseconds. */
@Serializable
data class Tokens(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
)
