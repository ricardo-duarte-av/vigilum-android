package pt.aguiarvieira.vigilum.ui.feeds

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.data.FeedsRepository
import pt.aguiarvieira.vigilum.data.ReaderRepository
import pt.aguiarvieira.vigilum.data.SourcesOverview
import pt.aguiarvieira.vigilum.net.ApiException
import pt.aguiarvieira.vigilum.net.FeedChoice
import pt.aguiarvieira.vigilum.net.SubscribeResult
import java.io.IOException
import javax.inject.Inject

data class FeedsUiState(
    val overview: SourcesOverview? = null,
    /** A change is being sent. */
    val busy: Boolean = false,
    /** Feeds found on a website, to choose from. */
    val choices: List<FeedChoice> = emptyList(),
    /** The folder the feed being added goes into (from the add dialog). */
    val addFolder: Long? = null,
)

@HiltViewModel
class FeedsViewModel @Inject constructor(
    repository: ReaderRepository,
    private val feeds: FeedsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val local = MutableStateFlow(FeedsUiState())

    val state: StateFlow<FeedsUiState> = combine(repository.overview, local) { o, l -> l.copy(overview = o) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FeedsUiState())

    private val _messages = Channel<String>(Channel.BUFFERED)
    /** Short messages for a snackbar. */
    val messages: Flow<String> = _messages.receiveAsFlow()

    /** Runs a change, showing [done] (if any) after it and the error if it fails. Returns success. */
    private fun <T> act(done: ((T) -> String?)? = null, block: suspend () -> Result<T>) {
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            val result = block()
            local.update { it.copy(busy = false) }
            result.fold(
                onSuccess = { v -> done?.invoke(v)?.let { _messages.send(it) } },
                onFailure = { _messages.send(describe(it)) },
            )
        }
    }

    private fun describe(e: Throwable): String = when (e) {
        is ApiException -> context.getString(R.string.action_failed, e.serverMessage.ifBlank { e.error.ifBlank { e.status.toString() } })
        is IOException -> context.getString(R.string.offline_needed)
        else -> context.getString(R.string.action_failed, e.message ?: e.javaClass.simpleName)
    }

    fun subscribe(url: String, folderId: Long?) {
        local.update { it.copy(choices = emptyList(), addFolder = folderId) }
        act({ r: SubscribeResult ->
            when (r) {
                is SubscribeResult.Subscribed -> context.getString(R.string.subscribed_to, r.subscription.title.ifBlank { r.subscription.feedUrl })
                is SubscribeResult.Choices -> {
                    local.update { it.copy(choices = r.choices) }
                    null
                }
            }
        }) { feeds.subscribe(url, folderId) }
    }

    fun choose(choice: FeedChoice?) {
        val folder = local.value.addFolder
        local.update { it.copy(choices = emptyList()) }
        if (choice != null) subscribe(choice.url, folder)
    }

    fun rename(subscriptionId: Long, title: String) = act { feeds.rename(subscriptionId, title) }

    fun move(subscriptionId: Long, folderId: Long?) = act { feeds.move(subscriptionId, folderId) }

    fun setNotify(subscriptionId: Long, notify: Boolean) = act { feeds.setNotify(subscriptionId, notify) }

    fun unsubscribe(subscriptionId: Long) = act({ _: Unit -> context.getString(R.string.unsubscribed) }) { feeds.unsubscribe(subscriptionId) }

    fun fetchNow(subscriptionId: Long) = act({ _: Unit -> context.getString(R.string.fetch_requested) }) { feeds.refresh(subscriptionId) }

    fun createFolder(name: String) = act { feeds.createFolder(name) }

    fun renameFolder(id: Long, name: String) = act { feeds.renameFolder(id, name) }

    fun deleteFolder(id: Long) = act { feeds.deleteFolder(id) }

    fun importOpml(uri: Uri) = act({ r: pt.aguiarvieira.vigilum.net.OpmlResult ->
        context.getString(R.string.opml_imported, r.added, r.skipped, r.failed)
    }) {
        val bytes = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0) }
        }
        bytes.fold(onSuccess = { feeds.importOpml(it) }, onFailure = { Result.failure(it) })
    }

    fun exportOpml(uri: Uri) = act({ _: Unit -> context.getString(R.string.opml_exported) }) {
        feeds.exportOpml().mapCatching { bytes ->
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException("cannot write")
            }
        }
    }
}
