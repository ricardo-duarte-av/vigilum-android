package pt.aguiarvieira.vigilum.ui.settings

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.data.AppSettings
import pt.aguiarvieira.vigilum.data.Downloads
import pt.aguiarvieira.vigilum.data.LinkOpening
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.PushChoice
import pt.aguiarvieira.vigilum.data.ReaderSettings
import pt.aguiarvieira.vigilum.data.SettingsRepository
import pt.aguiarvieira.vigilum.data.SwipeAction
import pt.aguiarvieira.vigilum.data.ThemeMode
import pt.aguiarvieira.vigilum.net.ApiException
import pt.aguiarvieira.vigilum.push.PushManager
import pt.aguiarvieira.vigilum.push.PushMode
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val pushMode: PushMode = PushMode.None,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val push: PushManager,
    private val session: Session,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val state: StateFlow<SettingsUiState> = combine(repository.settings, push.mode, ::SettingsUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    val fcmAvailable: Boolean get() = push.fcmAvailable
    fun unifiedPushAvailable(): Boolean = push.unifiedPushAvailable()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private fun edit(block: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { repository.block() }
    }

    fun setTheme(theme: ThemeMode) = edit { setTheme(theme) }
    fun setLayout(layout: ListLayout) = edit { setLayout(layout) }
    fun setReader(reader: ReaderSettings) = edit { setReader(reader) }
    fun setSwipeRight(action: SwipeAction) = edit { setSwipe(action, state.value.settings.swipeLeft) }
    fun setSwipeLeft(action: SwipeAction) = edit { setSwipe(state.value.settings.swipeRight, action) }
    fun setDownloads(downloads: Downloads) = edit { setDownloads(downloads) }
    fun setUnmeteredOnly(only: Boolean) = edit { setDownloadsUnmeteredOnly(only) }
    fun setPush(choice: PushChoice) = edit { setPush(choice) }
    fun setLinks(links: LinkOpening) = edit { setLinks(links) }

    fun signOut() {
        viewModelScope.launch { session.signOut() }
    }

    /** Asks the server for a test notification, and says how it went. */
    fun testPush() {
        viewModelScope.launch {
            val text = if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                context.getString(R.string.push_not_allowed)
            } else {
                push.test().fold(
                    onSuccess = { mode ->
                        when (mode) {
                            PushMode.Fcm -> context.getString(R.string.push_test_sent, context.getString(R.string.push_mode_fcm))
                            PushMode.UnifiedPush -> context.getString(R.string.push_test_sent, context.getString(R.string.push_mode_unifiedpush))
                            PushMode.None -> context.getString(R.string.push_polling)
                        }
                    },
                    onFailure = { e ->
                        context.getString(R.string.push_test_failed, (e as? ApiException)?.serverMessage?.ifBlank { null } ?: e.message ?: e.javaClass.simpleName)
                    },
                )
            }
            _messages.send(text)
        }
    }
}
