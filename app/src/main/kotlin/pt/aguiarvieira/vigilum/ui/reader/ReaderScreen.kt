package pt.aguiarvieira.vigilum.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.ui.common.EmptyState
import pt.aguiarvieira.vigilum.ui.common.FeedIcon
import pt.aguiarvieira.vigilum.ui.common.dayLabel
import pt.aguiarvieira.vigilum.ui.common.dayOf
import pt.aguiarvieira.vigilum.ui.common.timeLabel
import pt.aguiarvieira.vigilum.ui.images.ImageWidth
import pt.aguiarvieira.vigilum.ui.images.imageUrl

@Composable
fun ReaderScreen(
    account: Account,
    entryId: Long,
    showBack: Boolean,
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel<ReaderViewModel, ReaderViewModel.Factory>(
        creationCallback = { it.create(entryId) },
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    Scaffold(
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
                    val e = (state as? ReaderUiState.Ready)?.entry ?: return@TopAppBar
                    IconButton(onClick = viewModel::toggleRead) {
                        Icon(
                            painterResource(if (e.read) R.drawable.ic_mark_unread else R.drawable.ic_mark_read),
                            contentDescription = stringResource(if (e.read) R.string.mark_unread else R.string.mark_read),
                        )
                    }
                    IconButton(onClick = viewModel::toggleStar) {
                        Icon(
                            painterResource(if (e.starred) R.drawable.ic_star else R.drawable.ic_star_border),
                            contentDescription = stringResource(if (e.starred) R.string.unstar else R.string.star),
                            tint = if (e.starred) MaterialTheme.colorScheme.tertiary else LocalContentColor.current,
                        )
                    }
                },
            )
        },
    ) { padding ->
        when (val s = state) {
            ReaderUiState.Loading -> Box(Modifier.padding(padding))
            ReaderUiState.Missing -> EmptyState(stringResource(R.string.article_not_found), null, Modifier.padding(padding))
            is ReaderUiState.Ready -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val e = s.entry
                val context = LocalContext.current
                val hero = imageUrl(account, e.image, ImageWidth.CARD)
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FeedIcon(account, e.icon, e.feedTitle, size = 20.dp)
                            Text(e.feedTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    item { Text(e.title, style = MaterialTheme.typography.headlineMediumEmphasized) }
                    item {
                        val date = dayLabel(context, dayOf(e.publishedAt)) + " · " + timeLabel(context, e.publishedAt)
                        val by = e.author.takeIf { it.isNotBlank() }?.let { stringResource(R.string.by_author, it) + " · " }.orEmpty()
                        Text(by + date, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (hero != null) {
                        item {
                            AsyncImage(
                                model = hero,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            )
                        }
                    }
                    items(s.paragraphs) { p ->
                        Text(p, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.15f))
                    }
                    if (e.url.isNotBlank()) {
                        item {
                            FilledTonalButton(
                                onClick = { runCatching { uri.openUri(e.url) } },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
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
