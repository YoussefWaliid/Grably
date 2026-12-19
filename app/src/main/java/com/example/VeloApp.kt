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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

enum class EngineUpdateResult { UPDATED, UP_TO_DATE, FAILED }

class VeloApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initStarted = AtomicBoolean(false)
    @Volatile
    private var ytdlInitDeferred = CompletableDeferred<Boolean>()
    @Volatile
    private var ffmpegInitDeferred = CompletableDeferred<Boolean>()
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

        // Initialize YoutubeDL then FFmpeg sequentially on one background coroutine to avoid unzip/mkdir races
        startEngineInitOnce()

        appScope.launch {
            autoUpdater.cleanupOldApks()
            val ytdlOk = ytdlInitDeferred.await()
            if (ytdlOk) {
                kotlinx.coroutines.delay(5_000L)
                if (FormatUtils.isNetworkConnected(this@VeloApp)) {
                    updateYtDlpEngine(force = false, preferNightly = false)
                }
            }
        }
    }

    private fun startEngineInitOnce() {
        if (!initStarted.compareAndSet(false, true)) return
        val ctx = applicationContext
        val localYtdl = ytdlInitDeferred
        val localFfmpeg = ffmpegInitDeferred
        appScope.launch {
            val ytdlOk = runCatching {
                YoutubeDL.getInstance().init(ctx)
                true
            }.getOrDefault(false)
            _isEngineReady.value = ytdlOk
            if (ytdlOk) refreshEngineVersion()
            localYtdl.complete(ytdlOk)

            val ffmpegOk = if (ytdlOk) {
                runCatching {
                    FFmpeg.getInstance().init(ctx)
                    true
                }.getOrDefault(false)
            } else {
                false
            }
            _isFfmpegReady.value = ffmpegOk
            localFfmpeg.complete(ffmpegOk)
        }
    }

    suspend fun ensureYtDlpReady(): Boolean {
        startEngineInitOnce()
        val first = ytdlInitDeferred.await()
        if (first) return true
        // Allow one safe recovery attempt if first init failed transiently
        if (!_isEngineReady.value) {
            val retryOk = runCatching {
                YoutubeDL.getInstance().init(applicationContext)
                true
            }.getOrDefault(false)
            _isEngineReady.value = retryOk
            if (retryOk) {
                refreshEngineVersion()
                ytdlInitDeferred = CompletableDeferred(true)
                if (!_isFfmpegReady.value) {
                    val ffmpegOk = runCatching {
                        FFmpeg.getInstance().init(applicationContext)
                        true
                    }.getOrDefault(false)
                    _isFfmpegReady.value = ffmpegOk
                    ffmpegInitDeferred = CompletableDeferred(ffmpegOk)
                }
            }
            return retryOk
        }
        return false
    }

    suspend fun ensureEngineInitialized(): Boolean {
        val ytdlOk = ensureYtDlpReady()
        ensureFfmpegReady()
        return ytdlOk
    }

    suspend fun ensureFfmpegReady(): Boolean {
        startEngineInitOnce()
        return ffmpegInitDeferred.await()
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
