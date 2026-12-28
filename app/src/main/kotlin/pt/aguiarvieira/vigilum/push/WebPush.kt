package pt.aguiarvieira.vigilum.push

import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Web Push message encryption (RFC 8291, aes128gcm content coding of RFC
 * 8188), the receiving side: what the server encrypts every notification
 * with, so FCM sees only ciphertext.
 */
object WebPush {
    class DecryptException(message: String) : Exception(message)

    private val p256: ECParameterSpec by lazy {
        AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            .getParameterSpec(ECParameterSpec::class.java)
    }

    /**
     * Decrypts [body]. [agree] does ECDH between our private key and the
     * sender's public key (65 bytes, uncompressed); [receiverPublic] is our
     * public key in the same form, [authSecret] our 16-byte secret.
     */
    fun decrypt(body: ByteArray, receiverPublic: ByteArray, authSecret: ByteArray, agree: (PublicKey) -> ByteArray): ByteArray {
        if (body.size < 21 + 65 + 17) throw DecryptException("push body too short")
        val salt = body.copyOfRange(0, 16)
        val idLen = body[20].toInt() and 0xff
        if (idLen != 65 || body.size < 21 + idLen + 17) throw DecryptException("unexpected key id")
        val senderPublic = body.copyOfRange(21, 21 + idLen)
        val ciphertext = body.copyOfRange(21 + idLen, body.size)

        val ecdhSecret = agree(publicKey(senderPublic))
        val keyInfo = "WebPush: info\u0000".toByteArray() + receiverPublic + senderPublic
        val ikm = hkdf(authSecret, ecdhSecret, keyInfo, 32)
        val cek = hkdf(salt, ikm, "Content-Encoding: aes128gcm\u0000".toByteArray(), 16)
        val nonce = hkdf(salt, ikm, "Content-Encoding: nonce\u0000".toByteArray(), 12)

        val plain = try {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(cek, "AES"), GCMParameterSpec(128, nonce))
                doFinal(ciphertext)
            }
        } catch (e: Exception) {
            throw DecryptException("cannot decrypt: ${e.javaClass.simpleName}")
        }
        // One final record: content, the 0x02 delimiter, then zero padding.
        var i = plain.size - 1
        while (i >= 0 && plain[i] == 0.toByte()) i--
        if (i < 0 || plain[i] != 2.toByte()) throw DecryptException("bad padding")
        return plain.copyOfRange(0, i)
    }

    /** HKDF-SHA256 with one expand block (enough for up to 32 bytes). */
    private fun hkdf(salt: ByteArray, ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmac(salt, ikm)
        return hmac(prk, info + byteArrayOf(1)).copyOf(length)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    /** A P-256 public key from its uncompressed form (0x04 || X || Y). */
    fun publicKey(raw: ByteArray): PublicKey {
        if (raw.size != 65 || raw[0] != 4.toByte()) throw DecryptException("bad public key")
        val point = ECPoint(BigInteger(1, raw.copyOfRange(1, 33)), BigInteger(1, raw.copyOfRange(33, 65)))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, p256))
    }

    /** A P-256 private key from its 32-byte scalar (tests). */
    fun privateKey(d: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, d), p256))

    /** The uncompressed form of a P-256 public key. */
    fun rawPublicKey(key: ECPublicKey): ByteArray =
        ByteBuffer.allocate(65).put(4).put(fixed(key.w.affineX)).put(fixed(key.w.affineY)).array()

    private fun fixed(n: BigInteger): ByteArray {
        val b = n.toByteArray()
        return when {
            b.size == 32 -> b
            b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
            else -> ByteArray(32 - b.size) + b
        }
    }

    /** ECDH with a software key (tests); the app uses the Keystore. */
    fun agreeWith(private: PrivateKey): (PublicKey) -> ByteArray = { peer ->
        KeyAgreement.getInstance("ECDH").run {
            init(private)
            doPhase(peer, true)
            generateSecret()
        }
    }
}
