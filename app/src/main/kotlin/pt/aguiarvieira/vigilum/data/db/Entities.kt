package pt.aguiarvieira.vigilum.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val position: Int,
)

@Entity(tableName = "subscriptions", indices = [Index("feedId"), Index("folderId")])
data class SubscriptionEntity(
    @PrimaryKey val id: Long,
    val feedId: Long,
    val folderId: Long?,
    val title: String,
    val customTitle: String,
    val feedUrl: String,
    val siteUrl: String,
    /** Image path on the server (/img/…), or empty. */
    val icon: String,
    val push: Boolean,
    val lastSuccessAt: Long,
    val errorCount: Int,
    val lastError: String,
    /** The feed's layout in the app ("list", "cards", "gallery"), or "" for the app's own. */
    val viewApp: String = "",
)

/** A feed layout picked in the app that the server has not got yet. */
@Entity(tableName = "pending_feed_views")
data class PendingFeedView(
    @PrimaryKey val subscriptionId: Long,
    val view: String,
)

/** An article as this user sees it. [id] is the server's article id. */
@Entity(
    tableName = "entries",
    indices = [Index("feedId", "publishedAt"), Index("read", "publishedAt"), Index("starred", "publishedAt")],
)
data class EntryEntity(
    @PrimaryKey val id: Long,
    val feedId: Long,
    val feedTitle: String,
    val url: String,
    val title: String,
    val author: String,
    val summary: String,
    /** Sanitized HTML; null if not downloaded. */
    val content: String?,
    val image: String,
    val icon: String,
    /** JSON array of {url, type, length}. */
    val enclosures: String,
    val publishedAt: Long,
    val read: Boolean,
    val starred: Boolean,
    val readAt: Long,
    val starredAt: Long,
    val updatedAt: Long,
)

/** What the article list shows: no content. */
data class EntryListItem(
    val id: Long,
    val feedId: Long,
    val feedTitle: String,
    val url: String,
    val title: String,
    val summary: String,
    val image: String,
    val icon: String,
    val publishedAt: Long,
    val read: Boolean,
    val starred: Boolean,
)

/** A read/star change not yet sent; the latest one per entry and field wins. */
@Entity(tableName = "pending_changes", primaryKeys = ["entryId", "field"])
data class PendingChange(
    val entryId: Long,
    /** [FIELD_READ] or [FIELD_STARRED]. */
    val field: String,
    val value: Boolean,
    val createdAt: Long,
) {
    companion object {
        const val FIELD_READ = "read"
        const val FIELD_STARRED = "starred"
    }
}

/** A "mark all as read" not yet sent. 0 means "any" for feed and folder. */
@Entity(tableName = "pending_mark_all")
data class PendingMarkAll(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val feedId: Long,
    val folderId: Long,
    val starredOnly: Boolean,
    /** Server time (Unix ms): only articles the server had by then. */
    val upTo: Long,
    val createdAt: Long,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val key: Int = 0,
    val cursor: String?,
    /** The server's clock at the last sync (from its Date header). */
    val serverTime: Long,
    /** Device time of the last successful sync. */
    val lastSyncAt: Long,
)

data class UnreadCount(
    @ColumnInfo(name = "feedId") val feedId: Long,
    @ColumnInfo(name = "unread") val unread: Int,
)
