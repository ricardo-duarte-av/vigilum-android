package pt.aguiarvieira.vigilum.media

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Something to play (audio or video). [url] is a full URL on the Vigilum server. */
data class AudioItem(val url: String, val title: String, val artist: String, val artwork: String?)

/** What is playing; [url] null when nothing is loaded. */
data class PlaybackState(
    val url: String? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val durationMs: Long = 0,
    val error: Boolean = false,
)

/**
 * The app's side of [PlaybackService]: starts and controls playback. Use
 * from the main thread.
 */
class AudioPlayer(private val context: Context) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = update(player)
    }

    private fun update(p: Player) {
        _state.value = PlaybackState(
            url = p.currentMediaItem?.mediaId,
            playing = p.isPlaying,
            buffering = p.playbackState == Player.STATE_BUFFERING,
            durationMs = p.duration.takeIf { it > 0 } ?: 0,
            error = p.playerError != null,
        )
    }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let { return block(it) }
        val f = future ?: MediaController.Builder(
            context, SessionToken(context, ComponentName(context, PlaybackService::class.java)),
        ).buildAsync().also { future = it }
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: run { future = null; return@addListener }
            if (controller == null) {
                controller = c
                c.addListener(listener)
                update(c)
            }
            block(c)
        }, ContextCompat.getMainExecutor(context))
    }

    /** Connects to a playback that may already run, to show it. */
    fun connect() = withController { }

    fun play(item: AudioItem) = withController { c ->
        if (c.currentMediaItem?.mediaId == item.url) {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
            if (c.playerError != null) c.prepare()
            c.play()
            return@withController
        }
        val meta = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artist)
            .setArtworkUri(item.artwork?.toUri())
            .build()
        c.setMediaItem(MediaItem.Builder().setMediaId(item.url).setUri(item.url).setMediaMetadata(meta).build())
        c.prepare()
        c.play()
    }

    fun pause() = withController { it.pause() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun seekBack() = withController { it.seekBack() }
    fun seekForward() = withController { it.seekForward() }

    /** The connected player, for showing video; null until connected. */
    val player: Player? get() = controller

    /** The position now, for a progress bar (0 when not connected). */
    fun position(): Long = controller?.currentPosition ?: 0
}
