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

data class AppSettings(
    val layout: ListLayout = ListLayout.List,
    val unreadOnly: Boolean = true,
    val downloads: Downloads = Downloads.Light,
    val reader: ReaderSettings = ReaderSettings(),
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
            reader = ReaderSettings(
                textScale = (p[TEXT_SCALE] ?: 1f).coerceIn(ReaderSettings.MIN_SCALE, ReaderSettings.MAX_SCALE),
                serif = p[SERIF] ?: false,
            ),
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
    }
}
