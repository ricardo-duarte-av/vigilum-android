package pt.aguiarvieira.vigilum.ui.articles

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.CardColors
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pt.aguiarvieira.vigilum.R
import java.time.LocalDate
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.SwipeAction
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.db.EntryListItem
import pt.aguiarvieira.vigilum.ui.common.EmptyState
import pt.aguiarvieira.vigilum.ui.common.FeedIcon
import pt.aguiarvieira.vigilum.ui.common.Expanding
import pt.aguiarvieira.vigilum.ui.common.SharedKeys
import pt.aguiarvieira.vigilum.ui.common.sharedContainer
import pt.aguiarvieira.vigilum.ui.common.sharedHero
import pt.aguiarvieira.vigilum.ui.common.ImageRatios
import pt.aguiarvieira.vigilum.ui.common.UnreadDot
import pt.aguiarvieira.vigilum.ui.common.rememberArticleScheme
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
            override fun setLayout(layout: ListLayout?) = viewModel.setLayout(layout)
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
    /** null: a feed goes back to the app's layout. */
    fun setLayout(layout: ListLayout?)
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
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (source is Source.Feed) {
                            FeedIcon(
                                account, state.feedIcon, source.name, size = 32.dp,
                                modifier = Modifier.sharedHero(SharedKeys.feedIcon(source.feedId)),
                            )
                        }
                        Text(sourceTitle(source), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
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
                    LayoutMenu(state.layout, state.feedLayout, isFeed = source is Source.Feed, onPick = actions::setLayout)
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
            val empty: @Composable () -> Unit = {
                when {
                    source == Source.Starred -> EmptyState(stringResource(R.string.no_articles), stringResource(R.string.no_starred))
                    state.unreadOnly -> EmptyState(stringResource(R.string.all_caught_up), stringResource(R.string.all_caught_up_text))
                    else -> EmptyState(stringResource(R.string.no_articles), null)
                }
            }
            if (state.layout == ListLayout.Gallery) {
                Gallery(account, state, groups, selectedId, actions, empty)
                return@PullToRefreshBox
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (state.loaded && state.items.isEmpty()) {
                    item { Box(Modifier.fillParentMaxSize()) { empty() } }
                }
                for ((day, items) in groups) {
                    stickyHeader(key = "day-$day", contentType = "day") { DayHeader(day) }
                    items(
                        items,
                        key = { it.id },
                        contentType = { if (it.image.isEmpty()) "${state.layout}" else "${state.layout}-image" },
                    ) { item ->
                        SwipeActions(
                            item = item,
                            right = state.swipeRight,
                            left = state.swipeLeft,
                            unreadOnly = state.unreadOnly,
                            onToggleRead = { actions.toggleRead(item) },
                            onToggleStar = { actions.toggleStar(item) },
                            modifier = Modifier.animateItem().padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            val open = { actions.open(item) }
                            when (state.layout) {
                                ListLayout.Cards -> ArticleCard(account, item, item.id == selectedId, formatTime, open)
                                else -> ArticleRow(account, item, item.id == selectedId, formatTime, open)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(day: LocalDate) {
    Text(
        dayLabel(LocalContext.current, day),
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Picks the layout; in a feed, for that feed (or back to the app's). */
@Composable
private fun LayoutMenu(layout: ListLayout, feedLayout: ListLayout?, isFeed: Boolean, onPick: (ListLayout?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Action(stringResource(R.string.layout), layoutIcon(layout)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (isFeed) {
                Text(
                    stringResource(R.string.layout_for_feed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            for (l in ListLayout.entries) {
                val checked = if (isFeed) feedLayout == l else layout == l
                DropdownMenuItem(
                    text = { Text(stringResource(layoutLabel(l))) },
                    leadingIcon = { Icon(painterResource(layoutIcon(l)), contentDescription = null) },
                    trailingIcon = { if (checked) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                    onClick = { open = false; onPick(l) },
                )
            }
            if (isFeed) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.layout_default)) },
                    trailingIcon = { if (feedLayout == null) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                    onClick = { open = false; onPick(null) },
                )
            }
        }
    }
}

private fun layoutIcon(l: ListLayout) = when (l) {
    ListLayout.List -> R.drawable.ic_view_list
    ListLayout.Cards -> R.drawable.ic_view_cards
    ListLayout.Gallery -> R.drawable.ic_view_gallery
}

private fun layoutLabel(l: ListLayout) = when (l) {
    ListLayout.List -> R.string.layout_list
    ListLayout.Cards -> R.string.layout_cards
    ListLayout.Gallery -> R.string.layout_gallery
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

/** Swipes do what the settings say (by default right: read/unread, left: star). The row always springs back. */
@Composable
private fun SwipeActions(
    item: EntryListItem,
    right: SwipeAction,
    left: SwipeAction,
    unreadOnly: Boolean,
    onToggleRead: () -> Unit,
    onToggleStar: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState()
    val read by rememberUpdatedState(onToggleRead)
    val star by rememberUpdatedState(onToggleStar)
    fun perform(action: SwipeAction) = when (action) {
        SwipeAction.Read -> read()
        SwipeAction.Star -> star()
        SwipeAction.None -> Unit
    }
    // Act once the row has settled swiped away (currentValue already
    // changes halfway through the drag, while the finger is down). In an
    // unread-only list a row marked read then leaves the list (it springs
    // back only if it is still there a moment later); otherwise the row
    // springs back first and then changes, so its colors fade to the new state.
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val rightNow by rememberUpdatedState(right)
    val leftNow by rememberUpdatedState(left)
    val leaves by rememberUpdatedState(unreadOnly && !item.read)
    // Past this distance, letting go does the action (the box's own threshold).
    val threshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
    val feel = remember(state) { SwipeFeel() }
    LaunchedEffect(state) {
        // A tick when the action arms, another when dragged back and it disarms.
        snapshotFlow { abs(state.offsetOrZero()) >= threshold }.distinctUntilChanged().collect { past ->
            if (feel.settling || past == feel.armed) return@collect
            feel.armed = past
            haptics.performHapticFeedback(if (past) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick)
        }
    }
    // Stable, so the box's effect does not call it again on recomposition.
    val onDismiss = remember(state) {
        { direction: SwipeToDismissBoxValue ->
            val action = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> rightNow
                SwipeToDismissBoxValue.EndToStart -> leftNow
                SwipeToDismissBoxValue.Settled -> SwipeAction.None
            }
            // A fling that never crossed the threshold still gets its confirmation.
            if (!feel.armed) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            feel.settling = true
            val goes = action == SwipeAction.Read && leaves
            scope.launch {
                try {
                    if (goes) {
                        perform(action)
                        delay(LEAVE_GRACE_MS)
                        state.reset()
                    } else {
                        state.reset()
                        perform(action)
                    }
                } finally {
                    feel.settling = false
                    feel.armed = false
                }
            }
            Unit
        }
    }
    @Composable
    fun look(action: SwipeAction): Pair<Color, Int?> = when (action) {
        SwipeAction.Read -> MaterialTheme.colorScheme.primaryContainer to
            if (item.read) R.drawable.ic_mark_unread else R.drawable.ic_mark_read
        SwipeAction.Star -> MaterialTheme.colorScheme.tertiaryContainer to
            if (item.starred) R.drawable.ic_star_border else R.drawable.ic_star
        SwipeAction.None -> Color.Transparent to null
    }
    val readLabel = stringResource(if (item.read) R.string.mark_unread else R.string.mark_read)
    val starLabel = stringResource(if (item.starred) R.string.unstar else R.string.star)
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = right != SwipeAction.None,
        enableDismissFromEndToStart = left != SwipeAction.None,
        onDismiss = onDismiss,
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(readLabel) { onToggleRead(); true },
                CustomAccessibilityAction(starLabel) { onToggleStar(); true },
            )
        },
        backgroundContent = {
            val direction = state.dismissDirection
            val (color, icon, align) = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> look(right).let { Triple(it.first, it.second, Alignment.CenterStart) }
                SwipeToDismissBoxValue.EndToStart -> look(left).let { Triple(it.first, it.second, Alignment.CenterEnd) }
                SwipeToDismissBoxValue.Settled -> Triple(Color.Transparent, null, Alignment.Center)
            }
            Box(
                Modifier.fillMaxSize().clip(MaterialTheme.shapes.large).background(color).padding(horizontal = 24.dp),
                contentAlignment = align,
            ) {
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

/** Card colors: the article's own scheme; read ones are quieter, the open one stands out. */
@Composable
private fun articleCardColors(item: EntryListItem, selected: Boolean): CardColors {
    val c = MaterialTheme.colorScheme
    // Fades when the article is read or unread (after a swipe, say).
    val container by animateColorAsState(
        when {
            selected -> c.primaryContainer
            item.read -> c.surfaceContainerHigh
            else -> c.secondaryContainer
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "card",
    )
    val content by animateColorAsState(
        when {
            selected -> c.onPrimaryContainer
            item.read -> c.onSurface
            else -> c.onSecondaryContainer
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "card content",
    )
    return CardDefaults.cardColors(containerColor = container, contentColor = content)
}


/** A list row: a compact card, the image on the right. */
@Composable
private fun ArticleRow(account: Account, item: EntryListItem, selected: Boolean, formatTime: (Long) -> String, onClick: () -> Unit) {
    MaterialTheme(colorScheme = rememberArticleScheme(account, item.image, item.icon)) {
        val thumb = imageUrl(account, item.image, ImageWidth.THUMB)
        Card(
            onClick = onClick,
            shape = MaterialTheme.shapes.large,
            colors = articleCardColors(item, selected),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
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
                        modifier = Modifier.sharedHero(SharedKeys.entryImage(item.id)).size(84.dp).clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    )
                }
            }
        }
    }
}

@Composable
private fun ArticleCard(account: Account, item: EntryListItem, selected: Boolean, formatTime: (Long) -> String, onClick: () -> Unit) {
    MaterialTheme(colorScheme = rememberArticleScheme(account, item.image, item.icon)) {
        val image = imageUrl(account, item.image, ImageWidth.CARD)
        Card(
            onClick = onClick,
            shape = MaterialTheme.shapes.large,
            colors = articleCardColors(item, selected),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.sharedHero(SharedKeys.entryImage(item.id)).fillMaxWidth().aspectRatio(16f / 9f)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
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

/** Images at their own proportions, in columns; articles without one show their title. */
@Composable
private fun Gallery(
    account: Account,
    state: ArticlesUiState,
    groups: Map<LocalDate, List<EntryListItem>>,
    selectedId: Long?,
    actions: ArticleActions,
    empty: @Composable () -> Unit,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(160.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
        verticalItemSpacing = 8.dp,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.loaded && state.items.isEmpty()) {
            item(span = StaggeredGridItemSpan.FullLine) { Box(Modifier.fillMaxWidth().height(480.dp)) { empty() } }
        }
        for ((day, items) in groups) {
            item(key = "day-$day", contentType = "day", span = StaggeredGridItemSpan.FullLine) {
                Box(Modifier.padding(horizontal = 4.dp)) { DayHeader(day) }
            }
            items(items, key = { it.id }, contentType = { if (it.image.isEmpty()) "text" else "image" }) { item ->
                SwipeActions(
                    item = item,
                    right = state.swipeRight,
                    left = state.swipeLeft,
                    unreadOnly = state.unreadOnly,
                    onToggleRead = { actions.toggleRead(item) },
                    onToggleStar = { actions.toggleStar(item) },
                    modifier = Modifier.animateItem(),
                ) {
                    GalleryTile(
                        account, item, item.id == selectedId,
                        onClick = {
                            Expanding.entryId = item.id
                            actions.open(item)
                        },
                        onStar = { actions.toggleStar(item) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryTile(account: Account, item: EntryListItem, selected: Boolean, onClick: () -> Unit, onStar: () -> Unit) {
    MaterialTheme(colorScheme = rememberArticleScheme(account, item.image, item.icon)) {
        val image = imageUrl(account, item.image, ImageWidth.CARD)
        val starLabel = stringResource(if (item.starred) R.string.unstar else R.string.star)
        Card(
            shape = MaterialTheme.shapes.large,
            colors = articleCardColors(item, selected),
            // The tile expands into the article.
            modifier = Modifier.sharedContainer(SharedKeys.entryContainer(item.id), MaterialTheme.shapes.large)
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onStar, onLongClickLabel = starLabel),
        ) {
            if (image == null) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.feedTitle, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ArticleTitle(item)
                }
                return@Card
            }
            Box {
                // Square until the image is in; then its own shape, remembered.
                var ratio by remember(image) { mutableStateOf(ImageRatios.get(image)) }
                AsyncImage(
                    model = image,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    onSuccess = {
                        ImageRatios.put(image, it.painter.intrinsicSize)
                        ratio = ImageRatios.get(image)
                    },
                    modifier = Modifier.sharedHero(SharedKeys.entryImage(item.id)).fillMaxWidth()
                        .aspectRatio(ratio ?: 1f)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .then(if (item.read) Modifier.alpha(0.7f) else Modifier),
                )
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                        .padding(start = 10.dp, end = 10.dp, top = 20.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!item.read) UnreadDot()
                    Text(
                        item.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.starred) {
                        Icon(painterResource(R.drawable.ic_star), contentDescription = stringResource(R.string.starred_short), tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

/** Where a swipe is in its feedback: armed past the threshold, or settling after an action. */
private class SwipeFeel {
    var armed = false
    var settling = false
}

/** SwipeToDismissBoxDefaults.positionalThreshold. */
private val SWIPE_THRESHOLD = 56.dp

private fun SwipeToDismissBoxState.offsetOrZero(): Float = runCatching { requireOffset() }.getOrDefault(0f)

/** How long a row swiped out of an unread-only list waits to leave before springing back. */
private const val LEAVE_GRACE_MS = 1_000L
