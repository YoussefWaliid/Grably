package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'DOWNLOADING') ORDER BY createdAt ASC LIMIT 1")
    suspend fun getNextPending(): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query(
        "UPDATE downloads SET status = :status, progressPercent = :progress, speedText = :speed, etaText = :eta, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateProgress(
        id: Long,
        status: String,
        progress: Int,
        speed: String,
        eta: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE downloads SET status = :status, errorCode = :errorCode, speedText = '', etaText = '', updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateStatus(
        id: Long,
        status: String,
        errorCode: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE downloads SET status = 'COMPLETED', progressPercent = 100, speedText = '', etaText = '', savedUri = :savedUri, savedFolder = :savedFolder, fileSizeBytes = :fileSizeBytes, tempFilePath = NULL, errorCode = NULL, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun markCompleted(
        id: Long,
        savedUri: String,
        savedFolder: String,
        fileSizeBytes: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET status = 'QUEUED', speedText = '', etaText = '', errorCode = NULL, updatedAt = :updatedAt WHERE status IN ('DOWNLOADING', 'PROCESSING')")
    suspend fun recoverStaleDownloads(updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE downloads SET status = 'QUEUED', progressPercent = 0, speedText = '', etaText = '', errorCode = NULL, retryCount = 0, updatedAt = :updatedAt WHERE id = :id")
    suspend fun resetForRetry(id: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM downloads WHERE status IN ('QUEUED', 'DOWNLOADING', 'PROCESSING')")
    suspend fun countPending(): Int

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads WHERE status IN ('COMPLETED', 'CANCELLED')")
    suspend fun clearCompleted()
}
