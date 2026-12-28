package pt.aguiarvieira.vigilum.data.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.account.SessionState
import pt.aguiarvieira.vigilum.data.Downloads
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.SettingsRepository
import pt.aguiarvieira.vigilum.data.db.DatabaseProvider

/** Background work the coordinator asks for; WorkManager in the app. */
interface SyncScheduler {
    /** Periodic sync while signed in. */
    fun schedulePeriodic()
    /** A sync once a network is available (the outbox could not be sent). */
    fun scheduleRetry()
    /** A sync as soon as possible, even with the app closed (after a push). */
    fun scheduleNow()
    fun cancelAll()
}

/** Prefetches images for offline reading and smooth scrolling. */
fun interface ImagePrefetcher {
    /** [images] at the size [layout] shows them, and feed [icons]. */
    suspend fun prefetch(account: Account, images: List<String>, layout: ListLayout, icons: List<String>, bodyImages: List<String>)
}

/**
 * When to sync: on demand, shortly after local changes, and periodically in
 * the background. Cleans up an account's data when it signs out.
 */
class SyncCoordinator(
    private val session: Session,
    private val databases: DatabaseProvider,
    private val engine: SyncEngine,
    private val scheduler: SyncScheduler,
    private val settings: SettingsRepository,
    private val prefetcher: ImagePrefetcher,
    private val scope: CoroutineScope,
    /** Whether the current network is unmetered (Wi-Fi-only downloads). */
    private val unmetered: () -> Boolean = { true },
    private val flushDelayMs: Long = 1500,
) {
    val status: StateFlow<SyncStatus> get() = engine.status

    private val _refreshing = MutableStateFlow(false)
    /** A sync the user asked for (pull to refresh) is running. */
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    @Volatile private var flushJob: Job? = null
    @Volatile private var soonJob: Job? = null

    /** Starts following the session: sync on sign-in, clean up on sign-out. */
    fun start() {
        scope.launch {
            var previous: Account? = null
            session.state.collect { state ->
                when (state) {
                    is SessionState.SignedIn -> if (previous?.id != state.account.id) {
                        previous = state.account
                        scheduler.schedulePeriodic()
                        syncNow()
                    }
                    is SessionState.SignedOut -> {
                        scheduler.cancelAll()
                        previous?.let { gone -> scope.launch { forget(gone) } }
                        previous = null
                    }
                    SessionState.Loading -> Unit
                }
            }
        }
    }

    /**
     * Deletes a signed-out account's database once the screens showing it
     * are gone and no sync is using it.
     */
    private suspend fun forget(account: Account) {
        delay(FORGET_DELAY_MS)
        engine.exclusive {
            if (session.currentAccount?.id != account.id) databases.delete(account.id)
        }
    }

    /** Syncs now (app start, sign-in). */
    fun syncNow(): Job = scope.launch { sync() }

    /** Pull to refresh: like [syncNow], and shows the refresh indicator. */
    fun refresh(): Job = scope.launch {
        _refreshing.value = true
        try {
            sync()
        } finally {
            _refreshing.value = false
        }
    }

    /** The server said something changed: sync shortly, once for a burst. */
    fun syncSoon() {
        soonJob?.cancel()
        soonJob = scope.launch {
            delay(SOON_DELAY_MS)
            sync()
        }
    }

    /** Syncs on the caller's coroutine; the worker uses this. Returns false on failure. */
    suspend fun sync(): Boolean {
        val account = session.currentAccount ?: return true
        val db = databases.get(account.id)
        val ok = engine.sync(account, db)
        if (!ok) {
            scheduler.scheduleRetry()
            return false
        }
        val s = settings.settings.first()
        if (s.downloads != Downloads.Off && (!s.downloadsUnmeteredOnly || unmetered())) {
            runCatching {
                val body = if (s.downloads == Downloads.Full) {
                    db.entries().unreadContents(FULL_LIMIT).flatMap(::contentImages).distinct().take(BODY_IMAGE_LIMIT)
                } else {
                    emptyList()
                }
                prefetcher.prefetch(account, db.entries().unreadImages(PREFETCH_LIMIT), s.layout, db.feeds().icons(), body)
            }
        }
        return true
    }

    /** A read/star change was made: send it soon, coalescing quick taps. */
    fun requestFlush() {
        flushJob?.cancel()
        flushJob = scope.launch {
            delay(flushDelayMs)
            val account = session.currentAccount ?: return@launch
            if (!engine.flush(account, databases.get(account.id))) scheduler.scheduleRetry()
        }
    }

    internal companion object {
        const val FULL_LIMIT = 100
        const val BODY_IMAGE_LIMIT = 400
        private val IMG_SRC = Regex("""src="(/img/[^"]+)"""")

        /** The server's image paths inside article HTML. */
        fun contentImages(html: String): List<String> =
            IMG_SRC.findAll(html).map { it.groupValues[1].replace("&amp;", "&") }.toList()

        const val PREFETCH_LIMIT = 200
        const val FORGET_DELAY_MS = 3_000L
        const val SOON_DELAY_MS = 800L
    }
}
