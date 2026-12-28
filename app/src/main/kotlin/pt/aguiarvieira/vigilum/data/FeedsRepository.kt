package pt.aguiarvieira.vigilum.data

import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.data.sync.SyncCoordinator
import pt.aguiarvieira.vigilum.net.OpmlResult
import pt.aguiarvieira.vigilum.net.SubscribeResult
import pt.aguiarvieira.vigilum.net.VigilumApi

/**
 * Managing feeds and folders. Unlike read and star, these need the server
 * (it discovers and fetches feeds), so they are made online and a sync then
 * brings the result into Room.
 */
class FeedsRepository(
    private val session: Session,
    private val api: VigilumApi,
    private val coordinator: SyncCoordinator,
) {
    private fun account(): Account = session.currentAccount ?: throw IllegalStateException("signed out")

    private suspend fun <T> change(block: suspend (String) -> T): Result<T> = runCatching {
        val result = block(account().apiBase)
        coordinator.sync()
        result
    }

    /** Subscribed, or the feeds found on a website to choose from. */
    suspend fun subscribe(url: String, folderId: Long?): Result<SubscribeResult> =
        change { api.subscribe(it, normalize(url), folderId) }

    suspend fun rename(subscriptionId: Long, title: String) = change { api.updateSubscription(it, subscriptionId, title = title.trim()) }

    suspend fun move(subscriptionId: Long, folderId: Long?) = change { api.updateSubscription(it, subscriptionId, folderId = folderId ?: 0) }

    suspend fun setNotify(subscriptionId: Long, notify: Boolean) = change { api.updateSubscription(it, subscriptionId, push = notify) }

    suspend fun unsubscribe(subscriptionId: Long) = change { api.unsubscribe(it, subscriptionId) }

    /** Asks the server to fetch the feed now; new articles come with the live updates. */
    suspend fun refresh(subscriptionId: Long) = runCatching { api.refreshSubscription(account().apiBase, subscriptionId) }

    suspend fun createFolder(name: String) = change { api.createFolder(it, name.trim()) }

    suspend fun renameFolder(id: Long, name: String) = change { api.renameFolder(it, id, name.trim()) }

    suspend fun deleteFolder(id: Long) = change { api.deleteFolder(it, id) }

    suspend fun exportOpml(): Result<ByteArray> = runCatching { api.exportOpml(account().apiBase) }

    suspend fun importOpml(opml: ByteArray): Result<OpmlResult> = change { api.importOpml(it, opml) }

    companion object {
        /** Addresses as people type or share them: "example.com" becomes https://example.com. */
        fun normalize(url: String): String {
            val u = url.trim()
            return if (u.contains("://")) u else "https://$u"
        }

        /** The first web address in shared text (a browser shares "Title https://…"). */
        fun sharedUrl(text: String?): String? =
            text?.let { Regex("""https?://\S+""").find(it)?.value?.trimEnd('.', ',', ')', '>', '"', '\'') }
    }
}
