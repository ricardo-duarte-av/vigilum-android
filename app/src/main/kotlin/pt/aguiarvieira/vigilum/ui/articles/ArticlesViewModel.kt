package pt.aguiarvieira.vigilum.ui.articles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.MarkAllUndo
import pt.aguiarvieira.vigilum.data.ReaderRepository
import pt.aguiarvieira.vigilum.data.SettingsRepository
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.db.EntryListItem
import pt.aguiarvieira.vigilum.data.sync.SyncCoordinator
import pt.aguiarvieira.vigilum.data.sync.SyncStatus

data class ArticlesUiState(
    val loaded: Boolean = false,
    val items: List<EntryListItem> = emptyList(),
    val layout: ListLayout = ListLayout.List,
    val unreadOnly: Boolean = true,
    val refreshing: Boolean = false,
) {
    val hasUnread: Boolean get() = items.any { !it.read }
}

sealed interface ArticlesEvent {
    data class MarkedAllRead(val undo: MarkAllUndo) : ArticlesEvent
}

@HiltViewModel(assistedFactory = ArticlesViewModel.Factory::class)
class ArticlesViewModel @AssistedInject constructor(
    @Assisted val source: Source,
    private val repository: ReaderRepository,
    private val settings: SettingsRepository,
    private val coordinator: SyncCoordinator,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(source: Source): ArticlesViewModel
    }

    /**
     * Articles read while this list is open stay listed until the next
     * refresh, so the list does not jump under the user's finger.
     */
    private val kept = MutableStateFlow<Set<Long>>(emptySet())

    private val entries: Flow<List<EntryListItem>> = repository.entries(source, unreadOnly = false)

    val state: StateFlow<ArticlesUiState> =
        combine(entries, settings.settings, kept, coordinator.status) { all, s, kept, status ->
            val unreadOnly = s.unreadOnly && source != Source.Starred
            ArticlesUiState(
                loaded = true,
                items = if (unreadOnly) all.filter { !it.read || it.id in kept } else all,
                layout = s.layout,
                unreadOnly = unreadOnly,
                refreshing = status is SyncStatus.Running,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ArticlesUiState())

    private val _events = Channel<ArticlesEvent>(Channel.BUFFERED)
    val events: Flow<ArticlesEvent> = _events.receiveAsFlow()

    /** Opening an article marks it read. */
    fun opened(item: EntryListItem) {
        if (item.read) return
        kept.update { it + item.id }
        viewModelScope.launch { repository.setRead(listOf(item.id), true) }
    }

    fun toggleRead(item: EntryListItem) {
        kept.update { it + item.id }
        viewModelScope.launch { repository.setRead(listOf(item.id), !item.read) }
    }

    fun toggleStar(item: EntryListItem) {
        viewModelScope.launch { repository.setStarred(item.id, !item.starred) }
    }

    fun markAllRead() {
        viewModelScope.launch {
            kept.value = emptySet()
            repository.markAllRead(source)?.let { _events.send(ArticlesEvent.MarkedAllRead(it)) }
        }
    }

    fun undoMarkAll(undo: MarkAllUndo) {
        viewModelScope.launch { repository.undoMarkAll(undo) }
    }

    fun refresh() {
        kept.value = emptySet()
        coordinator.syncNow()
    }

    fun setUnreadOnly(unreadOnly: Boolean) {
        kept.value = emptySet()
        viewModelScope.launch { settings.setUnreadOnly(unreadOnly) }
    }

    fun setLayout(layout: ListLayout) {
        viewModelScope.launch { settings.setLayout(layout) }
    }
}
