package pt.aguiarvieira.vigilum.data.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import pt.aguiarvieira.vigilum.account.Account
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Follows the server's event stream (GET /api/v1/events) while the app is
 * in the foreground, and calls [onChange] when the server says something
 * changed, and after each (re)connect, since events may have been missed.
 * Events carry no data: the answer is an incremental sync.
 */
class LiveUpdates(
    private val client: OkHttpClient,
    private val account: Flow<Account?>,
    private val foreground: Flow<Boolean>,
    private val scope: CoroutineScope,
    private val onChange: () -> Unit,
    private val minBackoffMs: Long = 5_000,
    private val maxBackoffMs: Long = 5 * 60_000,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        scope.launch {
            combine(account, foreground) { acc, fg -> acc.takeIf { fg } }
                .distinctUntilChanged { a, b -> a?.id == b?.id && a?.apiBase == b?.apiBase }
                .collectLatest { acc -> if (acc != null) follow(acc) }
        }
    }

    private suspend fun follow(account: Account) {
        var backoff = minBackoffMs
        while (true) {
            val heard = try {
                stream(account)
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                false
            }
            // A stream that worked (the server ends it every 30 minutes)
            // reconnects soon; repeated failures back off.
            backoff = if (heard) minBackoffMs else (backoff * 2).coerceAtMost(maxBackoffMs)
            delay(if (heard) minBackoffMs / 5 else backoff)
        }
    }

    /** Reads one stream until it ends. Returns whether it connected. */
    private suspend fun stream(account: Account): Boolean = withContext(Dispatchers.IO) {
        val call = client.newCall(
            Request.Builder().url(account.apiBase + "/events").header("Accept", "text/event-stream").build(),
        )
        // Blocking reads do not notice cancellation: cancel the call instead.
        val watcher = launch { try { awaitCancellation() } finally { call.cancel() } }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful || resp.body.contentType()?.subtype != "event-stream") return@use false
                val source = resp.body.source()
                var connected = false
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    when {
                        !connected -> {
                            connected = true
                            onChange() // catch up on whatever happened while away
                            if (line.startsWith("event:")) onChange()
                        }
                        line.startsWith("event:") -> onChange()
                    }
                }
                connected
            }
        } finally {
            watcher.cancel()
        }
    }
}
