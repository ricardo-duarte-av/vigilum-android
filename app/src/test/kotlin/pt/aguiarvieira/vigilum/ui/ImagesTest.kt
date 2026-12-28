package pt.aguiarvieira.vigilum.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import pt.aguiarvieira.vigilum.testing.testAccount
import pt.aguiarvieira.vigilum.ui.images.imageUrl

class ImagesTest {
    private val account = testAccount("https://vigilum.example/sub/api/v1")

    @Test
    fun onlyTheServersOwnImages() {
        assertThat(imageUrl(account, "/img/sig/abc", 320)).isEqualTo("https://vigilum.example/sub/img/sig/abc?w=320")
        assertThat(imageUrl(account, "/img/sig/abc?x=1", 64)).isEqualTo("https://vigilum.example/sub/img/sig/abc?x=1&w=64")
        assertThat(imageUrl(account, "https://tracker.example/pixel.gif", 320)).isNull()
        assertThat(imageUrl(account, "//tracker.example/pixel.gif", 320)).isNull()
        assertThat(imageUrl(account, "", 320)).isNull()
        assertThat(imageUrl(account, "data:image/png;base64,AAAA", 320)).isEqualTo("data:image/png;base64,AAAA")
    }
}
