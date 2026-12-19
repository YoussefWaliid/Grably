package com.example.data.local

import kotlinx.coroutines.flow.Flow

class DownloadRepository(private val dao: DownloadDao) {
    val allDownloads: Flow<List<DownloadEntity>> = dao.observeAll()

    suspend fun getById(id: Long): DownloadEntity? = dao.getById(id)

    suspend fun getNextPending(): DownloadEntity? = dao.getNextPending()

    suspend fun enqueue(entity: DownloadEntity): Long = dao.insert(entity)

    suspend fun update(entity: DownloadEntity) = dao.update(entity)

    suspend fun updateProgress(
        id: Long,
        status: String,
        progress: Int,
        speed: String,
        eta: String
    ) = dao.updateProgress(id, status, progress, speed, eta)

    suspend fun updateStatus(id: Long, status: String, errorCode: String? = null) =
        dao.updateStatus(id, status, errorCode)

    suspend fun markCompleted(
        id: Long,
        savedUri: String,
        savedFolder: String,
        fileSizeBytes: Long
    ) = dao.markCompleted(id, savedUri, savedFolder, fileSizeBytes)

    suspend fun recoverStaleDownloads() = dao.recoverStaleDownloads()

    suspend fun resetForRetry(id: Long) = dao.resetForRetry(id)

    suspend fun countPending(): Int = dao.countPending()

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearCompleted() = dao.clearCompleted()
}
