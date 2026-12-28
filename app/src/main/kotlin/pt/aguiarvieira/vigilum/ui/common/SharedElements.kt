package pt.aguiarvieira.vigilum.ui.common

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** The navigation's shared transition scope; null outside it (previews, tests). */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** The animation of the navigation entry being shown; null outside navigation. */
val LocalEntryAnimationScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Keys of elements that move between screens. */
object SharedKeys {
    fun feedIcon(feedId: Long) = "feed-icon-$feedId"
    fun entryImage(entryId: Long) = "entry-image-$entryId"
}

/**
 * An element that moves to its counterpart (same [key]) on the next screen
 * when navigating, e.g. a feed's icon into the feed's header. Does nothing
 * outside the navigation.
 */
@Composable
fun Modifier.sharedHero(key: String): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val animation = LocalEntryAnimationScope.current ?: return this
    return with(shared) { this@sharedHero.sharedElement(rememberSharedContentState(key), animation) }
}
