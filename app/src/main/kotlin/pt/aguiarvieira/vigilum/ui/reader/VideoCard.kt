package pt.aguiarvieira.vigilum.ui.reader

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.media.AudioItem

/**
 * A video from the article, played in the app (streamed from the Vigilum
 * server): a poster with a play button until it starts, then the player,
 * which can go full screen.
 */
@Composable
fun VideoCard(url: String, poster: String?, title: String, audio: ArticleAudio) {
    val state by audio.player.state.collectAsStateWithLifecycle()
    val current = state.url == url
    var fullScreen by rememberSaveable(url) { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.large
    // A video stops when its card leaves the screen (scrolled away, article
    // closed); going full screen keeps the card, so it plays on.
    DisposableEffect(url) {
        onDispose { if (audio.player.state.value.url == url) audio.player.pause() }
    }

    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val player = audio.player.player
            if (current && player != null && !fullScreen) {
                VideoSurface(player, onFullScreen = { fullScreen = true })
            } else if (!current || player == null) {
                if (poster != null) {
                    AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                FilledIconButton(
                    onClick = { audio.player.play(AudioItem(url, title.ifBlank { audio.title }, audio.artist, poster ?: audio.artwork)) },
                    modifier = Modifier.size(72.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_play), contentDescription = stringResource(R.string.play), modifier = Modifier.size(40.dp))
                }
            }
        }
        if (title.isNotBlank()) {
            Text(
                title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp).clickable(enabled = current) { fullScreen = true },
            )
        }
    }

    val player = audio.player.player
    if (fullScreen && current && player != null) {
        Dialog(
            onDismissRequest = { fullScreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                VideoSurface(player, fullScreen = true, onFullScreen = { fullScreen = false })
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: Player, fullScreen: Boolean = false, onFullScreen: () -> Unit) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowNextButton(false)
                setShowPreviousButton(false)
                setFullscreenButtonClickListener { onFullScreen() }
            }
        },
        update = { view ->
            view.player = player
            view.setFullscreenButtonState(fullScreen)
        },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize(),
    )
}
