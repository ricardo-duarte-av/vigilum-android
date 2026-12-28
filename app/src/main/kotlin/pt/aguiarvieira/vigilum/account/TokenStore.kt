package pt.aguiarvieira.vigilum.account

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores each account's tokens. */
interface TokenStore {
    suspend fun get(accountId: String): Tokens?
    suspend fun put(accountId: String, tokens: Tokens)
    suspend fun delete(accountId: String)
}

/** Encrypts and decrypts small secrets. */
interface SecretBox {
    fun seal(plain: ByteArray): ByteArray
    fun open(sealed: ByteArray): ByteArray
}

/** Tokens encrypted with a [SecretBox] in a DataStore, one entry per account. */
class EncryptedTokenStore(
    private val store: DataStore<Preferences>,
    private val box: SecretBox,
    private val json: Json,
) : TokenStore {
    override suspend fun get(accountId: String): Tokens? {
        val sealed = store.data.first()[key(accountId)] ?: return null
        return runCatching {
            json.decodeFromString(Tokens.serializer(), box.open(Base64.decode(sealed, Base64.NO_WRAP)).decodeToString())
        }.getOrNull() // A lost Keystore key (e.g. after a restore) means signing in again.
    }

    override suspend fun put(accountId: String, tokens: Tokens) {
        val sealed = Base64.encodeToString(box.seal(json.encodeToString(Tokens.serializer(), tokens).encodeToByteArray()), Base64.NO_WRAP)
        store.edit { it[key(accountId)] = sealed }
    }

    override suspend fun delete(accountId: String) {
        store.edit { it.remove(key(accountId)) }
    }

    private fun key(accountId: String) = stringPreferencesKey("tokens.$accountId")
}

/**
 * AES-256-GCM with a key that never leaves the Android Keystore. Output is
 * the 12-byte IV followed by the ciphertext.
 */
class KeystoreSecretBox(private val alias: String = "vigilum.tokens") : SecretBox {
    private val key: SecretKey by lazy {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    override fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, IV_SIZE))
        return cipher.doFinal(sealed, IV_SIZE, sealed.size - IV_SIZE)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
