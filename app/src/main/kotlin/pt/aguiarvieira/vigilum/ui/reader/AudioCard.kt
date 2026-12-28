package pt.aguiarvieira.vigilum.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.media.AudioItem
import pt.aguiarvieira.vigilum.media.AudioPlayer

/** The player, and what to call an episode of the article on screen. */
class ArticleAudio(val player: AudioPlayer, val title: String, val artist: String, val artwork: String?)

val LocalArticleAudio = staticCompositionLocalOf<ArticleAudio?> { null }

/** Plays an episode in the app (and on in the background). */
@Composable
fun AudioCard(url: String, title: String, audio: ArticleAudio) {
    val state by audio.player.state.collectAsStateWithLifecycle()
    val current = state.url == url
    val playing = current && state.playing
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(current, playing) {
        position = if (current) audio.player.position() else 0
        while (playing) {
            delay(500)
            position = audio.player.position()
        }
    }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledIconButton(
                    onClick = {
                        if (playing) audio.player.pause()
                        else audio.player.play(AudioItem(url, title.ifBlank { audio.title }, audio.artist, audio.artwork))
                    },
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title.ifBlank { stringResource(R.string.media_audio) },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                    )
                    Text(
                        when {
                            current && state.error -> stringResource(R.string.audio_error)
                            current && state.durationMs > 0 -> "${clock(position)} / ${clock(state.durationMs)}"
                            else -> stringResource(R.string.audio_plays_here)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (current && state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (current) {
                    IconButton(onClick = audio.player::seekBack) {
                        Icon(painterResource(R.drawable.ic_replay_10), contentDescription = stringResource(R.string.seek_back))
                    }
                    IconButton(onClick = audio.player::seekForward) {
                        Icon(painterResource(R.drawable.ic_forward_30), contentDescription = stringResource(R.string.seek_forward))
                    }
                }
            }
            if (current && state.buffering && state.durationMs == 0L) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            } else if (current && state.durationMs > 0) {
                Slider(
                    value = if (dragging) dragValue else (position.toFloat() / state.durationMs).coerceIn(0f, 1f),
                    onValueChange = { dragging = true; dragValue = it },
                    onValueChangeFinished = {
                        val to = (dragValue * state.durationMs).toLong()
                        audio.player.seekTo(to)
                        position = to
                        dragging = false
                    },
                )
            }
        }
    }
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
