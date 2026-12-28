package pt.aguiarvieira.vigilum.ui.sources

import android.content.Context
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.data.ReaderRepository
import pt.aguiarvieira.vigilum.net.ApiException
import pt.aguiarvieira.vigilum.push.PushManager
import pt.aguiarvieira.vigilum.push.PushMode
import pt.aguiarvieira.vigilum.data.SourcesOverview
import pt.aguiarvieira.vigilum.data.sync.SyncCoordinator
import pt.aguiarvieira.vigilum.data.sync.SyncStatus
import javax.inject.Inject

data class SourcesUiState(
    val overview: SourcesOverview? = null,
    val status: SyncStatus = SyncStatus.Idle,
    val collapsed: Set<Long> = emptySet(),
    /** Pull to refresh is running. */
    val refreshing: Boolean = false,
)

@HiltViewModel
class SourcesViewModel @Inject constructor(
    repository: ReaderRepository,
    private val coordinator: SyncCoordinator,
    private val push: PushManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val collapsed = MutableStateFlow<Set<Long>>(emptySet())

    val state: StateFlow<SourcesUiState> =
        combine(repository.overview, coordinator.status, coordinator.refreshing, collapsed) { o, s, r, c ->
            SourcesUiState(o, s, c, refreshing = r)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SourcesUiState())

    fun refresh() {
        coordinator.refresh()
    }

    fun toggleFolder(id: Long) = collapsed.update { if (id in it) it - id else it + id }

    /** Asks the server for a test notification, and says how it went. */
    fun testPush() {
        viewModelScope.launch {
            val text = when {
                !NotificationManagerCompat.from(context).areNotificationsEnabled() -> context.getString(R.string.push_not_allowed)
                else -> push.test().fold(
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
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
}
