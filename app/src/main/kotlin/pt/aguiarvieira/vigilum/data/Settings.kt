package pt.aguiarvieira.vigilum.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class ListLayout { List, Cards }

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
)

/** Device settings, shared by all accounts. */
class SettingsRepository(private val store: DataStore<Preferences>) {
    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            layout = p[LAYOUT]?.let { runCatching { ListLayout.valueOf(it) }.getOrNull() } ?: ListLayout.List,
            unreadOnly = p[UNREAD_ONLY] ?: true,
            downloads = p[DOWNLOADS]?.let { runCatching { Downloads.valueOf(it) }.getOrNull() } ?: Downloads.Light,
        )
    }.distinctUntilChanged()

    suspend fun setLayout(layout: ListLayout) = store.edit { it[LAYOUT] = layout.name }
    suspend fun setUnreadOnly(unreadOnly: Boolean) = store.edit { it[UNREAD_ONLY] = unreadOnly }
    suspend fun setDownloads(downloads: Downloads) = store.edit { it[DOWNLOADS] = downloads.name }

    private companion object {
        val LAYOUT = stringPreferencesKey("layout")
        val UNREAD_ONLY = booleanPreferencesKey("unread_only")
        val DOWNLOADS = stringPreferencesKey("downloads")
    }
}
