package pt.aguiarvieira.vigilum.ui.articles

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.db.EntryListItem
import pt.aguiarvieira.vigilum.ui.common.EmptyState
import pt.aguiarvieira.vigilum.ui.common.FeedIcon
import pt.aguiarvieira.vigilum.ui.common.UnreadDot
import pt.aguiarvieira.vigilum.ui.common.dayLabel
import pt.aguiarvieira.vigilum.ui.common.dayOf
import pt.aguiarvieira.vigilum.ui.common.timeFormatter
import pt.aguiarvieira.vigilum.ui.images.ImageWidth
import pt.aguiarvieira.vigilum.ui.images.imageUrl

@Composable
fun sourceTitle(source: Source): String = when (source) {
    Source.All -> stringResource(R.string.all_articles)
    Source.Starred -> stringResource(R.string.starred)
    is Source.Folder -> source.name
    is Source.Feed -> source.name
}

@Composable
fun ArticlesScreen(
    account: Account,
    source: Source,
    selectedId: Long?,
    showBack: Boolean,
    onBack: () -> Unit,
    onOpen: (EntryListItem) -> Unit,
    viewModel: ArticlesViewModel = hiltViewModel<ArticlesViewModel, ArticlesViewModel.Factory>(
        creationCallback = { it.create(source) },
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val res = LocalResources.current
    val undoLabel = stringResource(R.string.undo)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ArticlesEvent.MarkedAllRead -> {
                    val n = event.undo.ids.size
                    val result = snackbar.showSnackbar(
                        res.getQuantityString(R.plurals.marked_read, n, n),
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoMarkAll(event.undo)
                }
            }
        }
    }

    val currentOnBack by rememberUpdatedState(onBack)
    val currentOnOpen by rememberUpdatedState(onOpen)
    val actions = remember(viewModel) {
        object : ArticleActions {
            override fun back() = currentOnBack()
            override fun open(item: EntryListItem) {
                viewModel.opened(item)
                currentOnOpen(item)
            }
            override fun toggleRead(item: EntryListItem) = viewModel.toggleRead(item)
            override fun toggleStar(item: EntryListItem) = viewModel.toggleStar(item)
            override fun markAllRead() = viewModel.markAllRead()
            override fun refresh() = viewModel.refresh()
            override fun setUnreadOnly(unreadOnly: Boolean) = viewModel.setUnreadOnly(unreadOnly)
            override fun setLayout(layout: ListLayout) = viewModel.setLayout(layout)
        }
    }
    ArticlesContent(account, source, state, selectedId, showBack, snackbar, actions)
}

/** What the article list can do. */
interface ArticleActions {
    fun back()
    fun open(item: EntryListItem)
    fun toggleRead(item: EntryListItem)
    fun toggleStar(item: EntryListItem)
    fun markAllRead()
    fun refresh()
    fun setUnreadOnly(unreadOnly: Boolean)
    fun setLayout(layout: ListLayout)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArticlesContent(
    account: Account,
    source: Source,
    state: ArticlesUiState,
    selectedId: Long?,
    showBack: Boolean,
    snackbar: SnackbarHostState,
    actions: ArticleActions,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(sourceTitle(source), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (showBack) {
                        IconButton(onClick = actions::back) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (source != Source.Starred) {
                        val label = stringResource(if (state.unreadOnly) R.string.show_all else R.string.show_unread)
                        Action(label, R.drawable.ic_filter_list, highlighted = state.unreadOnly) {
                            actions.setUnreadOnly(!state.unreadOnly)
                        }
                    }
                    val cards = state.layout == ListLayout.Cards
                    Action(
                        stringResource(if (cards) R.string.layout_list else R.string.layout_cards),
                        if (cards) R.drawable.ic_view_list else R.drawable.ic_view_cards,
                    ) { actions.setLayout(if (cards) ListLayout.List else ListLayout.Cards) }
                    Action(stringResource(R.string.mark_all_read), R.drawable.ic_done_all, enabled = state.hasUnread) {
                        actions.markAllRead()
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = actions::refresh,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            val context = LocalContext.current
            val groups = remember(state.items) { state.items.groupBy { dayOf(it.publishedAt) } }
            val formatTime = remember(context) { timeFormatter(context) }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (state.loaded && state.items.isEmpty()) {
                    item {
                        Box(Modifier.fillParentMaxSize()) {
                            when {
                                source == Source.Starred -> EmptyState(stringResource(R.string.no_articles), stringResource(R.string.no_starred))
                                state.unreadOnly -> EmptyState(stringResource(R.string.all_caught_up), stringResource(R.string.all_caught_up_text))
                                else -> EmptyState(stringResource(R.string.no_articles), null)
                            }
                        }
                    }
                }
                for ((day, items) in groups) {
                    stickyHeader(key = "day-$day", contentType = "day") {
                        Text(
                            dayLabel(context, day),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    items(
                        items,
                        key = { it.id },
                        contentType = { if (it.image.isEmpty()) "${state.layout}" else "${state.layout}-image" },
                    ) { item ->
                        SwipeActions(
                            item = item,
                            onToggleRead = { actions.toggleRead(item) },
                            onToggleStar = { actions.toggleStar(item) },
                            modifier = Modifier.animateItem(),
                        ) {
                            val open = { actions.open(item) }
                            when (state.layout) {
                                ListLayout.List -> ArticleRow(account, item, item.id == selectedId, formatTime, open)
                                ListLayout.Cards -> ArticleCard(account, item, item.id == selectedId, formatTime, open)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Action(label: String, icon: Int, enabled: Boolean = true, highlighted: Boolean = false, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(
                painterResource(icon),
                contentDescription = label,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        }
    }
}

/** Swipe right: read/unread. Swipe left: star. The row always springs back. */
@Composable
private fun SwipeActions(
    item: EntryListItem,
    onToggleRead: () -> Unit,
    onToggleStar: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState()
    val read by rememberUpdatedState(onToggleRead)
    val star by rememberUpdatedState(onToggleStar)
    LaunchedEffect(state.currentValue) {
        when (state.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> { read(); state.reset() }
            SwipeToDismissBoxValue.EndToStart -> { star(); state.reset() }
            SwipeToDismissBoxValue.Settled -> Unit
        }
    }
    val readLabel = stringResource(if (item.read) R.string.mark_unread else R.string.mark_read)
    val starLabel = stringResource(if (item.starred) R.string.unstar else R.string.star)
    SwipeToDismissBox(
        state = state,
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(readLabel) { onToggleRead(); true },
                CustomAccessibilityAction(starLabel) { onToggleStar(); true },
            )
        },
        backgroundContent = {
            val direction = state.dismissDirection
            val (color, icon, align) = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> Triple(
                    MaterialTheme.colorScheme.primaryContainer,
                    if (item.read) R.drawable.ic_mark_unread else R.drawable.ic_mark_read,
                    Alignment.CenterStart,
                )
                SwipeToDismissBoxValue.EndToStart -> Triple(
                    MaterialTheme.colorScheme.tertiaryContainer,
                    if (item.starred) R.drawable.ic_star_border else R.drawable.ic_star,
                    Alignment.CenterEnd,
                )
                SwipeToDismissBoxValue.Settled -> Triple(Color.Transparent, null, Alignment.Center)
            }
            Box(Modifier.fillMaxSize().background(color).padding(horizontal = 24.dp), contentAlignment = align) {
                if (icon != null) Icon(painterResource(icon), contentDescription = null)
            }
        },
        content = { content() },
    )
}

@Composable
private fun MetaLine(account: Account, item: EntryListItem, formatTime: (Long) -> String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!item.read) UnreadDot()
        FeedIcon(account, item.icon, item.feedTitle, size = 16.dp)
        Text(
            item.feedTitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.weight(1f))
        if (item.starred) {
            Icon(
                painterResource(R.drawable.ic_star),
                contentDescription = stringResource(R.string.starred_short),
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(formatTime(item.publishedAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ArticleTitle(item: EntryListItem, emphasize: Boolean = false) {
    Text(
        item.title,
        style = if (emphasize) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
        fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold,
        color = if (item.read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ArticleRow(account: Account, item: EntryListItem, selected: Boolean, formatTime: (Long) -> String, onClick: () -> Unit) {
    val thumb = imageUrl(account, item.image, ImageWidth.THUMB)
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MetaLine(account, item, formatTime)
            ArticleTitle(item)
            if (item.summary.isNotBlank()) {
                Text(
                    item.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (thumb != null) {
            Spacer(Modifier.width(12.dp))
            AsyncImage(
                model = thumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(top = 22.dp).size(76.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        }
    }
}

@Composable
private fun ArticleCard(account: Account, item: EntryListItem, selected: Boolean, formatTime: (Long) -> String, onClick: () -> Unit) {
    val image = imageUrl(account, item.image, ImageWidth.CARD)
    Box(Modifier.background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 6.dp)) {
        ElevatedCard(
            onClick = onClick,
            colors = if (selected) {
                CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            } else {
                CardDefaults.elevatedCardColors()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MetaLine(account, item, formatTime)
                ArticleTitle(item, emphasize = true)
                if (item.summary.isNotBlank()) {
                    Text(
                        item.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
