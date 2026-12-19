package com.example.data.engine

import android.os.SystemClock
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.ResolvedStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

sealed interface StreamDownloadResult {
    data class Success(val totalBytes: Long) : StreamDownloadResult
    data class Expired(val httpCode: Int) : StreamDownloadResult
    data object Cancelled : StreamDownloadResult
    data class Failed(val reason: String) : StreamDownloadResult
}

data class StreamProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val etaSeconds: Long
) {
    val percent: Int
        get() = if (totalBytes > 0L) {
            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
        } else {
            0
        }
}

/**
 * Native OkHttp streaming downloader that bypasses Python/yt-dlp completely
 * when direct stream URLs are already cached from Stage 2 extraction.
 */
object NativeStreamDownloader {
    private const val TAG = "VeloPerf"
    private const val BUFFER_SIZE = 64 * 1024
    private const val PROGRESS_EMIT_INTERVAL_MS = 250L

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val activeCalls = ConcurrentHashMap<String, MutableList<Call>>()

    fun cancel(processKey: String) {
        activeCalls.remove(processKey)?.forEach { call ->
            runCatching { call.cancel() }
        }
    }

    private fun registerCall(processKey: String, call: Call) {
        val list = activeCalls.getOrPut(processKey) { java.util.Collections.synchronizedList(mutableListOf()) }
        list.add(call)
    }

    private fun unregisterCall(processKey: String, call: Call) {
        activeCalls[processKey]?.remove(call)
    }

    suspend fun downloadToFile(
        processKey: String,
        stream: ResolvedStream,
        destFile: File,
        isCancelled: () -> Boolean,
        onFirstByte: (ttfbMs: Long) -> Unit = {},
        onProgress: (StreamProgress) -> Unit = {}
    ): StreamDownloadResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val reqBuilder = Request.Builder().url(stream.url)
        var hasUserAgent = false
        for ((k, v) in stream.headers) {
            if (k.equals("Accept-Encoding", ignoreCase = true)) continue
            if (k.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
            runCatching { reqBuilder.header(k, v) }
        }
        if (!hasUserAgent) {
            reqBuilder.header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
        }

        val call = client.newCall(reqBuilder.build())
        registerCall(processKey, call)
        try {
            if (isCancelled()) return@withContext StreamDownloadResult.Cancelled
            call.execute().use { response ->
                val code = response.code
                if (code == 403 || code == 410 || code == 404) {
                    return@withContext StreamDownloadResult.Expired(code)
                }
                if (!response.isSuccessful) {
                    return@withContext StreamDownloadResult.Failed("HTTP $code")
                }

                val body = response.body ?: return@withContext StreamDownloadResult.Failed("Empty body")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: stream.contentLength
                destFile.parentFile?.mkdirs()

                val buffer = ByteArray(BUFFER_SIZE)
                var downloaded = 0L
                var firstByteReported = false
                var lastEmitMs = 0L
                val streamStartMs = SystemClock.elapsedRealtime()

                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        while (true) {
                            if (isCancelled()) return@withContext StreamDownloadResult.Cancelled
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = SystemClock.elapsedRealtime()
                            if (!firstByteReported) {
                                firstByteReported = true
                                val ttfb = now - startMs
                                if (BuildConfig.DEBUG) {
                                    Log.d(TAG, "Download TTFB=${ttfb}ms (total=${totalBytes}B)")
                                }
                                onFirstByte(ttfb)
                            }

                            if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || lastEmitMs == 0L) {
                                lastEmitMs = now
                                val elapsedSec = ((now - streamStartMs).coerceAtLeast(1L)) / 1000.0
                                val speed = (downloaded / elapsedSec).toLong()
                                val eta = if (totalBytes > downloaded && speed > 0L) {
                                    (totalBytes - downloaded) / speed
                                } else {
                                    0L
                                }
                                onProgress(
                                    StreamProgress(
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        speedBytesPerSec = speed,
                                        etaSeconds = eta
                                    )
                                )
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L) {
                    return@withContext StreamDownloadResult.Failed("Zero bytes downloaded")
                }
                StreamDownloadResult.Success(downloaded)
            }
        } catch (t: Throwable) {
            if (isCancelled()) {
                StreamDownloadResult.Cancelled
            } else {
                StreamDownloadResult.Failed(t.message ?: "Network error")
            }
        } finally {
            unregisterCall(processKey, call)
        }
    }

    /**
     * Downloads adaptive video and audio streams concurrently via OkHttp with aggregated
     * real-time byte counter, speed, and ETA.
     */
    suspend fun downloadBothConcurrently(
        processKey: String,
        videoStream: ResolvedStream,
        audioStream: ResolvedStream,
        videoFile: File,
        audioFile: File,
        isCancelled: () -> Boolean,
        onFirstByte: (ttfbMs: Long) -> Unit = {},
        onProgress: (StreamProgress) -> Unit = {}
    ): StreamDownloadResult = coroutineScope {
        val aborted = AtomicBoolean(false)
        val firstByteSent = AtomicBoolean(false)
        val videoDone = AtomicLong(0L)
        val audioDone = AtomicLong(0L)
        val videoTotal = AtomicLong(videoStream.contentLength)
        val audioTotal = AtomicLong(audioStream.contentLength)
        val lastEmitMs = AtomicLong(0L)
        val startMs = SystemClock.elapsedRealtime()

        fun emitAggregate(force: Boolean = false) {
            val now = SystemClock.elapsedRealtime()
            val prev = lastEmitMs.get()
            if (!force && prev != 0L && now - prev < PROGRESS_EMIT_INTERVAL_MS) return
            if (!lastEmitMs.compareAndSet(prev, now) && !force) return

            val done = videoDone.get() + audioDone.get()
            val total = (videoTotal.get().coerceAtLeast(0L) + audioTotal.get().coerceAtLeast(0L))
            val elapsedSec = ((now - startMs).coerceAtLeast(1L)) / 1000.0
            val speed = (done / elapsedSec).toLong()
            val eta = if (total > done && speed > 0L) (total - done) / speed else 0L
            onProgress(
                StreamProgress(
                    downloadedBytes = done,
                    totalBytes = total,
                    speedBytesPerSec = speed,
                    etaSeconds = eta
                )
            )
        }

        val checkCancel = { isCancelled() || aborted.get() }

        val videoJob = async(Dispatchers.IO) {
            downloadToFile(
                processKey = processKey,
                stream = videoStream,
                destFile = videoFile,
                isCancelled = checkCancel,
                onFirstByte = { ttfb ->
                    if (firstByteSent.compareAndSet(false, true)) onFirstByte(ttfb)
                },
                onProgress = { p ->
                    videoDone.set(p.downloadedBytes)
                    if (p.totalBytes > 0L) videoTotal.set(p.totalBytes)
                    emitAggregate()
                }
            ).also { res ->
                if (res !is StreamDownloadResult.Success) {
                    aborted.set(true)
                    cancel(processKey)
                }
            }
        }

        val audioJob = async(Dispatchers.IO) {
            downloadToFile(
                processKey = processKey,
                stream = audioStream,
                destFile = audioFile,
                isCancelled = checkCancel,
                onFirstByte = { ttfb ->
                    if (firstByteSent.compareAndSet(false, true)) onFirstByte(ttfb)
                },
                onProgress = { p ->
                    audioDone.set(p.downloadedBytes)
                    if (p.totalBytes > 0L) audioTotal.set(p.totalBytes)
                    emitAggregate()
                }
            ).also { res ->
                if (res !is StreamDownloadResult.Success) {
                    aborted.set(true)
                    cancel(processKey)
                }
            }
        }

        val vRes = videoJob.await()
        val aRes = audioJob.await()
        activeCalls.remove(processKey)

        when {
            isCancelled() -> StreamDownloadResult.Cancelled
            vRes is StreamDownloadResult.Expired -> vRes
            aRes is StreamDownloadResult.Expired -> aRes
            vRes is StreamDownloadResult.Success && aRes is StreamDownloadResult.Success -> {
                emitAggregate(force = true)
                StreamDownloadResult.Success(vRes.totalBytes + aRes.totalBytes)
            }
            vRes is StreamDownloadResult.Failed -> vRes
            aRes is StreamDownloadResult.Failed -> aRes
            else -> StreamDownloadResult.Failed("Parallel download interrupted")
        }
    }
}
