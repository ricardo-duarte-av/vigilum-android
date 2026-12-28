package pt.aguiarvieira.vigilum.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FeedDao {
    @Query("SELECT * FROM folders ORDER BY position, name COLLATE NOCASE")
    fun folders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM subscriptions ORDER BY title COLLATE NOCASE")
    fun subscriptions(): Flow<List<SubscriptionEntity>>

    @Upsert suspend fun upsertFolders(folders: List<FolderEntity>)
    @Upsert suspend fun upsertSubscriptions(subs: List<SubscriptionEntity>)

    @Query("DELETE FROM folders WHERE id IN (:ids)") suspend fun deleteFolders(ids: List<Long>)
    @Query("UPDATE subscriptions SET folderId = NULL WHERE folderId IN (:ids)") suspend fun unfileFolders(ids: List<Long>)
    @Query("SELECT feedId FROM subscriptions WHERE id IN (:ids)") suspend fun feedIdsOf(ids: List<Long>): List<Long>
    @Query("DELETE FROM subscriptions WHERE id IN (:ids)") suspend fun deleteSubscriptions(ids: List<Long>)

    @Query("SELECT DISTINCT icon FROM subscriptions WHERE icon != ''") suspend fun icons(): List<String>

    @Query("SELECT * FROM subscriptions WHERE feedId = :feedId LIMIT 1")
    fun subscriptionOf(feedId: Long): Flow<SubscriptionEntity?>
    @Query("UPDATE subscriptions SET viewApp = :view WHERE id = :id") suspend fun setViewApp(id: Long, view: String)

    @Query("DELETE FROM folders") suspend fun clearFolders()
    @Query("DELETE FROM subscriptions") suspend fun clearSubscriptions()
}

@Dao
interface EntryDao {
    // Lists: newest first, without content. :unreadOnly 1 = unread only.
    @Query(
        """SELECT id, feedId, feedTitle, url, title, summary, image, icon, publishedAt, read, starred FROM entries
           WHERE (:unreadOnly = 0 OR read = 0) ORDER BY publishedAt DESC, id DESC""",
    )
    fun all(unreadOnly: Boolean): Flow<List<EntryListItem>>

    @Query(
        """SELECT id, feedId, feedTitle, url, title, summary, image, icon, publishedAt, read, starred FROM entries
           WHERE starred = 1 ORDER BY publishedAt DESC, id DESC""",
    )
    fun starred(): Flow<List<EntryListItem>>

    @Query(
        """SELECT id, feedId, feedTitle, url, title, summary, image, icon, publishedAt, read, starred FROM entries
           WHERE feedId = :feedId AND (:unreadOnly = 0 OR read = 0) ORDER BY publishedAt DESC, id DESC""",
    )
    fun byFeed(feedId: Long, unreadOnly: Boolean): Flow<List<EntryListItem>>

    @Query(
        """SELECT id, feedId, feedTitle, url, title, summary, image, icon, publishedAt, read, starred FROM entries
           WHERE feedId IN (SELECT feedId FROM subscriptions WHERE folderId = :folderId) AND (:unreadOnly = 0 OR read = 0)
           ORDER BY publishedAt DESC, id DESC""",
    )
    fun byFolder(folderId: Long, unreadOnly: Boolean): Flow<List<EntryListItem>>

    @Query("SELECT * FROM entries WHERE id = :id") fun entry(id: Long): Flow<EntryEntity?>

    @Query("SELECT feedId, COUNT(*) AS unread FROM entries WHERE read = 0 GROUP BY feedId")
    fun unreadByFeed(): Flow<List<UnreadCount>>

    /** Each feed's newest article (SQLite takes the other columns from the MAX row). */
    @Query(
        """SELECT id, feedId, feedTitle, url, title, summary, image, icon, MAX(publishedAt) AS publishedAt, read, starred
           FROM entries GROUP BY feedId""",
    )
    fun latestByFeed(): Flow<List<EntryListItem>>

    /** The most recently starred article. */
    @Query(
        """SELECT id, feedId, feedTitle, url, title, summary, image, icon, publishedAt, read, starred FROM entries
           WHERE starred = 1 ORDER BY starredAt DESC, id DESC LIMIT 1""",
    )
    fun latestStarred(): Flow<EntryListItem?>

    @Query("SELECT COUNT(*) FROM entries WHERE read = 0") fun unreadTotal(): Flow<Int>
    @Query("SELECT COUNT(*) FROM entries WHERE starred = 1") fun starredTotal(): Flow<Int>

    @Upsert suspend fun upsert(entries: List<EntryEntity>)
    @Query("DELETE FROM entries WHERE id IN (:ids)") suspend fun delete(ids: List<Long>)
    @Query("DELETE FROM entries WHERE feedId IN (:feedIds) AND starred = 0") suspend fun deleteUnstarredOfFeeds(feedIds: List<Long>)
    @Query("DELETE FROM entries") suspend fun clear()

    @Query("UPDATE entries SET read = :read, readAt = :at WHERE id IN (:ids)")
    suspend fun setRead(ids: List<Long>, read: Boolean, at: Long)

    @Query("UPDATE entries SET starred = :starred, starredAt = :at WHERE id IN (:ids)")
    suspend fun setStarred(ids: List<Long>, starred: Boolean, at: Long)

    /** Unread ids a "mark all as read" covers (0 = any feed/folder). */
    @Query(
        """SELECT id FROM entries WHERE read = 0
           AND (:feedId = 0 OR feedId = :feedId)
           AND (:folderId = 0 OR feedId IN (SELECT feedId FROM subscriptions WHERE folderId = :folderId))
           AND (:starredOnly = 0 OR starred = 1)""",
    )
    suspend fun unreadIds(feedId: Long, folderId: Long, starredOnly: Boolean): List<Long>

    /** Unread articles' content, newest first, for downloading their images (Full). */
    @Query("SELECT content FROM entries WHERE read = 0 AND content IS NOT NULL ORDER BY publishedAt DESC LIMIT :limit")
    suspend fun unreadContents(limit: Int): List<String>

    /** Unread articles' images, newest first, for offline downloads. */
    @Query("SELECT image FROM entries WHERE read = 0 AND image != '' ORDER BY publishedAt DESC LIMIT :limit")
    suspend fun unreadImages(limit: Int): List<String>

    /** Local retention: read, unstarred and old, with no unsent change. */
    @Query(
        """DELETE FROM entries WHERE read = 1 AND starred = 0 AND publishedAt < :before
           AND id NOT IN (SELECT entryId FROM pending_changes)""",
    )
    suspend fun prune(before: Long): Int
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(changes: List<PendingChange>)
    @Query("SELECT * FROM pending_changes ORDER BY createdAt") suspend fun changes(): List<PendingChange>
    @Query("DELETE FROM pending_changes WHERE entryId = :entryId AND field = :field AND createdAt = :createdAt")
    suspend fun deleteIfUnchanged(entryId: Long, field: String, createdAt: Long)

    @Insert suspend fun putMarkAll(op: PendingMarkAll): Long
    @Query("SELECT * FROM pending_mark_all ORDER BY id") suspend fun markAlls(): List<PendingMarkAll>
    @Query("DELETE FROM pending_mark_all WHERE id = :id") suspend fun deleteMarkAll(id: Long): Int

    @Query("SELECT COUNT(*) FROM pending_changes") fun pendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putFeedView(view: PendingFeedView)
    @Query("SELECT * FROM pending_feed_views") suspend fun feedViews(): List<PendingFeedView>
    @Query("DELETE FROM pending_feed_views WHERE subscriptionId = :id AND view = :view")
    suspend fun deleteFeedView(id: Long, view: String)

    /** A "mark all as read" covers earlier unsent read/unread taps on the same articles. */
    @Query("DELETE FROM pending_changes WHERE field = 'read' AND entryId IN (:ids)")
    suspend fun dropReadChanges(ids: List<Long>)
}

@Dao
interface SyncStateDao {
    @Query("SELECT * FROM sync_state WHERE `key` = 0") suspend fun get(): SyncStateEntity?
    @Query("SELECT * FROM sync_state WHERE `key` = 0") fun observe(): Flow<SyncStateEntity?>
    @Upsert suspend fun put(state: SyncStateEntity)
}
