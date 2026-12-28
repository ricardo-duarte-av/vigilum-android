package pt.aguiarvieira.vigilum.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pt.aguiarvieira.vigilum.data.FeedItem
import pt.aguiarvieira.vigilum.data.FolderItem
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.SourcesOverview
import pt.aguiarvieira.vigilum.data.db.EntryListItem
import pt.aguiarvieira.vigilum.data.db.FolderEntity
import pt.aguiarvieira.vigilum.data.db.SubscriptionEntity
import pt.aguiarvieira.vigilum.data.sync.SyncStatus
import pt.aguiarvieira.vigilum.testing.testAccount
import pt.aguiarvieira.vigilum.ui.articles.ArticleActions
import pt.aguiarvieira.vigilum.ui.articles.ArticlesContent
import pt.aguiarvieira.vigilum.ui.articles.ArticlesUiState
import pt.aguiarvieira.vigilum.ui.sources.SourcesContent
import pt.aguiarvieira.vigilum.ui.sources.SourcesUiState
import pt.aguiarvieira.vigilum.ui.theme.ThemeMode
import pt.aguiarvieira.vigilum.ui.theme.VigilumTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val account = testAccount("https://vigilum.example/api/v1").copy(name = "Me")

    private fun sub(id: Long, feedId: Long, title: String, folderId: Long? = null) = SubscriptionEntity(
        id = id, feedId = feedId, folderId = folderId, title = title, customTitle = "", feedUrl = "", siteUrl = "",
        icon = "", push = false, lastSuccessAt = 0, errorCount = 0, lastError = "",
    )

    @Test
    fun sourcesShowCountsFoldersAndFeeds() {
        val opened = mutableListOf<Source>()
        val toggled = mutableListOf<Long>()
        val overview = SourcesOverview(
            unread = 5, starred = 2,
            folders = listOf(FolderItem(FolderEntity(1, "Tech", 0), listOf(FeedItem(sub(1, 10, "Ars"), 3)))),
            unfiled = listOf(FeedItem(sub(2, 20, "Lone feed"), 2)),
        )
        compose.setContent {
            VigilumTheme(ThemeMode.Black) {
                SourcesContent(
                    account, SourcesUiState(overview), selected = null,
                    onOpen = { opened += it }, onSignOut = {}, onRefresh = {}, onToggleFolder = { toggled += it },
                )
            }
        }
        compose.onNodeWithText("Me · vigilum.example").assertIsDisplayed()
        compose.onNodeWithText("All articles").assertIsDisplayed()
        compose.onNodeWithText("5").assertIsDisplayed()
        compose.onNodeWithText("Ars").performClick()
        compose.onNodeWithText("Lone feed").performClick()
        compose.onNodeWithText("Tech").performClick()
        compose.onNodeWithContentDescription("Hide feeds in Tech").performClick()
        assertThat(opened).containsExactly(Source.Feed(10, "Ars"), Source.Feed(20, "Lone feed"), Source.Folder(1, "Tech")).inOrder()
        assertThat(toggled).containsExactly(1L)
    }

    @Test
    fun sourcesWithoutFeedsSayWhereToAddThem() {
        compose.setContent {
            VigilumTheme {
                SourcesContent(
                    account, SourcesUiState(SourcesOverview(0, 0, emptyList(), emptyList()), SyncStatus.Failed(true, "")),
                    selected = null, onOpen = {}, onSignOut = {}, onRefresh = {}, onToggleFolder = {},
                )
            }
        }
        compose.onNodeWithText("No feeds yet").assertIsDisplayed()
        compose.onNodeWithText("Offline. Showing saved articles.").assertIsDisplayed()
    }

    @Test
    fun articlesAreGroupedByDayAndOpen() {
        val actions = RecordingActions()
        val now = System.currentTimeMillis()
        val item = EntryListItem(
            id = 1, feedId = 10, feedTitle = "Ars", url = "", title = "A fresh article", summary = "What it says",
            image = "", icon = "", publishedAt = now, read = false, starred = true,
        )
        compose.setContent {
            VigilumTheme {
                ArticlesContent(
                    account, Source.All,
                    ArticlesUiState(loaded = true, items = listOf(item), layout = ListLayout.List),
                    selectedId = null, showBack = true, snackbar = SnackbarHostState(), actions = actions,
                )
            }
        }
        compose.onNodeWithText("Today").assertIsDisplayed()
        compose.onNodeWithText("What it says").assertIsDisplayed()
        compose.onNodeWithContentDescription("Starred").assertIsDisplayed()
        compose.onNodeWithText("A fresh article").performClick()
        compose.onNodeWithContentDescription("Mark all as read").performClick()
        compose.onNodeWithContentDescription("Layout").performClick()
        compose.onNodeWithText("Cards").performClick()
        compose.onNodeWithContentDescription("Show all articles").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        assertThat(actions.log).containsExactly("open 1", "markAll", "layout Cards", "unreadOnly false", "back").inOrder()
    }

    @Test
    fun emptyUnreadListIsCaughtUp() {
        compose.setContent {
            VigilumTheme {
                ArticlesContent(
                    account, Source.Feed(10, "Ars"), ArticlesUiState(loaded = true),
                    selectedId = null, showBack = false, snackbar = SnackbarHostState(), actions = RecordingActions(),
                )
            }
        }
        compose.onNodeWithText("Ars").assertIsDisplayed()
        compose.onNodeWithText("All caught up").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    private class RecordingActions : ArticleActions {
        val log = mutableListOf<String>()
        override fun back() { log += "back" }
        override fun open(item: EntryListItem) { log += "open ${item.id}" }
        override fun toggleRead(item: EntryListItem) { log += "read ${item.id}" }
        override fun toggleStar(item: EntryListItem) { log += "star ${item.id}" }
        override fun markAllRead() { log += "markAll" }
        override fun refresh() { log += "refresh" }
        override fun setUnreadOnly(unreadOnly: Boolean) { log += "unreadOnly $unreadOnly" }
        override fun setLayout(layout: ListLayout?) { log += "layout $layout" }
    }
}
