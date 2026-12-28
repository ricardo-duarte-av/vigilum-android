package pt.aguiarvieira.vigilum.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jsoup.Jsoup
import pt.aguiarvieira.vigilum.data.ReaderRepository
import pt.aguiarvieira.vigilum.data.db.EntryEntity

sealed interface ReaderUiState {
    data object Loading : ReaderUiState
    data object Missing : ReaderUiState
    data class Ready(val entry: EntryEntity, val paragraphs: List<String>) : ReaderUiState
}

@HiltViewModel(assistedFactory = ReaderViewModel.Factory::class)
class ReaderViewModel @AssistedInject constructor(
    @Assisted private val entryId: Long,
    private val repository: ReaderRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(entryId: Long): ReaderViewModel
    }

    val state: StateFlow<ReaderUiState> = repository.entry(entryId)
        .map { e -> if (e == null) ReaderUiState.Missing else ReaderUiState.Ready(e, paragraphs(e)) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReaderUiState.Loading)

    fun toggleStar() {
        val e = (state.value as? ReaderUiState.Ready)?.entry ?: return
        viewModelScope.launch { repository.setStarred(e.id, !e.starred) }
    }

    fun toggleRead() {
        val e = (state.value as? ReaderUiState.Ready)?.entry ?: return
        viewModelScope.launch { repository.setRead(listOf(e.id), !e.read) }
    }

    private companion object {
        /** Plain text blocks of the article; the native reader (M4) replaces this. */
        fun paragraphs(e: EntryEntity): List<String> {
            val html = e.content ?: return listOfNotNull(e.summary.takeIf { it.isNotBlank() })
            val body = Jsoup.parse(html).body()
            val blocks = body.select("p, h1, h2, h3, h4, h5, h6, li, blockquote, pre, figcaption")
                .filter { el -> el.parents().none { it.tagName() in setOf("li", "blockquote") && it != body } }
                .map { it.text().trim() }
                .filter { it.isNotEmpty() }
            return blocks.ifEmpty { listOfNotNull(body.text().trim().takeIf { it.isNotEmpty() }) }
        }
    }
}
