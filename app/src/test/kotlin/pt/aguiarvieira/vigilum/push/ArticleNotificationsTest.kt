package pt.aguiarvieira.vigilum.push

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pt.aguiarvieira.vigilum.testing.testAccount

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArticleNotificationsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private lateinit var notifications: ArticleNotifications

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications = ArticleNotifications(app, ImageLoader(app))
    }

    private fun tags() = manager.activeNotifications.map { it.tag }.toSet()

    @Test
    fun dismissRemovesReadArticlesThenTheSummary() = runTest {
        val entries = (1L..3L).map { PushPayload.Entry(id = it, feedId = 7, feed = "Orbital Weekly", title = "Story $it") }
        notifications.show(testAccount("https://vigilum.example/api/v1"), PushPayload(type = PushPayload.ENTRIES, total = 5, entries = entries))
        assertThat(tags()).containsExactly("entry:1", "entry:2", "entry:3", "summary")

        notifications.dismiss(listOf(1L))
        assertThat(tags()).containsExactly("entry:2", "entry:3", "summary")

        // Unknown IDs are fine; the summary goes with the last article.
        notifications.dismiss(listOf(2L, 3L, 999L))
        assertThat(tags()).isEmpty()
    }
}
