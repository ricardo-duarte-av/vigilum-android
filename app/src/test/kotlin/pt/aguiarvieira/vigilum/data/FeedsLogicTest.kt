package pt.aguiarvieira.vigilum.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import pt.aguiarvieira.vigilum.data.sync.SyncCoordinator

class FeedsLogicTest {
    @Test
    fun typedAddressesGetAScheme() {
        assertThat(FeedsRepository.normalize(" example.com/feed ")).isEqualTo("https://example.com/feed")
        assertThat(FeedsRepository.normalize("http://example.com")).isEqualTo("http://example.com")
    }

    @Test
    fun sharedTextYieldsItsAddress() {
        assertThat(FeedsRepository.sharedUrl("A good blog https://blog.example.org/post?id=1.")).isEqualTo("https://blog.example.org/post?id=1")
        assertThat(FeedsRepository.sharedUrl("https://example.com")).isEqualTo("https://example.com")
        assertThat(FeedsRepository.sharedUrl("no address here")).isNull()
        assertThat(FeedsRepository.sharedUrl(null)).isNull()
    }

    @Test
    fun fullDownloadsFindTheServersImagesInArticles() {
        val html = """<p><img src="/img/abc/def?u=1&amp;s=2" alt=""></p><img src="https://elsewhere.example/x.png"><img src="/img/xyz">"""
        assertThat(SyncCoordinator.contentImages(html)).containsExactly("/img/abc/def?u=1&s=2", "/img/xyz").inOrder()
    }
}
