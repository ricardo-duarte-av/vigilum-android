package pt.aguiarvieira.vigilum.ui.sources

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.FeedItem
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.sync.SyncStatus
import pt.aguiarvieira.vigilum.ui.common.EmptyState
import pt.aguiarvieira.vigilum.ui.common.FeedIcon

@Composable
fun SourcesScreen(
    account: Account,
    selected: Source?,
    onOpen: (Source) -> Unit,
    onSignOut: () -> Unit,
    viewModel: SourcesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SourcesContent(account, state, selected, onOpen, onSignOut, viewModel::refresh, viewModel::toggleFolder)
}

@Composable
fun SourcesContent(
    account: Account,
    state: SourcesUiState,
    selected: Source?,
    onOpen: (Source) -> Unit,
    onSignOut: () -> Unit,
    onRefresh: () -> Unit,
    onToggleFolder: (Long) -> Unit,
) {
    val host = Uri.parse(account.serverUrl).host.orEmpty()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                subtitle = { Text(stringResource(R.string.signed_in_as, account.displayName, host)) },
                actions = { OverflowMenu(onSignOut) },
            )
        },
    ) { padding ->
        val overview = state.overview
        val running = state.status is SyncStatus.Running
        PullToRefreshBox(
            isRefreshing = state.refreshing && overview?.isEmpty == false,
            onRefresh = onRefresh,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            when {
                overview == null -> Unit
                overview.isEmpty && running -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(64.dp))
                }
                overview.isEmpty -> LazyColumn(Modifier.fillMaxSize()) {
                    item { StatusBanner(state.status) }
                    item {
                        EmptyState(stringResource(R.string.no_feeds_title), stringResource(R.string.no_feeds_text, host))
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    item { StatusBanner(state.status) }
                    item {
                        SourceRow(
                            icon = { Icon(painterResource(R.drawable.ic_inbox), null) },
                            title = stringResource(R.string.all_articles),
                            count = overview.unread,
                            selected = selected == Source.All,
                            onClick = { onOpen(Source.All) },
                        )
                    }
                    item {
                        SourceRow(
                            icon = { Icon(painterResource(R.drawable.ic_star), null) },
                            title = stringResource(R.string.starred),
                            count = overview.starred,
                            countIsUnread = false,
                            selected = selected == Source.Starred,
                            onClick = { onOpen(Source.Starred) },
                        )
                    }
                    for (folder in overview.folders) {
                        val open = folder.folder.id !in state.collapsed
                        item(key = "folder-${folder.folder.id}") {
                            FolderRow(
                                name = folder.folder.name,
                                count = folder.unread,
                                expanded = open,
                                selected = (selected as? Source.Folder)?.id == folder.folder.id,
                                onClick = { onOpen(Source.Folder(folder.folder.id, folder.folder.name)) },
                                onToggle = { onToggleFolder(folder.folder.id) },
                            )
                        }
                        if (open) feeds(account, folder.feeds, selected, onOpen, indent = true)
                    }
                    if (overview.unfiled.isNotEmpty()) {
                        if (overview.folders.isNotEmpty()) {
                            item {
                                Text(
                                    stringResource(R.string.unfiled_feeds),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                                )
                            }
                        }
                        feeds(account, overview.unfiled, selected, onOpen, indent = false)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.feeds(
    account: Account,
    feeds: List<FeedItem>,
    selected: Source?,
    onOpen: (Source) -> Unit,
    indent: Boolean,
) {
    items(feeds, key = { "feed-${it.subscription.id}" }) { f ->
        val sub = f.subscription
        SourceRow(
            icon = { FeedIcon(account, sub.icon, sub.title) },
            title = sub.title,
            supporting = if (sub.errorCount >= 3 && sub.lastError.isNotEmpty()) {
                stringResource(R.string.feed_failing, sub.lastError)
            } else {
                null
            },
            count = f.unread,
            selected = (selected as? Source.Feed)?.feedId == sub.feedId,
            indent = indent,
            onClick = { onOpen(Source.Feed(sub.feedId, sub.title)) },
        )
    }
}

@Composable
private fun SourceRow(
    icon: @Composable () -> Unit,
    title: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    supporting: String? = null,
    countIsUnread: Boolean = true,
    indent: Boolean = false,
) {
    val res = LocalResources.current
    ListItem(
        leadingContent = icon,
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = supporting?.let {
            { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.error) }
        },
        trailingContent = if (count > 0) {
            {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (countIsUnread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics {
                        if (countIsUnread) contentDescription = res.getQuantityString(R.plurals.unread_count_description, count, count)
                    },
                )
            }
        } else {
            null
        },
        colors = rowColors(selected),
        modifier = Modifier.selectable(selected = selected, onClick = onClick).padding(start = if (indent) 16.dp else 0.dp),
    )
}

@Composable
private fun FolderRow(
    name: String,
    count: Int,
    expanded: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onToggle: () -> Unit,
) {
    ListItem(
        leadingContent = { Icon(painterResource(R.drawable.ic_folder), null) },
        headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = rowColors(selected),
        modifier = Modifier.selectable(selected = selected, onClick = onClick),
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (count > 0) {
                    Badge(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                        Text(count.toString())
                    }
                }
                IconButton(onClick = onToggle) {
                    Icon(
                        painterResource(R.drawable.ic_expand_more),
                        contentDescription = stringResource(if (expanded) R.string.collapse_folder else R.string.expand_folder, name),
                        modifier = Modifier.rotate(if (expanded) 180f else 0f),
                    )
                }
            }
        },
    )
}

@Composable
private fun rowColors(selected: Boolean) = if (selected) {
    ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
} else {
    ListItemDefaults.colors()
}

@Composable
private fun StatusBanner(status: SyncStatus) {
    AnimatedVisibility(visible = status is SyncStatus.Failed) {
        val failed = status as? SyncStatus.Failed ?: return@AnimatedVisibility
        Surface(
            color = if (failed.offline) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                if (failed.offline) stringResource(R.string.sync_offline) else stringResource(R.string.sync_failed, failed.message),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun OverflowMenu(onSignOut: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.sign_out)) }, onClick = { open = false; onSignOut() })
        }
    }
}

