package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.engine.MediaExtractor
import com.example.data.local.DownloadRepository
import com.example.data.local.MediaStoreRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.VeloDatabase
import com.example.updater.AutoUpdater
import com.example.util.FormatUtils
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class EngineUpdateResult { UPDATED, UP_TO_DATE, FAILED }

class VeloApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ytdlMutex = Mutex()
    private val ffmpegMutex = Mutex()
    private val engineUpdateMutex = Mutex()

    lateinit var database: VeloDatabase
        private set
    lateinit var downloadRepository: DownloadRepository
        private set
    lateinit var preferencesRepository: PreferencesRepository
        private set
    lateinit var mediaStoreRepository: MediaStoreRepository
        private set
    lateinit var mediaExtractor: MediaExtractor
        private set
    lateinit var autoUpdater: AutoUpdater
        private set

    private val _isEngineReady = MutableStateFlow(false)
    val isEngineReady: StateFlow<Boolean> = _isEngineReady.asStateFlow()

    private val _isFfmpegReady = MutableStateFlow(false)
    val isFfmpegReady: StateFlow<Boolean> = _isFfmpegReady.asStateFlow()

    private val _engineVersion = MutableStateFlow<String?>(null)
    val engineVersion: StateFlow<String?> = _engineVersion.asStateFlow()

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        database = VeloDatabase.getInstance(this)
        downloadRepository = DownloadRepository(database.downloadDao())
        preferencesRepository = PreferencesRepository(this)
        mediaStoreRepository = MediaStoreRepository(this)
        mediaExtractor = MediaExtractor()
        autoUpdater = AutoUpdater(this)

        createNotificationChannels()

        appScope.launch {
            autoUpdater.cleanupOldApks()
            val ytdlOk = ensureYtDlpReady()
            if (ytdlOk) {
                // Warm up FFmpeg in parallel without blocking quick link parsing
                appScope.launch { ensureFfmpegReady() }
                // Wait briefly so immediate user link fetches don't compete with engine update
                kotlinx.coroutines.delay(5_000L)
                if (FormatUtils.isNetworkConnected(this@VeloApp)) {
                    updateYtDlpEngine(force = false, preferNightly = false)
                }
            }
        }
    }

    suspend fun ensureYtDlpReady(): Boolean {
        if (_isEngineReady.value) return true
        return ytdlMutex.withLock {
            if (_isEngineReady.value) return@withLock true
            val ok = runCatching {
                YoutubeDL.getInstance().init(this)
                true
            }.getOrDefault(false)
            _isEngineReady.value = ok
            if (ok) refreshEngineVersion()
            ok
        }
    }

    suspend fun ensureEngineInitialized(): Boolean {
        val ytdlOk = ensureYtDlpReady()
        if (ytdlOk && !_isFfmpegReady.value) {
            ensureFfmpegReady()
        }
        return ytdlOk
    }

    suspend fun ensureFfmpegReady(): Boolean {
        if (_isFfmpegReady.value) return true
        if (!ensureYtDlpReady()) return false
        return ffmpegMutex.withLock {
            if (_isFfmpegReady.value) return@withLock true
            val ffmpegOk = runCatching {
                FFmpeg.getInstance().init(this)
                true
            }.getOrDefault(false)
            _isFfmpegReady.value = ffmpegOk
            ffmpegOk
        }
    }

    suspend fun updateYtDlpEngine(
        force: Boolean = false,
        preferNightly: Boolean = false
    ): EngineUpdateResult = engineUpdateMutex.withLock {
        if (!FormatUtils.isNetworkConnected(this)) return@withLock EngineUpdateResult.FAILED
        if (!ensureYtDlpReady()) return@withLock EngineUpdateResult.FAILED

        val now = System.currentTimeMillis()
        val lastCheck = runCatching { preferencesRepository.getLastYtDlpUpdateMs() }.getOrDefault(0L)
        if (!force && (now - lastCheck) < AUTO_UPDATE_INTERVAL_MS) {
            return@withLock EngineUpdateResult.UP_TO_DATE
        }

        _isUpdatingEngine.value = true
        return@withLock try {
            val primaryChannel = if (preferNightly) {
                YoutubeDL.UpdateChannel._NIGHTLY
            } else {
                YoutubeDL.UpdateChannel._STABLE
            }
            val primaryStatus = runCatching {
                YoutubeDL.getInstance().updateYoutubeDL(this, primaryChannel)
            }.getOrNull()

            val finalStatus = if (primaryStatus == null && !preferNightly) {
                runCatching {
                    YoutubeDL.getInstance().updateYoutubeDL(this, YoutubeDL.UpdateChannel._NIGHTLY)
                }.getOrNull()
            } else {
                primaryStatus
            }

            if (finalStatus != null) {
                runCatching { preferencesRepository.setLastYtDlpUpdateMs(now) }
                refreshEngineVersion()
                when (finalStatus) {
                    YoutubeDL.UpdateStatus.DONE -> EngineUpdateResult.UPDATED
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> EngineUpdateResult.UP_TO_DATE
                }
            } else {
                EngineUpdateResult.FAILED
            }
        } finally {
            _isUpdatingEngine.value = false
        }
    }

    private fun refreshEngineVersion() {
        val ver = runCatching {
            YoutubeDL.getInstance().versionName(this)?.takeIf { it.isNotBlank() }
                ?: YoutubeDL.getInstance().version(this)?.takeIf { it.isNotBlank() }
        }.getOrNull()
        _engineVersion.value = ver
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

            val downloadsChannel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                getString(R.string.error_notification_channel_downloads),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.error_notification_channel_downloads_desc)
                setShowBadge(false)
            }

            val playbackChannel = NotificationChannel(
                CHANNEL_PLAYBACK,
                getString(R.string.notification_channel_playback),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_playback_desc)
                setShowBadge(false)
            }

            nm.createNotificationChannel(downloadsChannel)
            nm.createNotificationChannel(playbackChannel)
        }
    }

    companion object {
        const val CHANNEL_DOWNLOADS = "velo_downloads"
        const val CHANNEL_PLAYBACK = "velo_playback"
        private const val AUTO_UPDATE_INTERVAL_MS = 12L * 60L * 60L * 1000L
    }
}
