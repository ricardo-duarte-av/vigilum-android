package pt.aguiarvieira.vigilum.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.push.ArticleNotifications
import pt.aguiarvieira.vigilum.ui.articles.ArticlesScreen
import pt.aguiarvieira.vigilum.ui.common.Expanding
import pt.aguiarvieira.vigilum.ui.common.LocalEntryAnimationScope
import pt.aguiarvieira.vigilum.ui.common.LocalSharedTransitionScope
import pt.aguiarvieira.vigilum.ui.feeds.FeedsScreen
import pt.aguiarvieira.vigilum.ui.settings.MatrixScreen
import pt.aguiarvieira.vigilum.ui.settings.SettingsScreen
import pt.aguiarvieira.vigilum.ui.reader.ReaderScreen
import pt.aguiarvieira.vigilum.ui.sources.SourcesScreen

/** Where the user is. Keys are saved across process death. */
@Serializable
sealed interface Route : NavKey {
    @Serializable data object Sources : Route
    @Serializable data class Articles(val source: Source) : Route
    /** [source]: the list it was opened from, which the reader pages through. */
    @Serializable data class Reader(val entryId: Long, val source: Source? = null) : Route
    /** [addUrl]: an address shared to the app, to subscribe to. */
    @Serializable data class Feeds(val addUrl: String? = null) : Route
    @Serializable data object Settings : Route
    @Serializable data object Matrix : Route
}

/** A full-screen page over the sources (feeds, settings). */
internal fun MutableList<NavKey>.openPage(route: Route) {
    if (lastOrNull() == route) return
    if ((route is Route.Feeds || route is Route.Matrix) && lastOrNull() is Route.Settings) {
        add(route)
        return
    }
    while (size > 1) removeAt(lastIndex)
    add(route)
}

/** The back stack is always Sources, then optionally Articles, then optionally Reader. */
internal fun MutableList<NavKey>.openSource(source: Source) {
    if (size == 2 && (last() as? Route.Articles)?.source == source) return
    while (size > 1) removeAt(lastIndex)
    add(Route.Articles(source))
}

internal fun MutableList<NavKey>.openEntry(entryId: Long, source: Source? = null) {
    if (last() is Route.Reader) removeAt(lastIndex)
    add(Route.Reader(entryId, source))
}

/**
 * One back stack; the list-detail scene strategy shows one, two or three of
 * its top entries side by side depending on the window size.
 */
@Composable
fun VigilumNavigation(account: Account, onSignOut: () -> Unit) {
    val backStack = rememberNavBackStack(Route.Sources)
    // How many panes fit side by side, as the scene strategy decides.
    val panes = calculatePaneScaffoldDirective(currentWindowAdaptiveInfo()).maxHorizontalPartitions
    val currentSource = (backStack.lastOrNull { it is Route.Articles } as? Route.Articles)?.source
    val reader = backStack.lastOrNull() as? Route.Reader
    // The article the reader's pager is on, which the list highlights.
    var shownEntry by rememberSaveable { mutableStateOf<Long?>(null) }
    val currentEntry = if (reader == null) null else shownEntry ?: reader.entryId
    LaunchedEffect(Unit) {
        Incoming.addFeed.filterNotNull().collect { url ->
            backStack.openPage(Route.Feeds(url))
            Incoming.addFeed.value = null
        }
    }
    // An article tapped in a notification: its feed, then the article.
    LaunchedEffect(Unit) {
        ArticleNotifications.openRequests.filterNotNull().collect { open ->
            val source = if (open.feedId > 0) Source.Feed(open.feedId, open.feedName) else Source.All
            backStack.openSource(source)
            shownEntry = open.entryId
            backStack.openEntry(open.entryId, source)
            ArticleNotifications.openRequests.value = null
        }
    }
    // The reader closed: the next one opens normally unless a tile expands again.
    // (After the pop's transition has started, so it still shrinks into the tile.)
    val readerOpen = backStack.any { it is Route.Reader }
    LaunchedEffect(readerOpen) {
        if (!readerOpen) {
            delay(1_000)
            if (backStack.none { it is Route.Reader }) Expanding.entryId = null
        }
    }
    // Screen changes move with the expressive motion scheme's springs.
    val motion = MaterialTheme.motionScheme
    val slide = motion.defaultSpatialSpec<IntOffset>()
    val scale = motion.defaultSpatialSpec<Float>()
    val fade = motion.defaultEffectsSpec<Float>()
    SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavDisplay(
                backStack = backStack,
                sharedTransitionScope = this,
                // A container transform (gallery tile to article) moves only the
                // container: the screens themselves stay still and stay composed
                // until it is done.
                transitionSpec = {
                    if (Expanding.entryId != null) {
                        EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished
                    } else {
                        (slideInHorizontally(slide) { it / 5 } + fadeIn(fade)) togetherWith
                            (slideOutHorizontally(slide) { -it / 10 } + fadeOut(fade))
                    }
                },
                popTransitionSpec = {
                    if (Expanding.entryId != null) {
                        EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished
                    } else {
                        (slideInHorizontally(slide) { -it / 10 } + fadeIn(fade)) togetherWith
                            (slideOutHorizontally(slide) { it / 5 } + fadeOut(fade))
                    }
                },
                // The back gesture drives this frame by frame (Material's predictive
                // back): the screen shrinks, rounds its corners and moves toward the
                // swiped edge while the one behind comes up. Shared elements follow
                // the gesture too, so a reader opened from a tile shrinks into it.
                predictivePopTransitionSpec = { edge ->
                    if (Expanding.entryId != null) {
                        EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished
                    } else {
                        val toward = if (edge == EDGE_RIGHT) -1 else 1
                        (fadeIn(fade, initialAlpha = 0.5f) + scaleIn(scale, initialScale = 0.95f)) togetherWith
                            (scaleOut(scale, targetScale = 0.9f) + slideOutHorizontally(slide) { toward * it / 8 } + fadeOut(fade))
                    }
                },
                onBack = { backStack.removeLastOrNull() },
                sceneStrategies = listOf(rememberListDetailSceneStrategy()),
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = entryProvider {
                    entry<Route.Sources>(metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { Placeholder() })) {
                        Animated {
                            SourcesScreen(
                                account = account,
                                selected = if (panes > 1) currentSource else null,
                                onOpen = { backStack.openSource(it) },
                                onSignOut = onSignOut,
                                onFeeds = { backStack.openPage(Route.Feeds()) },
                                onSettings = { backStack.openPage(Route.Settings) },
                            )
                        }
                    }
                    entry<Route.Feeds> { route ->
                        Animated { FeedsScreen(account = account, addUrl = route.addUrl, onBack = { backStack.removeLastOrNull() }) }
                    }
                    entry<Route.Settings> {
                        Animated {
                            SettingsScreen(
                                account = account,
                                onBack = { backStack.removeLastOrNull() },
                                onManageFeeds = { backStack.openPage(Route.Feeds()) },
                                onMatrix = { backStack.openPage(Route.Matrix) },
                            )
                        }
                    }
                    entry<Route.Matrix> {
                        Animated { MatrixScreen(onBack = { backStack.removeLastOrNull() }) }
                    }
                    entry<Route.Articles>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                        Animated {
                            ArticlesScreen(
                                account = account,
                                source = route.source,
                                selectedId = if (panes > 1) currentEntry else null,
                                showBack = panes == 1,
                                onBack = { backStack.removeLastOrNull() },
                                onOpen = {
                                    shownEntry = it.id
                                    backStack.openEntry(it.id, route.source)
                                },
                            )
                        }
                    }
                    entry<Route.Reader>(metadata = ListDetailSceneStrategy.extraPane()) { route ->
                        Animated {
                            ReaderScreen(
                                account = account,
                                entryId = route.entryId,
                                source = route.source,
                                showBack = panes < 3,
                                onBack = { backStack.removeLastOrNull() },
                                onShown = { shownEntry = it },
                            )
                        }
                    }
                },
            )
        }
    }
}

/**
 * Gives the entry's content the navigation's animation, for shared elements,
 * and rounds the corners of a screen as it leaves (as in Material's
 * predictive back), except while a container transform holds it still.
 */
@Composable
private fun Animated(content: @Composable () -> Unit) {
    val scope = LocalNavAnimatedContentScope.current
    val corner by scope.transition.animateDp(label = "corner") { state ->
        if (state == EnterExitState.PostExit && Expanding.entryId == null) 28.dp else 0.dp
    }
    Box(Modifier.clip(RoundedCornerShape(corner))) {
        CompositionLocalProvider(LocalEntryAnimationScope provides scope, content = content)
    }
}

/** NavigationEvent.EDGE_RIGHT: the back gesture started at the right edge. */
private const val EDGE_RIGHT = 1

@Composable
private fun Placeholder() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.no_article_selected), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
