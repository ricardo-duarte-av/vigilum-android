package pt.aguiarvieira.vigilum.push

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Base64

/** Against RFC 8291's example, the same vector the server's encryption is tested with. */
class WebPushTest {
    private fun b64(s: String) = Base64.getUrlDecoder().decode(s)

    private val uaPrivate = WebPush.privateKey(b64("q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94"))
    private val uaPublic = b64("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4")
    private val auth = b64("BTBZMqHH6r4Tts7J_aSIgg")
    private val body = b64(
        "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN",
    )

    @Test
    fun decryptsTheRfcExample() {
        val plain = WebPush.decrypt(body, uaPublic, auth, WebPush.agreeWith(uaPrivate))
        assertThat(String(plain)).isEqualTo("When I grow up, I want to be a watermelon")
    }

    @Test
    fun rejectsTamperingAndWrongSecrets() {
        val tampered = body.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertThrows(WebPush.DecryptException::class.java) {
            WebPush.decrypt(tampered, uaPublic, auth, WebPush.agreeWith(uaPrivate))
        }
        assertThrows(WebPush.DecryptException::class.java) {
            WebPush.decrypt(body, uaPublic, ByteArray(16), WebPush.agreeWith(uaPrivate))
        }
        assertThrows(WebPush.DecryptException::class.java) {
            WebPush.decrypt(body.copyOf(40), uaPublic, auth, WebPush.agreeWith(uaPrivate))
        }
    }

    @Test
    fun publicKeysRoundTrip() {
        val key = WebPush.publicKey(uaPublic) as java.security.interfaces.ECPublicKey
        assertThat(WebPush.rawPublicKey(key)).isEqualTo(uaPublic)
    }
}
