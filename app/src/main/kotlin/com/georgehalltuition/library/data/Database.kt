package com.georgehalltuition.library.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.georgehalltuition.library.security.SecureStore
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Entity(tableName = "books")
class BookRow(@PrimaryKey val id: String, val position: Int, val json: String)

/** Small cached JSON documents: shelves, the inbox, reader settings. */
@Entity(tableName = "documents")
class DocumentRow(@PrimaryKey val name: String, val json: String)

@Entity(tableName = "progress")
data class ProgressRow(
    @PrimaryKey val bookId: String,
    val page: Int,
    val total: Int,
    /** EPUB position: chapter, and how far through it. */
    val chapter: Int,
    val fraction: Float,
    val updatedAt: Long,
)

@Entity(tableName = "offline")
data class OfflineRow(
    @PrimaryKey val bookId: String,
    val ownerId: String,
    val fileName: String,
    /** The book key, wrapped by the Android Keystore. */
    val wrappedKey: ByteArray,
    val keepUntil: Long,
    val renewedAt: Long,
    val sizeBytes: Long,
    val format: String,
    val bookJson: String,
) {
    override fun equals(other: Any?) = other is OfflineRow && other.fileName == fileName &&
        other.keepUntil == keepUntil && other.renewedAt == renewedAt
    override fun hashCode() = fileName.hashCode()
}

@Entity(tableName = "events")
class EventRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val book: String,
    val session: String,
    val kind: String,
    val page: Int?,
    val total: Int?,
    val at: String,
)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM books ORDER BY position") fun books(): Flow<List<BookRow>>
    @Query("SELECT * FROM books WHERE id = :id") suspend fun book(id: String): BookRow?
    @Query("SELECT * FROM books") suspend fun booksNow(): List<BookRow>
    @Query("UPDATE books SET json = :json WHERE id = :id") suspend fun updateBook(id: String, json: String)
    @Query("DELETE FROM books") suspend fun clearBooks()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBooks(rows: List<BookRow>)

    @Transaction
    suspend fun replaceBooks(rows: List<BookRow>) {
        clearBooks()
        rows.chunked(500).forEach { insertBooks(it) }
    }

    @Query("SELECT json FROM documents WHERE name = :name") fun document(name: String): Flow<String?>
    @Query("SELECT json FROM documents WHERE name = :name") suspend fun documentNow(name: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putDocument(row: DocumentRow)

    @Query("SELECT * FROM progress ORDER BY updatedAt DESC") fun progress(): Flow<List<ProgressRow>>
    @Query("SELECT * FROM progress WHERE bookId = :id") suspend fun progressFor(id: String): ProgressRow?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putProgress(row: ProgressRow)

    @Query("SELECT * FROM offline") fun offline(): Flow<List<OfflineRow>>
    @Query("SELECT * FROM offline") suspend fun offlineNow(): List<OfflineRow>
    @Query("SELECT * FROM offline WHERE bookId = :id") suspend fun offlineFor(id: String): OfflineRow?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putOffline(row: OfflineRow)
    @Query("UPDATE offline SET keepUntil = :keepUntil, renewedAt = :renewedAt WHERE bookId = :id")
    suspend fun renewOffline(id: String, keepUntil: Long, renewedAt: Long)
    @Query("UPDATE offline SET bookJson = :json WHERE bookId = :id") suspend fun updateOfflineBook(id: String, json: String)
    @Query("DELETE FROM offline WHERE bookId = :id") suspend fun deleteOffline(id: String)

    @Insert suspend fun addEvent(row: EventRow)
    @Query("SELECT * FROM events ORDER BY id LIMIT :limit") suspend fun events(limit: Int): List<EventRow>
    @Query("DELETE FROM events WHERE id IN (:ids)") suspend fun deleteEvents(ids: List<Long>)
}

@Database(
    entities = [BookRow::class, DocumentRow::class, ProgressRow::class, OfflineRow::class, EventRow::class],
    version = 1,
    exportSchema = false,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao

    companion object {
        private const val PREFIX = "ghl_"

        /** One SQLCipher database per person; the name is a hash, the key is random. */
        suspend fun open(context: Context, userId: String, store: SecureStore): LibraryDatabase {
            System.loadLibrary("sqlcipher")
            var key = store.get(SecureStore.DATABASE_KEY)
            if (key == null) {
                // No key means anything already there can never be read again.
                deleteAll(context)
                key = ByteArray(32).also(SecureRandom()::nextBytes)
                store.put(SecureStore.DATABASE_KEY, key)
            }
            val hash = MessageDigest.getInstance("SHA-256").digest(userId.toByteArray())
                .take(12).joinToString("") { "%02x".format(it) }
            return Room.databaseBuilder(context, LibraryDatabase::class.java, "$PREFIX$hash.db")
                .openHelperFactory(SupportOpenHelperFactory(key))
                .build()
        }

        fun deleteAll(context: Context) {
            context.databaseList().filter { it.startsWith(PREFIX) }.forEach(context::deleteDatabase)
        }
    }
}
