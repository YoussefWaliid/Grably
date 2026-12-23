package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable

enum class MediaKind {
    VIDEO,
    AUDIO
}

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PROCESSING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class AppThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class AppBackgroundMode {
    AURORA,
    LIGHT,
    PURE_BLACK
}

enum class LibrarySortMode {
    NEWEST,
    NAME,
    SIZE
}

enum class DownloadsFilter {
    ALL,
    ACTIVE,
    COMPLETED
}

enum class AspectRatioMode {
    FIT,
    FILL,
    ZOOM
}

@Keep
@Immutable
data class ResolvedStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val ext: String = "",
    val contentLength: Long = 0L,
    val isHls: Boolean = false
)

@Keep
@Immutable
data class ResolvedFormatStreams(
    val video: ResolvedStream? = null,
    val audio: ResolvedStream? = null,
    val isProgressive: Boolean = false
)

@Keep
@Immutable
data class MediaFormatOption(
    val id: String,
    val label: String,
    val subLabel: String,
    val kind: MediaKind,
    val container: String,
    val qualityHeight: Int? = null,
    val audioBitrateKbps: Int? = null,
    val estimatedBytes: Long? = null,
    val formatSelector: String,
    val isRecommended: Boolean = false,
    val resolvedStreams: ResolvedFormatStreams? = null
)

@Keep
@Immutable
data class MediaInfo(
    val url: String,
    val title: String,
    val channel: String,
    val durationSeconds: Long,
    val thumbnailUrl: String?,
    val videoFormats: List<MediaFormatOption>,
    val audioFormats: List<MediaFormatOption>,
    val isLoadingDetails: Boolean = false
)

@Immutable
data class LocalMediaItem(
    val id: Long,
    val contentUri: String,
    val title: String,
    val displayName: String,
    val kind: MediaKind,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateAddedSec: Long,
    val relativeFolder: String,
    val thumbnailUri: String? = null
)

@Immutable
data class AppPreferences(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val backgroundMode: AppBackgroundMode = AppBackgroundMode.AURORA,
    val accentColorId: Int = 0,
    val dynamicColor: Boolean = false,
    val defaultKind: MediaKind = MediaKind.VIDEO,
    val preferredVideoHeight: Int = 720,
    val preferredAudioFormat: String = "mp3",
    val preferredAudioBitrate: Int = 192,
    val parallelConnections: Int = 6,
    val wifiOnly: Boolean = false,
    val clipboardAutoDetect: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val playbackSpeed: Float = 1.0f
)

sealed interface ParseUiState {
    data object Idle : ParseUiState
    data class Loading(
        val url: String = "",
        val previewTitle: String? = null,
        val previewChannel: String? = null,
        val previewThumbnail: String? = null
    ) : ParseUiState
    data class Ready(val info: MediaInfo) : ParseUiState
    data class Error(val messageResId: Int, val detail: String? = null) : ParseUiState
}

@Keep
@Immutable
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int?,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val fileName: String,
    val patchDownloadUrl: String? = null,
    val patchSizeBytes: Long = 0L,
    val patchFromVersionCode: Int? = null
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object Unavailable : UpdateState
    data class Available(val info: UpdateInfo, val willUseDeltaPatch: Boolean = false) : UpdateState
    data class Downloading(
        val info: UpdateInfo,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val isDeltaPatch: Boolean = false,
        val isApplyingPatch: Boolean = false
    ) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val apkPath: String) : UpdateState
    data class Error(val messageResId: Int, val isDownloadError: Boolean = false, val info: UpdateInfo? = null) : UpdateState
}
