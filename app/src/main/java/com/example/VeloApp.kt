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

class VeloApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engineMutex = Mutex()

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
            ensureEngineInitialized()
        }
    }

    suspend fun ensureEngineInitialized(): Boolean {
        if (_isEngineReady.value) return true
        return engineMutex.withLock {
            if (_isEngineReady.value) return@withLock true
            val ok = runCatching {
                YoutubeDL.getInstance().init(this)
                runCatching { FFmpeg.getInstance().init(this) }
                true
            }.getOrDefault(false)
            _isEngineReady.value = ok
            ok
        }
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
    }
}
