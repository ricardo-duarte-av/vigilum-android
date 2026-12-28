package pt.aguiarvieira.vigilum.ui.navigation

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account

/** Where the user is. Keys are saved across process death. */
@Serializable
sealed interface Route : NavKey {
    @Serializable data object Sources : Route
    @Serializable data class Articles(val source: String) : Route
    @Serializable data class Reader(val entryId: Long) : Route
}

/**
 * One back stack; the list-detail scene strategy shows one, two or three of
 * its top entries side by side depending on the window size.
 */
@Composable
fun VigilumNavigation(account: Account, onSignOut: () -> Unit) {
    val backStack = rememberNavBackStack(Route.Sources)
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        sceneStrategies = listOf(rememberListDetailSceneStrategy()),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<Route.Sources>(metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { EmptyReader() })) {
                SourcesPlaceholder(account, onSignOut, onOpen = { backStack.add(Route.Articles(it)) })
            }
            entry<Route.Articles>(metadata = ListDetailSceneStrategy.detailPane()) {
                Placeholder(it.source)
            }
            entry<Route.Reader>(metadata = ListDetailSceneStrategy.extraPane()) {
                Placeholder("Article ${it.entryId}")
            }
        },
    )
}

@Composable
private fun SourcesPlaceholder(account: Account, onSignOut: () -> Unit, onOpen: (String) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                subtitle = {
                    Text(stringResource(R.string.signed_in_as, account.displayName, Uri.parse(account.serverUrl).host.orEmpty()))
                },
                actions = { TextButton(onClick = onSignOut) { Text(stringResource(R.string.sign_out)) } },
            )
        },
    ) { padding ->
        val sources = listOf(stringResource(R.string.all_articles), stringResource(R.string.starred))
        LazyColumn(Modifier.padding(padding)) {
            items(sources) { s ->
                ListItem(
                    headlineContent = { Text(s) },
                    modifier = Modifier.clickable { onOpen(s) },
                )
            }
        }
    }
}

@Composable
private fun Placeholder(title: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun EmptyReader() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.no_article_selected), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
