package pt.aguiarvieira.vigilum.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.data.ReaderRepository
import pt.aguiarvieira.vigilum.data.SourcesOverview
import pt.aguiarvieira.vigilum.net.ApiException
import pt.aguiarvieira.vigilum.net.ApiMatrix
import pt.aguiarvieira.vigilum.net.ApiMatrixRoom
import pt.aguiarvieira.vigilum.net.ApiMatrixStatus
import pt.aguiarvieira.vigilum.net.VigilumApi
import java.io.IOException
import javax.inject.Inject

data class MatrixUiState(
    val loading: Boolean = true,
    /** Why it couldn't load (null: loaded or loading). */
    val error: String? = null,
    val matrix: ApiMatrix? = null,
    /** The bot's state; null for people who aren't admins. */
    val status: ApiMatrixStatus? = null,
    /** The user's feeds and folders, to name a room's choices. */
    val sources: SourcesOverview? = null,
)

/** The Matrix bot: the user's linked accounts and rooms, and for admins the bot's state. */
@HiltViewModel
class MatrixViewModel @Inject constructor(
    private val session: Session,
    private val api: VigilumApi,
    reader: ReaderRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val local = MutableStateFlow(MatrixUiState())

    val state: StateFlow<MatrixUiState> = combine(local, reader.overview) { l, o -> l.copy(sources = o) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MatrixUiState())

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private fun apiBase(): String = session.currentAccount?.apiBase ?: throw IOException("signed out")

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            local.update { it.copy(loading = true, error = null) }
            val matrix = runCatching { api.matrix(apiBase()) }
            // 403: not an admin; 404: no bot. Either way, no status.
            val status = if (matrix.getOrNull()?.enabled == true) runCatching { api.matrixStatus(apiBase()) }.getOrNull() else null
            local.update {
                it.copy(loading = false, matrix = matrix.getOrNull() ?: it.matrix, status = status,
                    error = matrix.exceptionOrNull()?.let(::describe))
            }
        }
    }

    /** Saves a room's settings; shown at once, put back if the server refuses. */
    fun updateRoom(room: ApiMatrixRoom) {
        val before = local.value.matrix
        local.update { s -> s.copy(matrix = s.matrix?.let { m -> m.copy(rooms = m.rooms.map { if (it.roomId == room.roomId) room else it }) }) }
        viewModelScope.launch {
            runCatching { api.updateMatrixRoom(apiBase(), room) }.onFailure { e ->
                local.update { it.copy(matrix = before) }
                _messages.send(describe(e))
            }
        }
    }

    fun removeRoom(roomId: String) = change(R.string.matrix_room_removed) { api.removeMatrixRoom(apiBase(), roomId) }

    fun unlink(matrixUser: String) = change(R.string.matrix_unlinked) { api.unlinkMatrix(apiBase(), matrixUser) }

    private fun change(done: Int, block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }.fold(
                onSuccess = { _messages.send(context.getString(done)); load() },
                onFailure = { _messages.send(describe(it)) },
            )
        }
    }

    private fun describe(e: Throwable): String = when (e) {
        is ApiException -> context.getString(R.string.action_failed, e.serverMessage.ifBlank { e.error.ifBlank { e.status.toString() } })
        is IOException -> context.getString(R.string.offline_needed)
        else -> context.getString(R.string.action_failed, e.message ?: e.javaClass.simpleName)
    }
}
