package com.turboload.manager.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

enum class Status { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELED, WAITING_NETWORK }

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val fileName: String,
    val nameLocked: Boolean = false,
    val mimeType: String? = null,
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val status: Status = Status.QUEUED,
    val connections: Int = 8,
    val resumable: Boolean = false,
    val probed: Boolean = false,
    val etag: String? = null,
    val headers: String = "",
    val cookie: String = "",
    val userAgent: String = "",
    val authUser: String = "",
    val authPassEnc: String = "",
    val sha256: String = "",
    val category: String = "OTHER",
    val error: String? = null,
    val filePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long = 0,
    val scheduledAt: Long = 0,
    /** Folder pilihan pengguna (URI SAF) saat unduhan dibuat; "" = folder kerja aplikasi. Berkas sementara dan akhir ikut ke sini. */
    val workTree: String = "",
)

@Entity(tableName = "segments", indices = [Index("downloadId")])
data class SegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val downloadId: Long,
    val start: Long,
    val end: Long,
    val pos: Long,
)

@Dao
abstract class DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY id DESC")
    abstract fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    abstract suspend fun get(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE url = :url LIMIT 1")
    abstract suspend fun findByUrl(url: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED','DOWNLOADING','WAITING_NETWORK') ORDER BY id")
    abstract suspend fun pending(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED','DOWNLOADING','WAITING_NETWORK','PAUSED') AND scheduledAt > 0")
    abstract suspend fun scheduled(): List<DownloadEntity>

    @Insert abstract suspend fun insert(d: DownloadEntity): Long
    @Update abstract suspend fun update(d: DownloadEntity)

    @Query("UPDATE downloads SET downloadedBytes = :bytes WHERE id = :id")
    abstract suspend fun progress(id: Long, bytes: Long)

    @Query("UPDATE downloads SET status = :s, error = :e WHERE id = :id")
    abstract suspend fun setStatus(id: Long, s: Status, e: String?)

    @Query("DELETE FROM downloads WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("SELECT * FROM segments WHERE downloadId = :id ORDER BY start")
    abstract suspend fun segments(id: Long): List<SegmentEntity>

    @Insert abstract suspend fun insertSegments(list: List<SegmentEntity>)

    @Query("DELETE FROM segments WHERE downloadId = :id")
    abstract suspend fun deleteSegments(id: Long)

    @Transaction
    open suspend fun replaceSegments(id: Long, list: List<SegmentEntity>) {
        deleteSegments(id)
        insertSegments(list)
    }
}

@Database(entities = [DownloadEntity::class, SegmentEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    companion object {
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN workTree TEXT NOT NULL DEFAULT ''")
            }
        }
    }

    abstract fun dao(): DownloadDao
}
