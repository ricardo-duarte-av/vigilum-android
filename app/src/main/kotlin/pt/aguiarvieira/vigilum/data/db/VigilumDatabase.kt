package pt.aguiarvieira.vigilum.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import java.util.concurrent.ConcurrentHashMap

/** The offline cache of one account. */
@Database(
    entities = [
        FolderEntity::class, SubscriptionEntity::class, EntryEntity::class,
        PendingChange::class, PendingMarkAll::class, PendingFeedView::class, SyncStateEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class VigilumDatabase : RoomDatabase() {
    abstract fun feeds(): FeedDao
    abstract fun entries(): EntryDao
    abstract fun outbox(): OutboxDao
    abstract fun syncState(): SyncStateDao
}

/** Opens each account's database (account-<id>.db) once, and deletes it with the account. */
class DatabaseProvider(private val context: Context, private val inMemory: Boolean = false) {
    private val open = ConcurrentHashMap<String, VigilumDatabase>()

    fun get(accountId: String): VigilumDatabase = open.getOrPut(accountId) {
        val builder = if (inMemory) {
            Room.inMemoryDatabaseBuilder(context, VigilumDatabase::class.java)
        } else {
            Room.databaseBuilder(context, VigilumDatabase::class.java, fileName(accountId))
        }
        // It is a cache of the server: rebuild it rather than migrate by hand
        // when a schema change has no migration.
        builder.fallbackToDestructiveMigration(dropAllTables = true).build()
    }

    fun delete(accountId: String) {
        open.remove(accountId)?.close()
        if (!inMemory) context.deleteDatabase(fileName(accountId))
    }

    private fun fileName(accountId: String) = "account-$accountId.db"
}
