package pt.aguiarvieira.vigilum.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pt.aguiarvieira.vigilum.data.ReaderRepository
import pt.aguiarvieira.vigilum.data.LinkOpening
import pt.aguiarvieira.vigilum.data.ReaderSettings
import pt.aguiarvieira.vigilum.data.SettingsRepository
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.db.EntryEntity
import pt.aguiarvieira.vigilum.media.AudioPlayer
import pt.aguiarvieira.vigilum.reader.ArticleParser
import pt.aguiarvieira.vigilum.reader.Block
import pt.aguiarvieira.vigilum.reader.MediaKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One article, ready to show. */
sealed interface PageState {
    data object Loading : PageState
    data object Missing : PageState
    /** [showSummary]: the article has no content of its own, only a summary (and maybe an episode). */
    /** [imageLinks]: links to image files, and the server's copy of each, for [ImageViewer]. */
    data class Ready(
        val entry: EntryEntity,
        val blocks: List<Block>,
        val showHero: Boolean,
        val showSummary: Boolean,
        val imageLinks: Map<String, String> = emptyMap(),
    ) : PageState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ReaderViewModel.Factory::class)
class ReaderViewModel @AssistedInject constructor(
    @Assisted private val entryId: Long,
    @Assisted private val source: Source?,
    private val repository: ReaderRepository,
    private val settings: SettingsRepository,
    /** Plays episodes; shown by audio cards in articles. */
    val audio: AudioPlayer,
) : ViewModel() {
    init {
        audio.connect()
    }

    @AssistedFactory
    interface Factory {
        fun create(entryId: Long, source: Source?): ReaderViewModel
    }

    /** What the pager pages through; fixed when the reader opens. */
    val ids: StateFlow<List<Long>?> = MutableStateFlow<List<Long>?>(null).also { ids ->
        viewModelScope.launch {
            ids.value = if (source == null) {
                listOf(entryId)
            } else {
                val unreadOnly = settings.settings.first().unreadOnly && source != Source.Starred
                repository.pagerIds(source, unreadOnly, include = entryId)
            }
        }
    }

    val initialId: Long get() = entryId

    private val current = MutableStateFlow(entryId)
    val currentId: StateFlow<Long> = current

    /** The article on screen, for the toolbar. */
    val entry: StateFlow<EntryEntity?> = current.flatMapLatest { repository.entry(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val readerSettings: StateFlow<ReaderSettings> = settings.settings.map { it.reader }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReaderSettings())

    /** Where links open when no app claims them. */
    val links: StateFlow<LinkOpening> = settings.settings.map { it.links }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LinkOpening.InApp)

    private val pages = HashMap<Long, StateFlow<PageState>>()

    /** An article's page; parsed again only when its content changes. */
    fun page(id: Long): StateFlow<PageState> = pages.getOrPut(id) {
        val entry = repository.entry(id)
        val blocks = entry.map { it?.content to it?.url }.distinctUntilChanged()
            .map { (content, url) -> ArticleParser.parse(content.orEmpty(), url) to ArticleParser.imageLinks(content.orEmpty(), url) }
            .flowOn(Dispatchers.Default)
        combine(entry, blocks) { e, (b, links) -> if (e == null) PageState.Missing else ready(e, b, links) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PageState.Loading)
    }

    private val markedRead = HashSet<Long>()

    /** The user settled on [id]: it is the current article, and read. */
    fun shown(id: Long) {
        current.value = id
        if (!markedRead.add(id)) return
        viewModelScope.launch {
            val e = repository.entry(id).first() ?: return@launch
            if (!e.read) repository.setRead(listOf(id), true)
        }
    }

    fun toggleStar() {
        val e = entry.value ?: return
        viewModelScope.launch { repository.setStarred(e.id, !e.starred) }
    }

    fun toggleRead() {
        val e = entry.value ?: return
        viewModelScope.launch { repository.setRead(listOf(e.id), !e.read) }
    }

    fun setReaderSettings(value: ReaderSettings) {
        viewModelScope.launch { settings.setReader(value) }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        fun ready(e: EntryEntity, parsed: List<Block>, imageLinks: Map<String, String> = emptyMap()): PageState.Ready {
            val blocks = parsed + enclosures(e, parsed)
            // Show the list image on top unless the article starts with an
            // image (often the same one, maybe at another size) or has it.
            val first = blocks.firstOrNull { it is Block.Image } as? Block.Image
            val showHero = e.image.isNotEmpty() && blocks.firstOrNull() !is Block.Image &&
                (first == null || first.src.substringBefore('?') != e.image.substringBefore('?'))
            return PageState.Ready(e, blocks, showHero, showSummary = parsed.isEmpty() && e.summary.isNotBlank(), imageLinks)
        }

        /** Podcast and video enclosures not already in the article. */
        fun enclosures(e: EntryEntity, blocks: List<Block>): List<Block> {
            val inBody = blocks.filterIsInstance<Block.Media>().map { it.url }.toSet()
            val list = runCatching { json.parseToJsonElement(e.enclosures) as kotlinx.serialization.json.JsonArray }
                .getOrNull() ?: return emptyList()
            return list.mapNotNull { el ->
                val o = el.jsonObject
                val url = o["url"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val type = o["type"]?.jsonPrimitive?.content.orEmpty()
                val kind = when {
                    type.startsWith("audio/") -> MediaKind.Audio
                    type.startsWith("video/") -> MediaKind.Video
                    else -> return@mapNotNull null
                }
                // The server gives audio and video as proxied /media/ paths.
                if (url in inBody || !url.startsWith("/media/")) null else Block.Media(kind, url)
            }.distinct()
        }
    }
}
