package pt.aguiarvieira.vigilum.push

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A decrypted push from the server: enough to notify without an API call. */
@Serializable
data class PushPayload(
    val type: String,
    val total: Int = 0,
    val entries: List<Entry> = emptyList(),
    /** For [DISMISS]: articles read elsewhere, whose notifications go. */
    val ids: List<Long> = emptyList(),
) {
    @Serializable
    data class Entry(
        val id: Long,
        @SerialName("feed_id") val feedId: Long,
        val feed: String = "",
        val title: String = "",
        val url: String = "",
        /** Paths on the Vigilum server (/img/…), set when the thumbnail is cached. */
        val image: String = "",
        val icon: String = "",
        val published: Long = 0,
    )

    companion object {
        const val ENTRIES = "entries"
        const val DISMISS = "dismiss"
        const val SYNC = "sync"
        const val TEST = "test"
    }
}

/** Opening an article from a notification. */
data class OpenRequest(val entryId: Long, val feedId: Long, val feedName: String)
