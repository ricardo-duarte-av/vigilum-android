package pt.aguiarvieira.vigilum.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.ui.navigation.VigilumNavigation
import pt.aguiarvieira.vigilum.ui.theme.ThemeMode
import pt.aguiarvieira.vigilum.ui.theme.VigilumTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class NavigationTest {
    @get:Rule val compose = createComposeRule()

    private val account = Account(
        id = "a", serverUrl = "https://vigilum.example", apiBase = "https://vigilum.example/api/v1",
        tokenEndpoint = "https://vigilum.example/oauth/token", revocationEndpoint = "https://vigilum.example/oauth/revoke",
        userId = 1, email = "me@example.org", name = "Me", createdAt = 0,
    )

    @Test
    fun phoneShowsOnePaneAndNavigates() {
        compose.setContent { VigilumTheme(ThemeMode.Black) { VigilumNavigation(account, onSignOut = {}) } }
        compose.onNodeWithText("Starred").assertIsDisplayed()
        compose.onNodeWithText("Me · vigilum.example").assertIsDisplayed()
        compose.onNodeWithText("All articles").performClick()
        compose.onNodeWithText("All articles").assertIsDisplayed()
        compose.onNodeWithText("Starred").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun tabletShowsListAndDetailSideBySide() {
        compose.setContent { VigilumTheme { VigilumNavigation(account, onSignOut = {}) } }
        compose.onNodeWithText("Starred").assertIsDisplayed()
        compose.onNodeWithText("Select an article to read it").assertIsDisplayed()
    }
}
