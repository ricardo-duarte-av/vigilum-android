package pt.aguiarvieira.vigilum.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class ListLayout {
    List, Cards, Gallery;

    /** The name the server uses for it. */
    val apiName: String get() = name.lowercase()

    companion object {
        /** A server layout name; null for "" or unknown. */
        fun fromApi(name: String): ListLayout? = entries.firstOrNull { it.apiName == name }
    }
}

/** What is downloaded ahead of time for reading offline. */
enum class Downloads {
    /** Nothing beyond the articles' text. */
    Off,
    /** List images of unread articles. */
    Light,
    /** Also the images inside articles (from M4). */
    Full,
}

/** What a swipe on an article does. */
enum class SwipeAction { None, Read, Star }

/** Light or dark, following the system by default; Black is dark on pure black (OLED). */
enum class ThemeMode { System, Light, Dark, Black }

/** How push is chosen: Automatic prefers FCM where the build and server allow. */
enum class PushChoice { Automatic, UnifiedPush, Off }

/** Where links to other sites open when no app claims them. */
enum class LinkOpening { InApp, Browser }

data class AppSettings(
    val layout: ListLayout = ListLayout.List,
    val unreadOnly: Boolean = true,
    val downloads: Downloads = Downloads.Light,
    /** Downloads ahead of time only on unmetered networks. */
    val downloadsUnmeteredOnly: Boolean = false,
    val reader: ReaderSettings = ReaderSettings(),
    val theme: ThemeMode = ThemeMode.System,
    /** Swiping an article to the right (start to end). */
    val swipeRight: SwipeAction = SwipeAction.Read,
    /** Swiping an article to the left. */
    val swipeLeft: SwipeAction = SwipeAction.Star,
    val push: PushChoice = PushChoice.Automatic,
    val links: LinkOpening = LinkOpening.InApp,
)

/** How articles are typeset. */
data class ReaderSettings(
    /** Multiplies the body text size, [MIN_SCALE]..[MAX_SCALE]. */
    val textScale: Float = 1f,
    val serif: Boolean = false,
) {
    companion object {
        const val MIN_SCALE = 0.8f
        const val MAX_SCALE = 1.6f
    }
}

/** Device settings, shared by all accounts. */
class SettingsRepository(private val store: DataStore<Preferences>) {
    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            layout = p[LAYOUT]?.let { runCatching { ListLayout.valueOf(it) }.getOrNull() } ?: ListLayout.List,
            unreadOnly = p[UNREAD_ONLY] ?: true,
            downloads = p[DOWNLOADS]?.let { runCatching { Downloads.valueOf(it) }.getOrNull() } ?: Downloads.Light,
            downloadsUnmeteredOnly = p[UNMETERED_ONLY] ?: false,
            reader = ReaderSettings(
                textScale = (p[TEXT_SCALE] ?: 1f).coerceIn(ReaderSettings.MIN_SCALE, ReaderSettings.MAX_SCALE),
                serif = p[SERIF] ?: false,
            ),
            theme = enumOr(p[THEME], ThemeMode.System),
            swipeRight = enumOr(p[SWIPE_RIGHT], SwipeAction.Read),
            swipeLeft = enumOr(p[SWIPE_LEFT], SwipeAction.Star),
            push = enumOr(p[PUSH], PushChoice.Automatic),
            links = enumOr(p[LINKS], LinkOpening.InApp),
        )
    }.distinctUntilChanged()

    suspend fun setLayout(layout: ListLayout) = store.edit { it[LAYOUT] = layout.name }
    suspend fun setUnreadOnly(unreadOnly: Boolean) = store.edit { it[UNREAD_ONLY] = unreadOnly }

    /** True the first time only: whether to ask for the notification permission. */
    suspend fun firstNotificationAsk(): Boolean {
        var first = false
        store.edit { if (it[ASKED_NOTIFICATIONS] != true) { first = true; it[ASKED_NOTIFICATIONS] = true } }
        return first
    }
    suspend fun setDownloads(downloads: Downloads) = store.edit { it[DOWNLOADS] = downloads.name }
    suspend fun setDownloadsUnmeteredOnly(only: Boolean) = store.edit { it[UNMETERED_ONLY] = only }
    suspend fun setTheme(theme: ThemeMode) = store.edit { it[THEME] = theme.name }
    suspend fun setSwipe(right: SwipeAction, left: SwipeAction) = store.edit {
        it[SWIPE_RIGHT] = right.name
        it[SWIPE_LEFT] = left.name
    }
    suspend fun setPush(push: PushChoice) = store.edit { it[PUSH] = push.name }
    suspend fun setLinks(links: LinkOpening) = store.edit { it[LINKS] = links.name }
    suspend fun setReader(reader: ReaderSettings) = store.edit {
        it[TEXT_SCALE] = reader.textScale.coerceIn(ReaderSettings.MIN_SCALE, ReaderSettings.MAX_SCALE)
        it[SERIF] = reader.serif
    }

    private companion object {
        val LAYOUT = stringPreferencesKey("layout")
        val UNREAD_ONLY = booleanPreferencesKey("unread_only")
        val ASKED_NOTIFICATIONS = booleanPreferencesKey("asked_notifications")
        val DOWNLOADS = stringPreferencesKey("downloads")
        val TEXT_SCALE = floatPreferencesKey("reader_text_scale")
        val SERIF = booleanPreferencesKey("reader_serif")
        val UNMETERED_ONLY = booleanPreferencesKey("downloads_unmetered_only")
        val THEME = stringPreferencesKey("theme")
        val SWIPE_RIGHT = stringPreferencesKey("swipe_right")
        val SWIPE_LEFT = stringPreferencesKey("swipe_left")
        val PUSH = stringPreferencesKey("push")
        val LINKS = stringPreferencesKey("links")

        inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
            name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
    }
}
