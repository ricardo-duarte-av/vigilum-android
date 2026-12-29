package pt.aguiarvieira.vigilum.ui

import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.ui.navigation.Route
import pt.aguiarvieira.vigilum.ui.navigation.openEntry
import pt.aguiarvieira.vigilum.ui.navigation.openPage
import pt.aguiarvieira.vigilum.ui.navigation.openSource

/** The back stack is Sources, then optionally Articles, then optionally Reader. */
class NavigationTest {
    @Test
    fun openingASourceReplacesWhatWasOpen() {
        val stack = mutableListOf<NavKey>(Route.Sources)
        stack.openSource(Source.All)
        assertThat(stack).containsExactly(Route.Sources, Route.Articles(Source.All)).inOrder()

        stack.openEntry(7)
        stack.openSource(Source.Feed(10, "A"))
        assertThat(stack).containsExactly(Route.Sources, Route.Articles(Source.Feed(10, "A"))).inOrder()

        // The same source again changes nothing.
        stack.openSource(Source.Feed(10, "A"))
        assertThat(stack).hasSize(2)
    }

    @Test
    fun openingAnArticleReplacesTheOneOpen() {
        val stack = mutableListOf<NavKey>(Route.Sources, Route.Articles(Source.All))
        stack.openEntry(1)
        stack.openEntry(2)
        assertThat(stack).containsExactly(Route.Sources, Route.Articles(Source.All), Route.Reader(2)).inOrder()
    }

    @Test
    fun pagesOpenOverTheSources() {
        val stack = mutableListOf<NavKey>(Route.Sources, Route.Articles(Source.All), Route.Reader(3))
        stack.openPage(Route.Settings)
        assertThat(stack).containsExactly(Route.Sources, Route.Settings).inOrder()
        // Feeds from the settings goes on top, so back returns to the settings.
        stack.openPage(Route.Feeds())
        assertThat(stack).containsExactly(Route.Sources, Route.Settings, Route.Feeds()).inOrder()
        stack.openPage(Route.Feeds())
        assertThat(stack).hasSize(3)
        // So does Matrix.
        stack.removeAt(stack.lastIndex)
        stack.openPage(Route.Matrix)
        assertThat(stack).containsExactly(Route.Sources, Route.Settings, Route.Matrix).inOrder()
        // A shared address opens the feeds page from anywhere.
        stack.openSource(Source.All)
        stack.openPage(Route.Feeds("https://example.com"))
        assertThat(stack).containsExactly(Route.Sources, Route.Feeds("https://example.com")).inOrder()
    }
}
