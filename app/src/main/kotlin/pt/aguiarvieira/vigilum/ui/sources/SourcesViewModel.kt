package pt.aguiarvieira.vigilum.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import pt.aguiarvieira.vigilum.data.ReaderRepository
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
}
