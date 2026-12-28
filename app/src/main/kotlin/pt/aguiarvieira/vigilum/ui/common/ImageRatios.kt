package pt.aguiarvieira.vigilum.ui.common

import android.util.LruCache
import androidx.compose.ui.geometry.Size

/**
 * Width/height of images seen, so a gallery keeps tiles at their size
 * when they scroll back into view instead of jumping.
 */
object ImageRatios {
    private val cache = LruCache<String, Float>(4000)

    fun get(url: String): Float? = cache.get(url)

    fun put(url: String, size: Size) {
        if (size.isUnspecified() || size.width <= 0f || size.height <= 0f) return
        cache.put(url, (size.width / size.height).coerceIn(0.4f, 2.5f))
    }

    private fun Size.isUnspecified() = this == Size.Unspecified
}
