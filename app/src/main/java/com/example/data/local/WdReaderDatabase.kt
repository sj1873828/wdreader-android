package com.example.data.local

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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val fileName: String,
    val remoteHref: String,
    val formatName: String,
    val isSaved: Boolean,
    val progress: Float,
    val isFavorite: Boolean,
    val lastReadTs: Long,
    val lastLocation: String?,
    val lastPage: Int,
    val zoomPercent: Int,
    val localFilePath: String?,
    val localCoverPath: String?,
    val remoteCoverUrl: String?,
    val fileSizeBytes: Long,
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookFileName: String,
    val name: String,
    val timestamp: Long,
    val loc: String?,
    val page: Int?,
)

@Entity(tableName = "tts_history")
data class TtsHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookFileName: String,
    val timestamp: Long,
    val positionLabel: String,
    val excerpt: String,
    val loc: String?,
    val page: Int,
)

@Entity(tableName = "exported_audios")
data class ExportedAudioEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookFileName: String,
    val title: String,
    val formatName: String,
    val filePath: String?,
    val fileUri: String?,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val createdAt: Long,
    val remoteSyncedPath: String?,
)

@Entity(tableName = "timeline_events")
data class TimelineEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookFileName: String,
    val timestamp: Long,
    val eventType: String,
    val detailLabel: String,
    val positionLabel: String,
    val loc: String?,
    val page: Int,
    val episodeIndex: Int = 0,
    val positionMs: Long = 0L,
)

@Entity(tableName = "reading_sessions")
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookFileName: String,
    val startTimestamp: Long,
    val durationSeconds: Long,
    val sourceType: String,
)

@Entity(tableName = "audiobook_progress")
data class AudiobookProgressEntity(
    @PrimaryKey val bookKey: String,
    val currentEpisodeIndex: Int,
    val positionMs: Long,
    val totalDurationMs: Long,
    val playbackSpeed: Float,
    val updatedAt: Long,
)

@Entity(tableName = "relatos")
data class RelatoEntity(
    @PrimaryKey val fileName: String,
    val title: String,
    val remoteHref: String,
    val sourceUrl: String?,
    val author: String?,
    val excerpt: String?,
    val localFilePath: String?,
    val fileSizeBytes: Long,
    val updatedAt: Long,
    val progress: Float,
    val lastLocation: String?,
    val lastPage: Int,
    val folderPath: String = "",
)

@Entity(tableName = "relato_folders")
data class RelatoFolderEntity(
    @PrimaryKey val path: String,
    val createdAt: Long,
)

@Entity(tableName = "relato_search_history")
data class RelatoSearchHistoryEntity(
    @PrimaryKey val query: String,
    val normalizedQuery: String,
    val resultsJson: String,
    val hitCount: Int,
    val timestamp: Long,
)

@Entity(tableName = "hidden_items")
data class HiddenItemEntity(
    @PrimaryKey val itemKey: String,
    val itemType: String,
    val title: String,
    val createdAt: Long,
)

@Dao
interface BookDao {
    @Query("SELECT * FROM books WHERE isSaved = :isSaved ORDER BY isFavorite DESC, lastReadTs DESC, fileName ASC")
    fun observeBooks(isSaved: Boolean): Flow<List<BookEntity>>

    @Query("SELECT * FROM books ORDER BY isFavorite DESC, lastReadTs DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE fileName = :fileName LIMIT 1")
    suspend fun getBook(fileName: String): BookEntity?

    @Query("SELECT * FROM books")
    suspend fun getAllBooksSnapshot(): List<BookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBooks(books: List<BookEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: BookEntity)

    @Query("DELETE FROM books WHERE fileName = :fileName")
    suspend fun deleteBook(fileName: String)

    @Query("DELETE FROM books WHERE fileName IN (:fileNames)")
    suspend fun deleteBooks(fileNames: List<String>)

    @Query("DELETE FROM books WHERE isSaved = :isSaved AND localFilePath IS NULL")
    suspend fun clearRemoteOnlyBooks(isSaved: Boolean)

    @Query("SELECT * FROM bookmarks WHERE bookFileName = :fileName ORDER BY timestamp DESC")
    fun observeBookmarks(fileName: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE bookFileName = :fileName ORDER BY timestamp DESC")
    suspend fun getBookmarksSnapshot(fileName: String): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks")
    suspend fun getAllBookmarksSnapshot(): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmarks(bookmarks: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: Long)

    @Query("DELETE FROM bookmarks WHERE bookFileName = :fileName")
    suspend fun deleteBookmarksForBook(fileName: String)

    @Query("SELECT * FROM tts_history WHERE bookFileName = :fileName ORDER BY timestamp DESC LIMIT 50")
    fun observeTtsHistory(fileName: String): Flow<List<TtsHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTtsHistory(entry: TtsHistoryEntity)

    @Query("DELETE FROM tts_history WHERE id = :id")
    suspend fun deleteTtsHistoryById(id: Long)

    @Query("DELETE FROM tts_history WHERE bookFileName = :fileName")
    suspend fun clearTtsHistoryForBook(fileName: String)

    @Query("SELECT * FROM exported_audios ORDER BY createdAt DESC")
    fun observeAllExportedAudios(): Flow<List<ExportedAudioEntity>>

    @Query("SELECT * FROM exported_audios ORDER BY createdAt DESC")
    suspend fun getAllExportedAudiosSnapshot(): List<ExportedAudioEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAudio(audio: ExportedAudioEntity): Long

    @Query("UPDATE exported_audios SET remoteSyncedPath = :remotePath WHERE id = :id")
    suspend fun updateAudioRemotePath(id: Long, remotePath: String)

    @Query("DELETE FROM exported_audios WHERE id = :id")
    suspend fun deleteAudioById(id: Long)

    @Query("SELECT * FROM timeline_events WHERE bookFileName = :fileName ORDER BY timestamp DESC LIMIT 200")
    fun observeTimelineEvents(fileName: String): Flow<List<TimelineEventEntity>>

    @Query("SELECT * FROM timeline_events ORDER BY timestamp DESC LIMIT 200")
    fun observeAllTimelineEvents(): Flow<List<TimelineEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTimelineEvent(event: TimelineEventEntity)

    @Query("DELETE FROM timeline_events WHERE id = :id")
    suspend fun deleteTimelineEventById(id: Long)

    @Query("SELECT * FROM reading_sessions ORDER BY startTimestamp DESC")
    fun observeAllReadingSessions(): Flow<List<ReadingSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReadingSession(session: ReadingSessionEntity)

    @Query("SELECT * FROM audiobook_progress ORDER BY updatedAt DESC")
    fun observeAllAudiobookProgress(): Flow<List<AudiobookProgressEntity>>

    @Query("SELECT * FROM audiobook_progress WHERE bookKey = :bookKey LIMIT 1")
    suspend fun getAudiobookProgress(bookKey: String): AudiobookProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAudiobookProgress(progress: AudiobookProgressEntity)

    @Query("SELECT * FROM relatos ORDER BY updatedAt DESC, fileName ASC")
    fun observeRelatos(): Flow<List<RelatoEntity>>

    @Query("SELECT * FROM relatos WHERE fileName = :fileName LIMIT 1")
    suspend fun getRelato(fileName: String): RelatoEntity?

    @Query("SELECT * FROM relatos")
    suspend fun getAllRelatosSnapshot(): List<RelatoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRelato(relato: RelatoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRelatos(relatos: List<RelatoEntity>)

    @Query("DELETE FROM relatos WHERE fileName = :fileName")
    suspend fun deleteRelatoByFileName(fileName: String)

    @Query("DELETE FROM relatos WHERE localFilePath IS NULL")
    suspend fun clearRemoteOnlyRelatos()

    @Query("UPDATE relatos SET folderPath = :folderPath WHERE fileName = :fileName")
    suspend fun updateRelatoFolder(fileName: String, folderPath: String)

    @Query("SELECT * FROM relato_folders ORDER BY path ASC")
    fun observeRelatoFolders(): Flow<List<RelatoFolderEntity>>

    @Query("SELECT * FROM relato_folders ORDER BY path ASC")
    suspend fun getRelatoFoldersSnapshot(): List<RelatoFolderEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRelatoFolder(folder: RelatoFolderEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRelatoFolders(folders: List<RelatoFolderEntity>)

    @Query("DELETE FROM relato_folders WHERE path = :path")
    suspend fun deleteRelatoFolder(path: String)

    @Query("SELECT * FROM relato_search_history ORDER BY timestamp DESC LIMIT 20")
    fun observeRelatoSearchHistory(): Flow<List<RelatoSearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRelatoSearchHistory(entry: RelatoSearchHistoryEntity)

    @Query("DELETE FROM relato_search_history WHERE `query` = :query")
    suspend fun deleteRelatoSearchHistory(query: String)

    @Query("DELETE FROM relato_search_history")
    suspend fun clearRelatoSearchHistory()

    @Query("SELECT * FROM hidden_items ORDER BY createdAt DESC")
    fun observeHiddenItems(): Flow<List<HiddenItemEntity>>

    @Query("SELECT itemKey FROM hidden_items")
    suspend fun getHiddenItemKeysSnapshot(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHiddenItem(item: HiddenItemEntity)

    @Query("DELETE FROM hidden_items WHERE itemKey = :itemKey")
    suspend fun deleteHiddenItem(itemKey: String)
}

@Database(
    entities = [
        BookEntity::class,
        BookmarkEntity::class,
        TtsHistoryEntity::class,
        ExportedAudioEntity::class,
        TimelineEventEntity::class,
        ReadingSessionEntity::class,
        AudiobookProgressEntity::class,
        RelatoEntity::class,
        RelatoFolderEntity::class,
        RelatoSearchHistoryEntity::class,
        HiddenItemEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class WdReaderDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tts_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookFileName` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `positionLabel` TEXT NOT NULL,
                        `excerpt` TEXT NOT NULL,
                        `loc` TEXT,
                        `page` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `exported_audios` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookFileName` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `formatName` TEXT NOT NULL,
                        `filePath` TEXT,
                        `fileUri` TEXT,
                        `durationMs` INTEGER NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `remoteSyncedPath` TEXT
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `timeline_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookFileName` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `detailLabel` TEXT NOT NULL,
                        `positionLabel` TEXT NOT NULL,
                        `loc` TEXT,
                        `page` INTEGER NOT NULL,
                        `episodeIndex` INTEGER NOT NULL DEFAULT 0,
                        `positionMs` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookFileName` TEXT NOT NULL,
                        `startTimestamp` INTEGER NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `sourceType` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audiobook_progress` (
                        `bookKey` TEXT PRIMARY KEY NOT NULL,
                        `currentEpisodeIndex` INTEGER NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `totalDurationMs` INTEGER NOT NULL,
                        `playbackSpeed` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `relatos` (
                        `fileName` TEXT PRIMARY KEY NOT NULL,
                        `title` TEXT NOT NULL,
                        `remoteHref` TEXT NOT NULL,
                        `sourceUrl` TEXT,
                        `author` TEXT,
                        `excerpt` TEXT,
                        `localFilePath` TEXT,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `progress` REAL NOT NULL,
                        `lastLocation` TEXT,
                        `lastPage` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `relatos` ADD COLUMN `folderPath` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `relato_folders` (
                        `path` TEXT PRIMARY KEY NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `relato_search_history` (
                        `query` TEXT PRIMARY KEY NOT NULL,
                        `normalizedQuery` TEXT NOT NULL,
                        `resultsJson` TEXT NOT NULL,
                        `hitCount` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hidden_items` (
                        `itemKey` TEXT PRIMARY KEY NOT NULL,
                        `itemType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        fun build(context: Context): WdReaderDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                WdReaderDatabase::class.java,
                "wdreader.db",
            ).addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
            ).build()
    }
}
