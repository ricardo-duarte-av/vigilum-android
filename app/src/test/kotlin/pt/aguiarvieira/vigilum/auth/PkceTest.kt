package pt.aguiarvieira.vigilum.auth

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PkceTest {
    @Test
    fun challengeMatchesRfc7636Example() {
        // RFC 7636, appendix B.
        assertThat(Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
            .isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM")
    }

    @Test
    fun verifiersAreLongRandomAndUrlSafe() {
        val a = Pkce.newVerifier()
        val b = Pkce.newVerifier()
        assertThat(a).hasLength(43)
        assertThat(a).matches("[A-Za-z0-9_-]+")
        assertThat(a).isNotEqualTo(b)
    }
}
