package pt.aguiarvieira.vigilum.ui.common

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape

/** The navigation's shared transition scope; null outside it (previews, tests). */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** The animation of the navigation entry being shown; null outside navigation. */
val LocalEntryAnimationScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * The article opened from a gallery tile, whose reader is a container
 * transform of the tile: the navigation then leaves the screens still and
 * only the container moves. Cleared once the reader is closed.
 */
object Expanding {
    var entryId by mutableStateOf<Long?>(null)
}

/** Keys of elements that move between screens. */
object SharedKeys {
    fun feedIcon(feedId: Long) = "feed-icon-$feedId"
    fun entryImage(entryId: Long) = "entry-image-$entryId"
    fun entryContainer(entryId: Long) = "entry-container-$entryId"
}

/** Moves along the expressive motion scheme's spatial spring. */
@Composable
private fun expressiveBounds(): BoundsTransform {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Rect>()
    return remember(spec) { BoundsTransform { _, _ -> spec } }
}

/**
 * An element that moves to its counterpart (same [key]) on the next screen
 * when navigating, e.g. a feed's icon into the feed's header. Does nothing
 * outside the navigation or when not [enabled].
 */
@Composable
fun Modifier.sharedHero(key: String, enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val shared = LocalSharedTransitionScope.current ?: return this
    val animation = LocalEntryAnimationScope.current ?: return this
    val bounds = expressiveBounds()
    return with(shared) {
        this@sharedHero.sharedElement(rememberSharedContentState(key), animation, boundsTransform = bounds)
    }
}

/**
 * A container that expands into its counterpart on the next screen (Material's
 * container transform): a gallery tile into the article.
 */
@Composable
fun Modifier.sharedContainer(key: String, shape: Shape, enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val shared = LocalSharedTransitionScope.current ?: return this
    val animation = LocalEntryAnimationScope.current ?: return this
    val bounds = expressiveBounds()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    return with(shared) {
        this@sharedContainer.sharedBounds(
            rememberSharedContentState(key),
            animation,
            enter = fadeIn(effects),
            exit = fadeOut(effects),
            boundsTransform = bounds,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}
