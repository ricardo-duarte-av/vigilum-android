package pt.aguiarvieira.vigilum.ui.sources

import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import coil3.compose.AsyncImage
import pt.aguiarvieira.vigilum.data.FeedItem
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.db.EntryListItem
import pt.aguiarvieira.vigilum.data.sync.SyncStatus
import pt.aguiarvieira.vigilum.ui.common.EmptyState
import pt.aguiarvieira.vigilum.ui.common.FeedIcon
import pt.aguiarvieira.vigilum.ui.common.SharedKeys
import pt.aguiarvieira.vigilum.ui.common.sharedHero
import pt.aguiarvieira.vigilum.ui.common.rememberArticleScheme
import pt.aguiarvieira.vigilum.ui.images.ImageWidth
import pt.aguiarvieira.vigilum.ui.images.imageUrl

@Composable
fun SourcesScreen(
    account: Account,
    selected: Source?,
    onOpen: (Source) -> Unit,
    onSignOut: () -> Unit,
    onFeeds: () -> Unit,
    onSettings: () -> Unit,
    viewModel: SourcesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SourcesContent(account, state, selected, onOpen, onSignOut, viewModel::refresh, viewModel::toggleFolder, onFeeds, onSettings)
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
    onFeeds: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    val host = Uri.parse(account.serverUrl).host.orEmpty()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                subtitle = { Text(stringResource(R.string.signed_in_as, account.displayName, host)) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings))
                    }
                    OverflowMenu(onSignOut, onFeeds)
                },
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
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { StatusBanner(state.status) }
                    item(key = "starred") {
                        SourceCard(
                            account = account,
                            icon = { Icon(painterResource(R.drawable.ic_star), null) },
                            title = stringResource(R.string.starred),
                            count = overview.starred,
                            countIsUnread = false,
                            latest = overview.latestStarred,
                            selected = selected == Source.Starred,
                            onClick = { onOpen(Source.Starred) },
                        )
                    }
                    item(key = "all") {
                        SourceCard(
                            account = account,
                            icon = { Icon(painterResource(R.drawable.ic_inbox), null) },
                            title = stringResource(R.string.all_articles),
                            count = overview.unread,
                            latest = overview.latest,
                            selected = selected == Source.All,
                            prominent = true,
                            onClick = { onOpen(Source.All) },
                        )
                    }
                    for (folder in overview.folders) {
                        val open = folder.folder.id !in state.collapsed
                        item(key = "folder-${folder.folder.id}") {
                            SourceCard(
                                account = account,
                                icon = { Icon(painterResource(R.drawable.ic_folder), null) },
                                title = folder.folder.name,
                                count = folder.unread,
                                latest = folder.latest,
                                selected = (selected as? Source.Folder)?.id == folder.folder.id,
                                onClick = { onOpen(Source.Folder(folder.folder.id, folder.folder.name)) },
                                trailing = {
                                    IconButton(onClick = { onToggleFolder(folder.folder.id) }) {
                                        Icon(
                                            painterResource(R.drawable.ic_expand_more),
                                            contentDescription = stringResource(
                                                if (open) R.string.collapse_folder else R.string.expand_folder, folder.folder.name,
                                            ),
                                            modifier = Modifier.rotate(if (open) 180f else 0f),
                                        )
                                    }
                                },
                            )
                        }
                        if (open) feeds(account, folder.feeds, selected, onOpen, indent = true)
                    }
                    if (overview.unfiled.isNotEmpty()) {
                        if (overview.folders.isNotEmpty()) {
                            item(key = "unfiled") {
                                Text(
                                    stringResource(R.string.unfiled_feeds),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 4.dp, top = 12.dp),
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
        SourceCard(
            account = account,
            icon = { FeedIcon(account, sub.icon, sub.title, modifier = Modifier.sharedHero(SharedKeys.feedIcon(sub.feedId))) },
            title = sub.title,
            warning = if (sub.errorCount >= 3 && sub.lastError.isNotEmpty()) {
                stringResource(R.string.feed_failing, sub.lastError)
            } else {
                null
            },
            count = f.unread,
            latest = f.latest,
            fallbackIcon = sub.icon,
            selected = (selected as? Source.Feed)?.feedId == sub.feedId,
            modifier = if (indent) Modifier.padding(start = 20.dp) else Modifier,
            onClick = { onOpen(Source.Feed(sub.feedId, sub.title)) },
        )
    }
}

/**
 * A source as a card: its name and unread count, and its newest article
 * with the article's colors (from its image, else the site icon).
 */
@Composable
private fun SourceCard(
    account: Account,
    icon: @Composable () -> Unit,
    title: String,
    count: Int,
    latest: EntryListItem?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    warning: String? = null,
    countIsUnread: Boolean = true,
    prominent: Boolean = false,
    fallbackIcon: String = "",
    trailing: (@Composable () -> Unit)? = null,
) {
    val res = LocalResources.current
    val context = LocalContext.current
    MaterialTheme(colorScheme = rememberArticleScheme(account, latest?.image.orEmpty(), latest?.icon ?: fallbackIcon)) {
        val c = MaterialTheme.colorScheme
        Card(
            onClick = onClick,
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = when {
                    selected -> c.primaryContainer
                    prominent || count > 0 -> c.secondaryContainer
                    else -> c.surfaceContainerHigh
                },
                contentColor = when {
                    selected -> c.onPrimaryContainer
                    prominent || count > 0 -> c.onSecondaryContainer
                    else -> c.onSurface
                },
            ),
            modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { this.selected = selected },
        ) {
            Row(Modifier.padding(start = 16.dp, end = if (trailing != null) 4.dp else 16.dp, top = 12.dp, bottom = 12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        icon()
                        Text(
                            title,
                            style = if (prominent) MaterialTheme.typography.titleLargeEmphasized else MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (count > 0) {
                            Badge(
                                containerColor = if (countIsUnread) c.primary else c.surfaceContainerHighest,
                                contentColor = if (countIsUnread) c.onPrimary else c.onSurfaceVariant,
                                modifier = Modifier.semantics {
                                    if (countIsUnread) contentDescription = res.getQuantityString(R.plurals.unread_count_description, count, count)
                                },
                            ) { Text(count.toString(), style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                    if (warning != null) {
                        Text(warning, style = MaterialTheme.typography.bodySmall, color = c.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (latest != null) {
                        Text(
                            latest.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            latest.feedTitle.takeIf { it != title }?.let { "$it · " }.orEmpty() +
                                relativeTime(context, latest.publishedAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                imageUrl(account, latest?.image.orEmpty(), ImageWidth.THUMB)?.let {
                    AsyncImage(
                        model = it,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(start = 12.dp).size(if (prominent) 88.dp else 72.dp)
                            .clip(MaterialTheme.shapes.medium).background(c.surfaceContainerHighest),
                    )
                }
                trailing?.let { Box(Modifier.align(Alignment.CenterVertically)) { it() } }
            }
        }
    }
}

private fun relativeTime(context: android.content.Context, at: Long): String =
    DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
        .toString()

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
private fun OverflowMenu(onSignOut: () -> Unit, onFeeds: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.manage_feeds)) }, onClick = { open = false; onFeeds() })
            DropdownMenuItem(text = { Text(stringResource(R.string.sign_out)) }, onClick = { open = false; onSignOut() })
        }
    }
}

