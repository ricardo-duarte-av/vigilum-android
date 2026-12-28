package pt.aguiarvieira.vigilum.push

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import javax.crypto.KeyAgreement

/**
 * This install's Web Push keys: a P-256 key pair whose private half never
 * leaves the Android Keystore (ECDH happens inside it), and a random
 * 16-byte auth secret. Used for FCM; UnifiedPush keys are the connector's.
 */
class PushKeys(context: Context) {
    private val prefs = context.getSharedPreferences("push_keys", Context.MODE_PRIVATE)

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun entry(): Pair<PrivateKey, ECPublicKey> {
        val ks = keyStore()
        val existing = ks.getEntry(ALIAS, null) as? KeyStore.PrivateKeyEntry
        if (existing != null) return existing.privateKey to (existing.certificate.publicKey as ECPublicKey)
        val pair = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
            initialize(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_AGREE_KEY)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .build(),
            )
            generateKeyPair()
        }
        return pair.private to (pair.public as ECPublicKey)
    }

    /** Our public key, uncompressed, base64url (for the server). */
    fun publicKey(): String = b64(WebPush.rawPublicKey(entry().second))

    fun publicKeyRaw(): ByteArray = WebPush.rawPublicKey(entry().second)

    @Synchronized
    fun authSecretRaw(): ByteArray {
        prefs.getString(AUTH, null)?.let { return Base64.decode(it, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }
        val secret = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit { putString(AUTH, b64(secret)) }
        return secret
    }

    fun authSecret(): String = b64(authSecretRaw())

    /** ECDH in the Keystore. */
    fun agree(peer: PublicKey): ByteArray = KeyAgreement.getInstance("ECDH", "AndroidKeyStore").run {
        init(entry().first)
        doPhase(peer, true)
        generateSecret()
    }

    fun decrypt(body: ByteArray): ByteArray = WebPush.decrypt(body, publicKeyRaw(), authSecretRaw(), ::agree)

    private companion object {
        const val ALIAS = "vigilum.push"
        const val AUTH = "auth"
        fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
