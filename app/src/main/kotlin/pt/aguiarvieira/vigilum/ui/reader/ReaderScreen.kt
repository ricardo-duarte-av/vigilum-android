package pt.aguiarvieira.vigilum.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.reader.Block
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.LinkOpening
import pt.aguiarvieira.vigilum.data.ReaderSettings
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.db.EntryEntity
import pt.aguiarvieira.vigilum.media.AudioPlayer
import pt.aguiarvieira.vigilum.ui.common.EmptyState
import pt.aguiarvieira.vigilum.ui.common.FeedIcon
import pt.aguiarvieira.vigilum.ui.common.dayLabel
import pt.aguiarvieira.vigilum.ui.common.dayOf
import pt.aguiarvieira.vigilum.ui.common.openExternal
import pt.aguiarvieira.vigilum.ui.common.openInOtherApp
import pt.aguiarvieira.vigilum.ui.common.shareLink
import pt.aguiarvieira.vigilum.ui.common.timeLabel
import pt.aguiarvieira.vigilum.ui.common.Expanding
import pt.aguiarvieira.vigilum.ui.common.SharedKeys
import pt.aguiarvieira.vigilum.ui.common.sharedContainer
import pt.aguiarvieira.vigilum.ui.common.sharedHero
import pt.aguiarvieira.vigilum.ui.images.ImageWidth
import pt.aguiarvieira.vigilum.ui.images.imageUrl

@Composable
fun ReaderScreen(
    account: Account,
    entryId: Long,
    source: Source?,
    showBack: Boolean,
    onBack: () -> Unit,
    onShown: (Long) -> Unit,
    viewModel: ReaderViewModel = hiltViewModel<ReaderViewModel, ReaderViewModel.Factory>(
        creationCallback = { it.create(entryId, source) },
    ),
) {
    val ids by viewModel.ids.collectAsStateWithLifecycle()
    val entry by viewModel.entry.collectAsStateWithLifecycle()
    val readerSettings by viewModel.readerSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val open: (String) -> Unit = { openExternal(context, it, inApp = viewModel.links.value == LinkOpening.InApp) }
    // A link to an image file: an app registered for it first, as Android
    // would; else the image in Vigilum's own viewer.
    var viewing by rememberSaveable { mutableStateOf<String?>(null) }
    val openImage: (String, String) -> Unit = { url, image -> if (!openInOtherApp(context, url)) viewing = image }

    // Opened from a gallery tile: the whole screen grows out of the tile and
    // shrinks back into the one of the article shown when closing.
    val expanding = Expanding.entryId != null
    Scaffold(
        modifier = Modifier.sharedContainer(
            SharedKeys.entryContainer(entry?.id ?: entryId),
            MaterialTheme.shapes.large,
            enabled = expanding,
        ),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    if (showBack) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(painterResource(R.drawable.ic_text_size), contentDescription = stringResource(R.string.text_settings))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            val list = ids
            if (list == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            } else {
                val pager = rememberPagerState(initialPage = list.indexOf(viewModel.initialId).coerceAtLeast(0)) { list.size }
                val shown by rememberUpdatedState(onShown)
                LaunchedEffect(pager, list) {
                    snapshotFlow { pager.settledPage }.collect { page ->
                        list.getOrNull(page)?.let {
                            viewModel.shown(it)
                            shown(it)
                        }
                    }
                }
                HorizontalPager(
                    state = pager,
                    key = { list[it] },
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                ) { index ->
                    val state by viewModel.page(list[index]).collectAsStateWithLifecycle()
                    // Only the page shown moves to and from the list; its neighbours, composed
                    // ahead for paging, stay put.
                    val shared = index == pager.currentPage
                    ArticlePage(account, state, readerSettings, viewModel.audio, open, openImage, shared)
                }
            }
            entry?.let { e ->
                ReaderToolbar(
                    entry = e,
                    onStar = viewModel::toggleStar,
                    onRead = viewModel::toggleRead,
                    onShare = { shareLink(context, e.title, e.url) },
                    onOpen = { open(e.url) },
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                )
            }
        }
    }

    if (settingsOpen) {
        ReaderSettingsSheet(readerSettings, viewModel::setReaderSettings, onDismiss = { settingsOpen = false })
    }
    viewing?.let { ImageViewer(account, it, onDismiss = { viewing = null }) }
}

@Composable
internal fun ReaderToolbar(
    entry: EntryEntity,
    onStar: () -> Unit,
    onRead: () -> Unit,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HorizontalFloatingToolbar(expanded = true, modifier = modifier) {
        IconButton(onClick = onStar) {
            Icon(
                painterResource(if (entry.starred) R.drawable.ic_star else R.drawable.ic_star_border),
                contentDescription = stringResource(if (entry.starred) R.string.unstar else R.string.star),
                tint = if (entry.starred) MaterialTheme.colorScheme.tertiary else LocalContentColor.current,
            )
        }
        IconButton(onClick = onRead) {
            Icon(
                painterResource(if (entry.read) R.drawable.ic_mark_unread else R.drawable.ic_mark_read),
                contentDescription = stringResource(if (entry.read) R.string.keep_unread else R.string.mark_read),
            )
        }
        if (entry.url.isNotBlank()) {
            IconButton(onClick = onShare) {
                Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share))
            }
            IconButton(onClick = onOpen) {
                Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = stringResource(R.string.open_in_browser))
            }
        }
    }
}

@Composable
internal fun ArticlePage(
    account: Account,
    state: PageState,
    settings: ReaderSettings,
    player: AudioPlayer,
    onPageLink: (String) -> Unit,
    onImageLink: (String, String) -> Unit,
    shared: Boolean,
) {
    when (state) {
        PageState.Loading -> Box(Modifier.fillMaxSize())
        PageState.Missing -> EmptyState(stringResource(R.string.article_not_found), null)
        is PageState.Ready -> {
            val e = state.entry
            val context = LocalContext.current
            val onLink: (String) -> Unit = { url ->
                val image = state.imageLinks[url]
                if (image != null) onImageLink(url, image) else onPageLink(url)
            }
            val typo = rememberArticleTypography(settings)
            val audio = remember(e.id, e.title, e.feedTitle, e.image, e.icon) {
                ArticleAudio(
                    player, e.title, e.feedTitle,
                    imageUrl(account, e.image, ImageWidth.CARD) ?: imageUrl(account, e.icon, ImageWidth.CARD),
                )
            }
            CompositionLocalProvider(LocalArticleAudio provides audio) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                        // Room at the bottom for the floating toolbar.
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item(key = "feed") {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FeedIcon(account, e.icon, e.feedTitle, size = 20.dp)
                                Text(e.feedTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        item(key = "title") { Text(e.title, style = MaterialTheme.typography.headlineMediumEmphasized) }
                        item(key = "meta") {
                            val date = dayLabel(context, dayOf(e.publishedAt)) + " · " + timeLabel(context, e.publishedAt)
                            val by = e.author.takeIf { it.isNotBlank() }?.let { stringResource(R.string.by_author, it) + " · " }.orEmpty()
                            Text(by + date, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (state.showHero) {
                            imageUrl(account, e.image, ImageWidth.CARD)?.let { hero ->
                                item(key = "hero") {
                                    AsyncImage(
                                        model = hero,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.sharedHero(SharedKeys.entryImage(e.id), enabled = shared).fillMaxWidth().aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    )
                                }
                            }
                        }
                        if (state.showSummary) {
                            item(key = "summary") { Text(e.summary, style = typo.body) }
                        }
                        itemsIndexed(state.blocks, contentType = { _, it -> it::class }) { index, block ->
                            // An article that starts with its image: that one moves to and from the list.
                            val hero = index == 0 && !state.showHero && block is Block.Image
                            ArticleBlock(
                                block, account, typo, onLink,
                                if (hero) Modifier.sharedHero(SharedKeys.entryImage(e.id), enabled = shared) else Modifier,
                            )
                        }
                        if (e.url.isNotBlank()) {
                            item(key = "original") {
                                FilledTonalButton(onClick = { onLink(e.url) }, shapes = ButtonDefaults.shapes()) {
                                    Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                                    Text(stringResource(R.string.open_in_browser))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderSettingsSheet(settings: ReaderSettings, onChange: (ReaderSettings) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.text_settings), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.text_size), style = MaterialTheme.typography.labelLarge)
            var scale by remember(settings.textScale) { mutableFloatStateOf(settings.textScale) }
            Slider(
                value = scale,
                onValueChange = { scale = it },
                onValueChangeFinished = { onChange(settings.copy(textScale = scale)) },
                valueRange = ReaderSettings.MIN_SCALE..ReaderSettings.MAX_SCALE,
                steps = 7,
            )
            Text(
                stringResource(R.string.text_sample),
                style = rememberArticleTypography(settings.copy(textScale = scale)).body,
            )
            Text(stringResource(R.string.font), style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to R.string.font_sans, true to R.string.font_serif).forEachIndexed { i, (serif, label) ->
                    SegmentedButton(
                        selected = settings.serif == serif,
                        onClick = { onChange(settings.copy(serif = serif)) },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text(stringResource(label)) }
                }
            }
        }
    }
}
