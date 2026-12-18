package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.VeloApp
import com.example.data.local.DownloadEntity
import com.example.data.model.DownloadStatus
import com.example.data.model.MediaKind
import com.example.util.FormatUtils
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern

class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isProcessingQueue = AtomicBoolean(false)
    private val activeProcessIds = ConcurrentHashMap<Long, String>()
    private val pausedOrCancelledIds = ConcurrentHashMap.newKeySet<Long>()
    @Volatile
    private var currentDownloadId: Long? = null

    private lateinit var app: VeloApp
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        app = application as VeloApp
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_QUEUE -> {
                promoteToForeground(buildIdleNotification())
                ensureQueueLoop()
            }
            ACTION_PAUSE -> {
                val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
                if (id > 0L) pauseDownload(id)
            }
            ACTION_RESUME -> {
                val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
                if (id > 0L) {
                    pausedOrCancelledIds.remove(id)
                    serviceScope.launch {
                        app.downloadRepository.updateStatus(id, DownloadStatus.QUEUED.name, null)
                        promoteToForeground(buildIdleNotification())
                        ensureQueueLoop()
                    }
                }
            }
            ACTION_CANCEL -> {
                val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
                if (id > 0L) cancelDownload(id)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        activeProcessIds.values.forEach { procId ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(procId) }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun pauseDownload(id: Long) {
        pausedOrCancelledIds.add(id)
        activeProcessIds[id]?.let { procId ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(procId) }
        }
        serviceScope.launch {
            app.downloadRepository.updateStatus(id, DownloadStatus.PAUSED.name, null)
        }
    }

    private fun cancelDownload(id: Long) {
        pausedOrCancelledIds.add(id)
        activeProcessIds[id]?.let { procId ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(procId) }
        }
        serviceScope.launch {
            app.downloadRepository.updateStatus(id, DownloadStatus.CANCELLED.name, null)
            cleanupTempDir(id)
        }
    }

    private fun ensureQueueLoop() {
        if (!isProcessingQueue.compareAndSet(false, true)) return
        serviceScope.launch {
            try {
                while (isActive) {
                    val next = app.downloadRepository.getNextPending() ?: break
                    pausedOrCancelledIds.remove(next.id)
                    currentDownloadId = next.id
                    executeWithRetry(next)
                    currentDownloadId = null
                }
            } finally {
                isProcessingQueue.set(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun executeWithRetry(task: DownloadEntity) {
        val maxRetries = 2
        var attempt = task.retryCount
        var lastErrorCode = "error_download_failed"

        while (attempt <= maxRetries) {
            if (pausedOrCancelledIds.contains(task.id)) return

            if (!FormatUtils.hasSufficientStorage(this)) {
                app.downloadRepository.updateStatus(
                    task.id,
                    DownloadStatus.FAILED.name,
                    "error_insufficient_storage"
                )
                return
            }

            if (!FormatUtils.isNetworkConnected(this)) {
                lastErrorCode = "error_no_internet"
                if (attempt < maxRetries) {
                    attempt++
                    delay(2000L * attempt)
                    continue
                }
                app.downloadRepository.updateStatus(
                    task.id,
                    DownloadStatus.FAILED.name,
                    lastErrorCode
                )
                return
            }

            val ready = app.ensureEngineInitialized()
            if (!ready) {
                app.downloadRepository.updateStatus(
                    task.id,
                    DownloadStatus.FAILED.name,
                    "error_engine_unavailable"
                )
                return
            }

            val outcome = runSingleDownload(task)
            if (outcome == Outcome.COMPLETED || outcome == Outcome.INTERRUPTED) return

            attempt++
            if (attempt <= maxRetries && !pausedOrCancelledIds.contains(task.id)) {
                app.downloadRepository.updateProgress(
                    id = task.id,
                    status = DownloadStatus.DOWNLOADING.name,
                    progress = task.progressPercent,
                    speed = getString(R.string.status_retrying),
                    eta = ""
                )
                delay(1800L * attempt)
            } else {
                app.downloadRepository.updateStatus(
                    task.id,
                    DownloadStatus.FAILED.name,
                    lastErrorCode
                )
                return
            }
        }
    }

    private enum class Outcome { COMPLETED, INTERRUPTED, FAILED }

    private suspend fun runSingleDownload(task: DownloadEntity): Outcome {
        val taskDir = File(cacheDir, "downloads/task_${task.id}").apply { mkdirs() }
        val safeName = FormatUtils.sanitizeFileName(task.title, 60)
        val outputTemplate = File(taskDir, "$safeName.%(ext)s").absolutePath
        val processId = "velo_dl_${task.id}"
        activeProcessIds[task.id] = processId

        app.downloadRepository.updateProgress(
            id = task.id,
            status = DownloadStatus.DOWNLOADING.name,
            progress = task.progressPercent.coerceIn(0, 99),
            speed = "",
            eta = ""
        )
        notificationManager.notify(
            NOTIFICATION_ID,
            buildProgressNotification(task, task.progressPercent, "", "")
        )

        var lastEmitTime = 0L
        return try {
            val request = YoutubeDLRequest(task.url).apply {
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--continue")
                addOption("--newline")
                addOption("-o", outputTemplate)
                if (task.mediaKind == MediaKind.AUDIO) {
                    addOption("-x")
                    addOption("--audio-format", task.container.lowercase())
                    val kbps = task.audioBitrateKbps ?: 192
                    addOption("--audio-quality", "${kbps}K")
                    addOption("-f", "bestaudio/best")
                } else {
                    addOption("-f", task.formatSelector)
                    addOption("--merge-output-format", "mp4")
                }
            }

            YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
                if (pausedOrCancelledIds.contains(task.id)) return@execute
                val now = System.currentTimeMillis()
                if (now - lastEmitTime < 450L && progress < 100f) return@execute
                lastEmitTime = now

                val pct = progress.toInt().coerceIn(0, 99)
                val speed = parseSpeed(line)
                val eta = if (etaInSeconds > 0L) FormatUtils.formatDurationSeconds(etaInSeconds) else ""
                serviceScope.launch {
                    app.downloadRepository.updateProgress(
                        id = task.id,
                        status = DownloadStatus.DOWNLOADING.name,
                        progress = pct,
                        speed = speed,
                        eta = eta
                    )
                }
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildProgressNotification(task, pct, speed, eta)
                )
            }

            if (pausedOrCancelledIds.contains(task.id)) {
                return Outcome.INTERRUPTED
            }

            app.downloadRepository.updateProgress(
                id = task.id,
                status = DownloadStatus.PROCESSING.name,
                progress = 100,
                speed = "",
                eta = ""
            )

            val outputFile = taskDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                ?.maxByOrNull { it.length() }
                ?: return Outcome.FAILED

            val saved = app.mediaStoreRepository.saveToMediaStore(
                sourceFile = outputFile,
                title = task.title,
                kind = task.mediaKind,
                extension = outputFile.extension.ifBlank { task.container }
            ) ?: return Outcome.FAILED

            app.downloadRepository.markCompleted(
                id = task.id,
                savedUri = saved.contentUri,
                savedFolder = saved.folderDisplay,
                fileSizeBytes = saved.sizeBytes
            )
            cleanupTempDir(task.id)
            showCompletionNotification(task.title)
            Outcome.COMPLETED
        } catch (_: Throwable) {
            if (pausedOrCancelledIds.contains(task.id)) {
                Outcome.INTERRUPTED
            } else {
                Outcome.FAILED
            }
        } finally {
            activeProcessIds.remove(task.id)
        }
    }

    private fun cleanupTempDir(id: Long) {
        runCatching {
            File(cacheDir, "downloads/task_$id").deleteRecursively()
        }
    }

    private fun parseSpeed(line: String?): String {
        if (line.isNullOrBlank()) return ""
        val matcher = SPEED_PATTERN.matcher(line)
        return if (matcher.find()) matcher.group(1).orEmpty() else ""
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildIdleNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, VeloApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_velo)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.status_downloading))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun buildProgressNotification(
        task: DownloadEntity,
        progress: Int,
        speed: String,
        eta: String
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_DOWNLOADS)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val pauseIntent = PendingIntent.getService(
            this,
            (task.id * 10 + 1).toInt(),
            Intent(this, DownloadService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_DOWNLOAD_ID, task.id)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cancelIntent = PendingIntent.getService(
            this,
            (task.id * 10 + 2).toInt(),
            Intent(this, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_DOWNLOAD_ID, task.id)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val subText = when {
            speed.isNotBlank() && eta.isNotBlank() ->
                getString(R.string.downloads_speed_eta, speed, eta)
            speed.isNotBlank() -> speed
            else -> "$progress%"
        }

        return NotificationCompat.Builder(this, VeloApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task.title)
            .setContentText(subText)
            .setProgress(100, progress, progress <= 0)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.action_pause), pauseIntent)
            .addAction(0, getString(R.string.action_cancel), cancelIntent)
            .build()
    }

    private fun showCompletionNotification(title: String) {
        val openIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_LIBRARY)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, VeloApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(getString(R.string.status_completed))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            notificationManager.notify((System.currentTimeMillis() and 0x7FFF).toInt(), notification)
        }
    }

    companion object {
        const val ACTION_START_QUEUE = "com.example.action.START_QUEUE"
        const val ACTION_PAUSE = "com.example.action.PAUSE"
        const val ACTION_RESUME = "com.example.action.RESUME"
        const val ACTION_CANCEL = "com.example.action.CANCEL"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
        private const val NOTIFICATION_ID = 4201
        private val SPEED_PATTERN = Pattern.compile("at\\s+([0-9.]+\\s*[KMGTP]?i?B/s)")

        fun startQueue(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_QUEUE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pause(context: Context, id: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_DOWNLOAD_ID, id)
            }
            context.startService(intent)
        }

        fun resume(context: Context, id: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_DOWNLOAD_ID, id)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancel(context: Context, id: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_DOWNLOAD_ID, id)
            }
            context.startService(intent)
        }
    }
}
