package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.DownloadStatus
import com.example.data.model.MediaKind

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val channel: String,
    val thumbnailUrl: String? = null,
    val durationSeconds: Long = 0L,
    val kind: String = MediaKind.VIDEO.name,
    val formatLabel: String,
    val formatSelector: String,
    val container: String,
    val audioBitrateKbps: Int? = null,
    val status: String = DownloadStatus.QUEUED.name,
    val progressPercent: Int = 0,
    val speedText: String = "",
    val etaText: String = "",
    val fileSizeBytes: Long = 0L,
    val savedUri: String? = null,
    val savedFolder: String? = null,
    val tempFilePath: String? = null,
    val errorCode: String? = null,
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val mediaKind: MediaKind
        get() = runCatching { MediaKind.valueOf(kind) }.getOrDefault(MediaKind.VIDEO)

    val downloadStatus: DownloadStatus
        get() = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED)
}
