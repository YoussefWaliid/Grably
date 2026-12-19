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
import java.util.Locale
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
    @Volatile
    private var attemptedNightlyUpdate = false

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
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
            }
        }
    }

    private suspend fun executeWithRetry(task: DownloadEntity) {
        val isYouTube = FormatUtils.isYouTubeUrl(task.url)
        val maxAttempts = 4
        var attempt = task.retryCount.coerceIn(0, maxAttempts - 1)
        var lastErrorCode = "error_download_failed"

        while (attempt < maxAttempts) {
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
                if (attempt < maxAttempts - 1) {
                    attempt++
                    delay(1800L * attempt)
                    continue
                }
                app.downloadRepository.updateStatus(
                    task.id,
                    DownloadStatus.FAILED.name,
                    lastErrorCode
                )
                return
            }

            val ready = app.ensureYtDlpReady()
            if (!ready) {
                app.downloadRepository.updateStatus(
                    task.id,
                    DownloadStatus.FAILED.name,
                    "error_engine_unavailable"
                )
                return
            }

            // Initialize FFmpeg only when the task needs transcoding or video+audio merging
            val needsFfmpeg = (task.mediaKind == MediaKind.AUDIO && attempt <= 1) ||
                (task.mediaKind == MediaKind.VIDEO && (attempt == 0 || attempt == 2))
            val ffmpegReady = if (needsFfmpeg) app.ensureFfmpegReady() else app.isFfmpegReady.value
            val result = runSingleDownload(
                task = task,
                attempt = attempt,
                isYouTube = isYouTube,
                ffmpegReady = ffmpegReady
            )

            when (result) {
                Outcome.Completed, Outcome.Interrupted -> return
                is Outcome.Failed -> {
                    lastErrorCode = result.errorCode
                    // Don't waste retries on permanent errors like private/unavailable video
                    if (lastErrorCode == "error_video_unavailable" ||
                        lastErrorCode == "error_insufficient_storage" ||
                        lastErrorCode == "error_save_failed"
                    ) {
                        app.downloadRepository.updateStatus(
                            task.id,
                            DownloadStatus.FAILED.name,
                            lastErrorCode
                        )
                        return
                    }

                    attempt++
                    if (attempt < maxAttempts && !pausedOrCancelledIds.contains(task.id)) {
                        cleanupTempDir(task.id)

                        // If YouTube failed on first attempt, auto-update yt-dlp to latest nightly before retrying!
                        if (isYouTube && attempt == 1 && !attemptedNightlyUpdate) {
                            attemptedNightlyUpdate = true
                            app.downloadRepository.updateProgress(
                                id = task.id,
                                status = DownloadStatus.PROCESSING.name,
                                progress = 0,
                                speed = getString(R.string.status_updating_engine),
                                eta = ""
                            )
                            app.updateYtDlpEngine(force = true, preferNightly = true)
                        } else {
                            app.downloadRepository.updateProgress(
                                id = task.id,
                                status = DownloadStatus.DOWNLOADING.name,
                                progress = 0,
                                speed = getString(R.string.status_retrying),
                                eta = ""
                            )
                            delay(900L * attempt)
                        }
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
        }
    }

    private sealed class Outcome {
        data object Completed : Outcome()
        data object Interrupted : Outcome()
        data class Failed(val errorCode: String) : Outcome()
    }

    private suspend fun runSingleDownload(
        task: DownloadEntity,
        attempt: Int,
        isYouTube: Boolean,
        ffmpegReady: Boolean
    ): Outcome {
        val taskDir = File(cacheDir, "downloads/task_${task.id}").apply { mkdirs() }
        // Pure ASCII temp filename avoids Unicode/emoji/quote issues inside yt-dlp & ffmpeg on Android.
        val outputTemplate = File(taskDir, "velo_${task.id}.%(ext)s").absolutePath
        val processId = "velo_dl_${task.id}_a$attempt"
        activeProcessIds[task.id] = processId

        val startProgress = if (attempt == 0) task.progressPercent.coerceIn(0, 99) else 0
        val initialStatusText = if (startProgress <= 0) getString(R.string.status_connecting) else ""
        app.downloadRepository.updateProgress(
            id = task.id,
            status = DownloadStatus.DOWNLOADING.name,
            progress = startProgress,
            speed = initialStatusText,
            eta = ""
        )
        runCatching {
            notificationManager.notify(
                NOTIFICATION_ID,
                buildProgressNotification(task, startProgress, "", "")
            )
        }

        var lastEmitTime = 0L
        var lastKnownPercent = startProgress
        var enteredProcessing = false
        val capturedError = StringBuilder()

        return try {
            val request = buildDownloadRequest(
                task = task,
                outputTemplate = outputTemplate,
                attempt = attempt,
                isYouTube = isYouTube,
                ffmpegReady = ffmpegReady
            )

            // redirectErrorStream = true ensures yt-dlp stderr lines (ERROR:/warnings) reach our diagnostic buffer
            val response = YoutubeDL.getInstance().execute(request, processId, true) { progress, etaInSeconds, line ->
                if (pausedOrCancelledIds.contains(task.id)) return@execute
                val safeLine = line.orEmpty()
                if (safeLine.contains("ERROR:", ignoreCase = true) ||
                    safeLine.contains("Sign in to confirm", ignoreCase = true) ||
                    safeLine.contains("403", ignoreCase = true) ||
                    safeLine.contains("not available", ignoreCase = true) ||
                    safeLine.contains("ffmpeg", ignoreCase = true)
                ) {
                    if (capturedError.length < 600) {
                        capturedError.append(safeLine).append('\n')
                    }
                }

                if (!enteredProcessing && isPostProcessingLine(safeLine)) {
                    enteredProcessing = true
                    serviceScope.launch {
                        app.downloadRepository.updateProgress(
                            id = task.id,
                            status = DownloadStatus.PROCESSING.name,
                            progress = maxOf(lastKnownPercent, 95),
                            speed = getString(R.string.status_converting),
                            eta = ""
                        )
                    }
                    runCatching {
                        notificationManager.notify(
                            NOTIFICATION_ID,
                            buildProgressNotification(task, maxOf(lastKnownPercent, 95), getString(R.string.status_converting), "")
                        )
                    }
                    return@execute
                }

                val parsedFromLine = parsePercentFromLine(safeLine)
                val speed = parseSpeed(safeLine)
                val hasProgressSignal = progress >= 0f || parsedFromLine != null || speed.isNotBlank()
                if (!hasProgressSignal) return@execute

                val now = System.currentTimeMillis()
                if (now - lastEmitTime < 350L && progress < 100f && lastEmitTime > 0L) return@execute
                lastEmitTime = now

                val rawPct = when {
                    progress >= 0f -> progress.toInt()
                    parsedFromLine != null -> parsedFromLine
                    else -> lastKnownPercent
                }.coerceIn(0, 99)
                lastKnownPercent = maxOf(lastKnownPercent, rawPct)

                val eta = if (etaInSeconds > 0L) FormatUtils.formatDurationSeconds(etaInSeconds) else ""
                serviceScope.launch {
                    app.downloadRepository.updateProgress(
                        id = task.id,
                        status = DownloadStatus.DOWNLOADING.name,
                        progress = lastKnownPercent,
                        speed = speed,
                        eta = eta
                    )
                }
                runCatching {
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        buildProgressNotification(task, lastKnownPercent, speed, eta)
                    )
                }
            }

            if (pausedOrCancelledIds.contains(task.id)) {
                return Outcome.Interrupted
            }

            val errDiag = (capturedError.toString() + "\n" + response.err.orEmpty() + "\n" + response.out.orEmpty()).trim()

            app.downloadRepository.updateProgress(
                id = task.id,
                status = DownloadStatus.PROCESSING.name,
                progress = 100,
                speed = "",
                eta = ""
            )

            val outputFile = findDownloadedFile(taskDir, task.mediaKind, task.container)
                ?: return Outcome.Failed(classifyError(errDiag, defaultCode = "error_download_failed"))

            val finalExt = outputFile.extension.lowercase(Locale.ROOT).ifBlank {
                if (task.mediaKind == MediaKind.AUDIO) "m4a" else "mp4"
            }

            val saved = app.mediaStoreRepository.saveToMediaStore(
                sourceFile = outputFile,
                title = task.title,
                kind = task.mediaKind,
                extension = finalExt
            ) ?: return Outcome.Failed("error_save_failed")

            app.downloadRepository.markCompleted(
                id = task.id,
                savedUri = saved.contentUri,
                savedFolder = saved.folderDisplay,
                fileSizeBytes = saved.sizeBytes
            )
            cleanupTempDir(task.id)
            showCompletionNotification(task.title)
            Outcome.Completed
        } catch (t: Throwable) {
            if (pausedOrCancelledIds.contains(task.id)) {
                Outcome.Interrupted
            } else {
                val combined = (capturedError.toString() + "\n" + t.message.orEmpty()).trim()
                Outcome.Failed(classifyError(combined, defaultCode = "error_download_failed"))
            }
        } finally {
            activeProcessIds.remove(task.id)
        }
    }

    private fun buildDownloadRequest(
        task: DownloadEntity,
        outputTemplate: String,
        attempt: Int,
        isYouTube: Boolean,
        ffmpegReady: Boolean
    ): YoutubeDLRequest {
        val targetContainer = task.container.lowercase(Locale.ROOT).ifBlank {
            if (task.mediaKind == MediaKind.AUDIO) "mp3" else "mp4"
        }

        return YoutubeDLRequest(task.url).apply {
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--no-check-certificates")
            addOption("--no-mtime")
            addOption("--newline")
            addOption("--continue")
            addOption("--socket-timeout", "12")
            addOption("--retries", "3")
            addOption("--fragment-retries", "3")
            addOption("--file-access-retries", "2")
            addOption("--concurrent-fragments", "4")
            addOption("--http-chunk-size", "10M")
            addOption("--buffer-size", "16K")
            addOption("-o", outputTemplate)

            // Flush player/signature cache only on later retries so quick fallbacks stay fast
            if (attempt >= 2) {
                addOption("--rm-cache-dir")
            }

            // Rotate resilient YouTube player clients across attempts (no blind --force-ipv4)
            if (isYouTube) {
                when (attempt) {
                    0 -> addOption("--extractor-args", "youtube:skip=translated_subs")
                    1 -> addOption("--extractor-args", "youtube:player_client=ios,mweb,android_vr;skip=translated_subs")
                    2 -> addOption("--extractor-args", "youtube:player_client=tv,web_safari,android;skip=translated_subs")
                    else -> addOption("--extractor-args", "youtube:player_client=android_vr,ios;skip=translated_subs")
                }
            }

            if (task.mediaKind == MediaKind.AUDIO) {
                when {
                    // Attempt 0 for M4A: prefer native m4a stream directly to skip slow re-encoding
                    attempt == 0 && targetContainer == "m4a" -> {
                        if (ffmpegReady) {
                            addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                            addOption("-x")
                            addOption("--audio-format", "m4a")
                        } else {
                            addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                        }
                    }
                    // Attempt 0 with FFmpeg: extract & encode requested container & bitrate
                    attempt == 0 && ffmpegReady -> {
                        addOption("-x")
                        addOption("--audio-format", targetContainer)
                        val kbps = task.audioBitrateKbps ?: 192
                        addOption("--audio-quality", "${kbps}K")
                        addOption("-f", "bestaudio/best")
                    }
                    // Attempt 1 with FFmpeg: m4a extraction (avoids libmp3lame issues)
                    attempt == 1 && ffmpegReady -> {
                        addOption("-x")
                        addOption("--audio-format", "m4a")
                        addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                    }
                    // Attempt 2 & 3: direct audio stream with ZERO FFmpeg transcoding
                    else -> {
                        addOption("-f", "bestaudio[ext=m4a]/bestaudio/best[acodec!=none]/best")
                    }
                }
            } else {
                val heightMatch = HEIGHT_PATTERN.matcher(task.formatLabel)
                val h = if (heightMatch.find()) heightMatch.group(1)?.toIntOrNull() else null
                when (attempt) {
                    0 -> {
                        if (ffmpegReady) {
                            addOption("-f", task.formatSelector)
                            addOption("--merge-output-format", "mp4")
                        } else {
                            addOption("-f", "best[ext=mp4]/best")
                        }
                    }
                    1 -> {
                        // Prefer single progressive/combined stream first to avoid split-DASH 403s
                        val selector = if (h != null && h > 0) {
                            "best[height<=$h][ext=mp4]/best[height<=$h]/best[ext=mp4]/best"
                        } else {
                            "best[ext=mp4]/best"
                        }
                        addOption("-f", selector)
                    }
                    2 -> {
                        if (ffmpegReady) {
                            addOption("-f", "bestvideo+bestaudio/best")
                            addOption("--merge-output-format", "mp4")
                        } else {
                            addOption("-f", "best")
                        }
                    }
                    else -> {
                        addOption("-f", "best")
                    }
                }
            }
        }
    }

    private fun findDownloadedFile(taskDir: File, kind: MediaKind, preferredExt: String): File? {
        val ignoredExtensions = setOf("part", "ytdl", "tmp", "temp", "webp", "jpg", "jpeg", "png", "json")
        val candidates = taskDir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    file.length() > 0L &&
                    file.extension.lowercase(Locale.ROOT) !in ignoredExtensions &&
                    !file.name.endsWith(".part", ignoreCase = true) &&
                    !file.name.endsWith(".ytdl", ignoreCase = true)
            }
            .orEmpty()

        if (candidates.isEmpty()) return null
        val pref = preferredExt.lowercase(Locale.ROOT)
        candidates.firstOrNull { it.extension.lowercase(Locale.ROOT) == pref }?.let { return it }
        if (kind == MediaKind.AUDIO) {
            candidates.firstOrNull {
                it.extension.lowercase(Locale.ROOT) in setOf("mp3", "m4a", "opus", "ogg", "aac", "webm")
            }?.let { return it }
        }
        return candidates.maxByOrNull { it.length() }
    }

    private fun isPostProcessingLine(line: String): Boolean {
        return line.contains("[ExtractAudio]", ignoreCase = true) ||
            line.contains("[Merger]", ignoreCase = true) ||
            line.contains("[Fixup", ignoreCase = true) ||
            line.contains("[ffmpeg]", ignoreCase = true) ||
            line.contains("Merging formats", ignoreCase = true) ||
            (line.contains("Destination:", ignoreCase = true) && line.contains(".mp3", ignoreCase = true))
    }

    private fun classifyError(raw: String, defaultCode: String): String {
        val lower = raw.lowercase(Locale.ROOT)
        return when {
            lower.contains("sign in to confirm") || lower.contains("not a bot") ||
                lower.contains("cookies-from-browser") -> "error_bot_check"
            lower.contains("private video") || lower.contains("video unavailable") ||
                lower.contains("has been removed") || lower.contains("members-only") ->
                "error_video_unavailable"
            lower.contains("age-restricted") || lower.contains("confirm your age") ->
                "error_age_restricted"
            lower.contains("ffmpeg") || lower.contains("ffprobe") || lower.contains("postprocessing") ||
                lower.contains("audio conversion failed") -> "error_ffmpeg_unavailable"
            lower.contains("403") || lower.contains("forbidden") -> "error_http_forbidden"
            lower.contains("requested format is not available") || lower.contains("no video formats found") ->
                "error_format_unavailable"
            lower.contains("timed out") || lower.contains("timeout") || lower.contains("connection reset") ||
                lower.contains("temporary failure") -> "error_network_timeout"
            lower.contains("no space left") || lower.contains("enospc") -> "error_insufficient_storage"
            else -> {
                val clean = FormatUtils.cleanErrorMessage(raw)
                if (clean.length >= 6) "raw:$clean" else defaultCode
            }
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

    private fun parsePercentFromLine(line: String): Int? {
        val matcher = PERCENT_PATTERN.matcher(line)
        return if (matcher.find()) {
            matcher.group(1)?.toFloatOrNull()?.toInt()?.coerceIn(0, 99)
        } else {
            null
        }
    }

    private fun promoteToForeground(notification: Notification) {
        runCatching {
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
            .setSmallIcon(R.drawable.ic_stat_velo)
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
            .setSmallIcon(R.drawable.ic_stat_velo)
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
        private val PERCENT_PATTERN = Pattern.compile("\\[download\\]\\s+([0-9.]+)%")
        private val HEIGHT_PATTERN = Pattern.compile("(\\d{3,4})p")

        fun startQueue(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_QUEUE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.startForegroundService(intent) }
                    .onFailure { runCatching { context.startService(intent) } }
            } else {
                runCatching { context.startService(intent) }
            }
        }

        fun pause(context: Context, id: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_DOWNLOAD_ID, id)
            }
            runCatching { context.startService(intent) }
        }

        fun resume(context: Context, id: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_DOWNLOAD_ID, id)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.startForegroundService(intent) }
                    .onFailure { runCatching { context.startService(intent) } }
            } else {
                runCatching { context.startService(intent) }
            }
        }

        fun cancel(context: Context, id: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_DOWNLOAD_ID, id)
            }
            runCatching { context.startService(intent) }
        }
    }
}
