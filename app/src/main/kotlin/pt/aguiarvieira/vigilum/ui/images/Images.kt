package pt.aguiarvieira.vigilum.ui.images

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.sync.ImagePrefetcher

/** Proxy widths the server serves (see vigilum-web imageproxy.Widths). */
object ImageWidth {
    const val ICON = 64
    const val THUMB = 320
    const val CARD = 960
    /** The image as the site serves it, for the full-screen viewer. */
    const val ORIGINAL = 0
}

/**
 * The absolute URL of a server image path (/img/…) at [width], or null. Only
 * paths on the account's own server are allowed: the app never loads
 * images from anywhere else.
 */
fun imageUrl(account: Account, path: String, width: Int): String? {
    if (path.isEmpty()) return null
    if (path.startsWith("data:image/")) return path
    if (!path.startsWith("/img/")) return null
    val base = account.serverUrl.trimEnd('/') + path
    if (width <= 0) return base
    val sep = if ('?' in path) '&' else '?'
    return base + sep + "w=" + width
}

/** A media path (/media/…, proxied by the server) as a full URL; null for anything else. */
fun mediaUrl(account: Account, path: String): String? =
    if (path.startsWith("/media/")) account.serverUrl.trimEnd('/') + path else null

/** Coil on the app's guarded client: requests can only reach the account's server. */
fun buildImageLoader(context: Context, client: OkHttpClient): ImageLoader = ImageLoader.Builder(context)
    .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
    .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
    .diskCache {
        DiskCache.Builder()
            .directory(context.cacheDir.resolve("images"))
            .maxSizeBytes(256L * 1024 * 1024)
            .build()
    }
    .build()

class CoilImagePrefetcher(private val context: Context, private val loader: ImageLoader) : ImagePrefetcher {
    override suspend fun prefetch(account: Account, images: List<String>, layout: ListLayout, icons: List<String>, bodyImages: List<String>) =
        withContext(Dispatchers.IO) {
            val width = if (layout == ListLayout.List) ImageWidth.THUMB else ImageWidth.CARD
            val urls = icons.mapNotNull { imageUrl(account, it, ImageWidth.ICON) } +
                images.mapNotNull { imageUrl(account, it, width) } +
                bodyImages.mapNotNull { imageUrl(account, it, ImageWidth.CARD) }
            // To the disk cache only; a few at a time.
            urls.chunked(4).forEach { batch ->
                coroutineScope {
                    batch.forEach { url ->
                        launch {
                            loader.execute(
                                ImageRequest.Builder(context).data(url).memoryCachePolicy(CachePolicy.DISABLED).build(),
                            )
                        }
                    }
                }
            }
        }
}
