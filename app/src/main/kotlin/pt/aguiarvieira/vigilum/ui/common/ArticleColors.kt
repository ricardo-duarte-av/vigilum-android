package pt.aguiarvieira.vigilum.ui.common

import android.content.Context
import android.util.LruCache
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.themeColorOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.ui.images.ImageWidth
import pt.aguiarvieira.vigilum.ui.images.imageUrl

/**
 * The main color of images (article images, site icons), worked out once
 * per image from a small copy and kept for the app's lifetime.
 */
object SeedColors {
    private const val NONE = 0 // an image with no usable color
    private val cache = LruCache<String, Int>(4000)
    private val schemes = LruCache<Long, ColorScheme>(256)

    /** Known seed of the first of [urls] that has one: null if not worked out yet, [Color.Unspecified] if none has one. */
    fun peek(urls: List<String>): Color? {
        for (u in urls) {
            val c = cache.get(u) ?: return null
            if (c != NONE) return Color(c)
        }
        return Color.Unspecified
    }

    /** The seed of the first of [urls] that has one, loading them as needed. */
    suspend fun seed(context: Context, urls: List<String>): Color {
        for (u in urls) {
            val c = cache.get(u) ?: load(context, u) ?: continue
            if (c != NONE) return Color(c)
        }
        return Color.Unspecified
    }

    /** null when the image could not be loaded (tried again later). */
    private suspend fun load(context: Context, url: String): Int? {
        val request = ImageRequest.Builder(context).data(url).size(64).allowHardware(false).build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
        val color = withContext(Dispatchers.Default) {
            runCatching { result.image.toBitmap().asImageBitmap().themeColorOrNull() }.getOrNull()
        }
        val argb = color?.toArgb() ?: NONE
        cache.put(url, argb)
        return argb
    }

    fun scheme(seed: Color, dark: Boolean): ColorScheme {
        val key = (seed.toArgb().toLong() shl 1) or (if (dark) 1L else 0L)
        return schemes.get(key) ?: dynamicColorScheme(seedColor = seed, isDark = dark).also { schemes.put(key, it) }
    }
}

/**
 * The color scheme for an article's card: from its image, else its site
 * icon, else the app's own.
 */
@Composable
fun rememberArticleScheme(account: Account, image: String, icon: String): ColorScheme {
    val base = MaterialTheme.colorScheme
    val dark = base.surface.luminance() < 0.5f
    val urls = remember(account, image, icon) {
        listOfNotNull(imageUrl(account, image, ImageWidth.THUMB), imageUrl(account, icon, ImageWidth.ICON))
    }
    if (urls.isEmpty()) return base
    val context = LocalContext.current
    var seed by remember(urls) { mutableStateOf(SeedColors.peek(urls)) }
    LaunchedEffect(urls) {
        if (seed == null) seed = SeedColors.seed(context, urls)
    }
    val s = seed
    return remember(s, dark, base) {
        if (s == null || s == Color.Unspecified) base else SeedColors.scheme(s, dark)
    }
}
