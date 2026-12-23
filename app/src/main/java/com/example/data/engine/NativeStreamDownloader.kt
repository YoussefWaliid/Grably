package com.example.data.engine

import android.os.SystemClock
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.ResolvedStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.SocketFactory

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
 * High-speed native OkHttp downloader with parallel byte-range chunking.
 * Bypasses YouTube's single-stream throttling (~30-60 KB/s) by splitting direct URLs
 * into concurrent 4-8 MB Range requests written directly to exact offsets via FileChannel.
 */
object NativeStreamDownloader {
    private const val TAG = "VeloPerf"
    private const val BUFFER_SIZE = 64 * 1024
    private const val PROGRESS_EMIT_INTERVAL_MS = 250L
    private const val MIN_CHUNKED_TOTAL_BYTES = 1_500_000L
    private const val SMALL_CHUNK_BYTES = 4L * 1024L * 1024L   // 4 MB chunks for <= 24 MB files
    private const val LARGE_CHUNK_BYTES = 8L * 1024L * 1024L   // 8 MB chunks (stays under YT ~9-10 MB throttle)
    private const val SINGLE_STREAM_CONCURRENCY = 6
    private const val DUAL_STREAM_CONCURRENCY = 4
    private const val MAX_CHUNK_RETRIES = 3

    private val defaultAndroidUa =
        "com.google.android.youtube/19.09.37 (Linux; U; Android 11) gzip"

    private val bufferedSocketFactory = object : SocketFactory() {
        private val delegate = getDefault()
        private fun tune(s: Socket): Socket {
            runCatching { s.receiveBufferSize = BUFFER_SIZE }
            runCatching { s.tcpNoDelay = true }
            return s
        }
        override fun createSocket(): Socket = tune(delegate.createSocket())
        override fun createSocket(host: String?, port: Int): Socket = tune(delegate.createSocket(host, port))
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            tune(delegate.createSocket(host, port, localHost, localPort))
        override fun createSocket(host: InetAddress?, port: Int): Socket = tune(delegate.createSocket(host, port))
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            tune(delegate.createSocket(address, port, localAddress, localPort))
    }

    private val dispatcher = Dispatcher().apply {
        maxRequests = 32
        maxRequestsPerHost = 16
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(dispatcher)
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .socketFactory(bufferedSocketFactory)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val activeCalls = ConcurrentHashMap<String, MutableList<Call>>()

    fun cancel(processKey: String) {
        activeCalls.remove(processKey)?.toList()?.forEach { call ->
            runCatching { call.cancel() }
        }
    }

    private fun registerCall(processKey: String, call: Call) {
        val list = activeCalls.getOrPut(processKey) { Collections.synchronizedList(mutableListOf()) }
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
        concurrency: Int = SINGLE_STREAM_CONCURRENCY,
        onFirstByte: (ttfbMs: Long) -> Unit = {},
        onProgress: (StreamProgress) -> Unit = {}
    ): StreamDownloadResult = withContext(Dispatchers.IO) {
        if (isCancelled()) return@withContext StreamDownloadResult.Cancelled
        destFile.parentFile?.mkdirs()

        val startMs = SystemClock.elapsedRealtime()
        val probe = if (!stream.isHls) {
            probeRangeSupport(processKey, stream, isCancelled)
        } else {
            RangeProbe.NoRange(stream.contentLength)
        }

        when (probe) {
            is RangeProbe.Expired -> return@withContext StreamDownloadResult.Expired(probe.httpCode)
            RangeProbe.Cancelled -> return@withContext StreamDownloadResult.Cancelled
            is RangeProbe.Supported -> {
                val total = probe.totalBytes
                if (total >= MIN_CHUNKED_TOTAL_BYTES) {
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            TAG,
                            "Chunked Range download: total=${total}B, workers=$concurrency, " +
                                "chunk=${pickChunkSize(total) / (1024 * 1024)}MB"
                        )
                    }
                    return@withContext downloadChunked(
                        processKey = processKey,
                        stream = stream,
                        destFile = destFile,
                        totalBytes = total,
                        concurrency = concurrency,
                        startMs = startMs,
                        isCancelled = isCancelled,
                        onFirstByte = onFirstByte,
                        onProgress = onProgress
                    )
                }
            }
            is RangeProbe.NoRange -> Unit
        }

        downloadSequential(
            processKey = processKey,
            stream = stream,
            destFile = destFile,
            expectedTotal = stream.contentLength,
            startMs = startMs,
            isCancelled = isCancelled,
            onFirstByte = onFirstByte,
            onProgress = onProgress
        )
    }

    private sealed interface RangeProbe {
        data class Supported(val totalBytes: Long) : RangeProbe
        data class NoRange(val totalBytes: Long) : RangeProbe
        data class Expired(val httpCode: Int) : RangeProbe
        data object Cancelled : RangeProbe
    }

    private fun probeRangeSupport(
        processKey: String,
        stream: ResolvedStream,
        isCancelled: () -> Boolean
    ): RangeProbe {
        if (isCancelled()) return RangeProbe.Cancelled
        val req = baseRequestBuilder(stream)
            .header("Range", "bytes=0-0")
            .build()
        val call = client.newCall(req)
        registerCall(processKey, call)
        return try {
            call.execute().use { resp ->
                val code = resp.code
                if (code == 403 || code == 410 || code == 404) {
                    return@use RangeProbe.Expired(code)
                }
                if (code == 206) {
                    val contentRange = resp.header("Content-Range")
                    val parsedTotal = contentRange?.substringAfterLast("/")?.trim()?.toLongOrNull()
                    val total = parsedTotal?.takeIf { it > 0L } ?: stream.contentLength
                    if (total > 0L) RangeProbe.Supported(total) else RangeProbe.NoRange(0L)
                } else {
                    val len = resp.body?.contentLength()?.takeIf { it > 0L } ?: stream.contentLength
                    RangeProbe.NoRange(len)
                }
            }
        } catch (_: Throwable) {
            if (isCancelled()) RangeProbe.Cancelled else RangeProbe.NoRange(stream.contentLength)
        } finally {
            unregisterCall(processKey, call)
        }
    }

    private fun pickChunkSize(totalBytes: Long): Long {
        return when {
            totalBytes <= 24L * 1024L * 1024L -> SMALL_CHUNK_BYTES
            else -> LARGE_CHUNK_BYTES
        }
    }

    private suspend fun downloadChunked(
        processKey: String,
        stream: ResolvedStream,
        destFile: File,
        totalBytes: Long,
        concurrency: Int,
        startMs: Long,
        isCancelled: () -> Boolean,
        onFirstByte: (ttfbMs: Long) -> Unit,
        onProgress: (StreamProgress) -> Unit
    ): StreamDownloadResult = coroutineScope {
        val chunkSize = pickChunkSize(totalBytes)
        val ranges = buildList {
            var pos = 0L
            while (pos < totalBytes) {
                val end = minOf(pos + chunkSize - 1L, totalBytes - 1L)
                add(pos to end)
                pos = end + 1L
            }
        }

        // Pre-allocate destination file so concurrent workers write directly to exact offsets (zero merge copy!)
        val raf = runCatching {
            RandomAccessFile(destFile, "rw").apply { setLength(totalBytes) }
        }.getOrElse { t ->
            return@coroutineScope StreamDownloadResult.Failed(t.message ?: "File allocation failed")
        }
        val channel: FileChannel = raf.channel

        val downloadedTotal = AtomicLong(0L)
        val firstByteSent = AtomicBoolean(false)
        val lastEmitMs = AtomicLong(0L)
        val aborted = AtomicBoolean(false)
        val failureRef = AtomicReference<StreamDownloadResult?>(null)
        val semaphore = Semaphore(concurrency.coerceIn(2, 8))

        fun emitProgress(force: Boolean = false) {
            val now = SystemClock.elapsedRealtime()
            val prev = lastEmitMs.get()
            if (!force && prev != 0L && now - prev < PROGRESS_EMIT_INTERVAL_MS) return
            if (!lastEmitMs.compareAndSet(prev, now) && !force) return

            val done = downloadedTotal.get().coerceAtMost(totalBytes)
            val elapsedSec = ((now - startMs).coerceAtLeast(1L)) / 1000.0
            val speed = (done / elapsedSec).toLong()
            val eta = if (totalBytes > done && speed > 0L) (totalBytes - done) / speed else 0L
            onProgress(
                StreamProgress(
                    downloadedBytes = done,
                    totalBytes = totalBytes,
                    speedBytesPerSec = speed,
                    etaSeconds = eta
                )
            )
        }

        try {
            val results = ranges.map { (rangeStart, rangeEnd) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        if (isCancelled() || aborted.get()) return@withPermit StreamDownloadResult.Cancelled
                        var chunkOffset = rangeStart
                        var attempt = 0
                        var lastErr: StreamDownloadResult = StreamDownloadResult.Failed("Chunk failed")

                        while (chunkOffset <= rangeEnd && attempt < MAX_CHUNK_RETRIES) {
                            if (isCancelled() || aborted.get()) return@withPermit StreamDownloadResult.Cancelled
                            val chunkRes = downloadSingleRange(
                                processKey = processKey,
                                stream = stream,
                                channel = channel,
                                startPos = chunkOffset,
                                endPos = rangeEnd,
                                isAborted = { isCancelled() || aborted.get() },
                                onBytes = { bytes ->
                                    chunkOffset += bytes
                                    downloadedTotal.addAndGet(bytes.toLong())
                                    if (firstByteSent.compareAndSet(false, true)) {
                                        val ttfb = SystemClock.elapsedRealtime() - startMs
                                        if (BuildConfig.DEBUG) Log.d(TAG, "Chunked TTFB=${ttfb}ms")
                                        onFirstByte(ttfb)
                                    }
                                    emitProgress()
                                }
                            )

                            when (chunkRes) {
                                is StreamDownloadResult.Success -> {
                                    lastErr = chunkRes
                                    break
                                }
                                is StreamDownloadResult.Expired -> {
                                    aborted.set(true)
                                    failureRef.compareAndSet(null, chunkRes)
                                    cancel(processKey)
                                    return@withPermit chunkRes
                                }
                                StreamDownloadResult.Cancelled -> return@withPermit StreamDownloadResult.Cancelled
                                is StreamDownloadResult.Failed -> {
                                    lastErr = chunkRes
                                    attempt++
                                    if (attempt < MAX_CHUNK_RETRIES) {
                                        delay(300L * attempt)
                                    }
                                }
                            }
                        }

                        if (chunkOffset <= rangeEnd && lastErr !is StreamDownloadResult.Success) {
                            aborted.set(true)
                            failureRef.compareAndSet(null, lastErr)
                            cancel(processKey)
                            lastErr
                        } else {
                            StreamDownloadResult.Success(rangeEnd - rangeStart + 1L)
                        }
                    }
                }
            }.awaitAll()

            runCatching { channel.force(false) }

            return@coroutineScope when {
                isCancelled() -> StreamDownloadResult.Cancelled
                failureRef.get() != null -> failureRef.get()!!
                results.all { it is StreamDownloadResult.Success } -> {
                    emitProgress(force = true)
                    val totalElapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                    if (BuildConfig.DEBUG) {
                        val avgKbps = (totalBytes * 1000L / totalElapsed) / 1024L
                        Log.d(TAG, "Chunked download done: ${totalBytes}B in ${totalElapsed}ms (~${avgKbps} KB/s)")
                    }
                    StreamDownloadResult.Success(totalBytes)
                }
                else -> StreamDownloadResult.Failed("Incomplete chunk download")
            }
        } finally {
            runCatching { channel.close() }
            runCatching { raf.close() }
            if (isCancelled() || failureRef.get() != null) {
                runCatching { destFile.delete() }
            }
        }
    }

    private fun downloadSingleRange(
        processKey: String,
        stream: ResolvedStream,
        channel: FileChannel,
        startPos: Long,
        endPos: Long,
        isAborted: () -> Boolean,
        onBytes: (Int) -> Unit
    ): StreamDownloadResult {
        val req = baseRequestBuilder(stream)
            .header("Range", "bytes=$startPos-$endPos")
            .build()
        val call = client.newCall(req)
        registerCall(processKey, call)
        return try {
            if (isAborted()) return StreamDownloadResult.Cancelled
            call.execute().use { resp ->
                val code = resp.code
                if (code == 403 || code == 410 || code == 404) {
                    return@use StreamDownloadResult.Expired(code)
                }
                if (code != 206 && !(code == 200 && startPos == 0L)) {
                    return@use StreamDownloadResult.Failed("HTTP $code")
                }
                val body = resp.body ?: return@use StreamDownloadResult.Failed("Empty chunk body")
                val buffer = ByteArray(BUFFER_SIZE)
                var writePos = startPos
                val expectedRemaining = endPos - startPos + 1L
                var written = 0L

                body.byteStream().use { input ->
                    while (written < expectedRemaining) {
                        if (isAborted()) return@use StreamDownloadResult.Cancelled
                        val maxRead = minOf(buffer.size.toLong(), expectedRemaining - written).toInt()
                        val read = input.read(buffer, 0, maxRead)
                        if (read == -1) break
                        val byteBuf = ByteBuffer.wrap(buffer, 0, read)
                        while (byteBuf.hasRemaining()) {
                            val n = channel.write(byteBuf, writePos)
                            writePos += n
                        }
                        written += read
                        onBytes(read)
                    }
                }

                if (written <= 0L) {
                    StreamDownloadResult.Failed("Zero bytes in range")
                } else {
                    StreamDownloadResult.Success(written)
                }
            }
        } catch (t: Throwable) {
            if (isAborted()) StreamDownloadResult.Cancelled
            else StreamDownloadResult.Failed(t.message ?: "Chunk network error")
        } finally {
            unregisterCall(processKey, call)
        }
    }

    private fun downloadSequential(
        processKey: String,
        stream: ResolvedStream,
        destFile: File,
        expectedTotal: Long,
        startMs: Long,
        isCancelled: () -> Boolean,
        onFirstByte: (ttfbMs: Long) -> Unit,
        onProgress: (StreamProgress) -> Unit
    ): StreamDownloadResult {
        val call = client.newCall(baseRequestBuilder(stream).build())
        registerCall(processKey, call)
        return try {
            if (isCancelled()) return StreamDownloadResult.Cancelled
            call.execute().use { response ->
                val code = response.code
                if (code == 403 || code == 410 || code == 404) {
                    return@use StreamDownloadResult.Expired(code)
                }
                if (!response.isSuccessful) {
                    return@use StreamDownloadResult.Failed("HTTP $code")
                }

                val body = response.body ?: return@use StreamDownloadResult.Failed("Empty body")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: expectedTotal
                val buffer = ByteArray(BUFFER_SIZE)
                var downloaded = 0L
                var firstByteReported = false
                var lastEmitMs = 0L
                val streamStartMs = SystemClock.elapsedRealtime()

                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        while (true) {
                            if (isCancelled()) return@use StreamDownloadResult.Cancelled
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = SystemClock.elapsedRealtime()
                            if (!firstByteReported) {
                                firstByteReported = true
                                val ttfb = now - startMs
                                if (BuildConfig.DEBUG) {
                                    Log.d(TAG, "Sequential TTFB=${ttfb}ms (total=${totalBytes}B)")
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
                    StreamDownloadResult.Failed("Zero bytes downloaded")
                } else {
                    StreamDownloadResult.Success(downloaded)
                }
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

    private fun baseRequestBuilder(stream: ResolvedStream): Request.Builder {
        val reqBuilder = Request.Builder().url(stream.url)
        var hasUserAgent = false
        for ((k, v) in stream.headers) {
            if (k.equals("Accept-Encoding", ignoreCase = true)) continue
            if (k.equals("Range", ignoreCase = true)) continue
            if (k.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
            runCatching { reqBuilder.header(k, v) }
        }
        if (!hasUserAgent) {
            reqBuilder.header("User-Agent", defaultAndroidUa)
        }
        return reqBuilder
    }

    /**
     * Downloads adaptive video and audio streams concurrently via chunked OkHttp Range requests
     * with aggregated real-time byte counter, speed, and ETA.
     */
    suspend fun downloadBothConcurrently(
        processKey: String,
        videoStream: ResolvedStream,
        audioStream: ResolvedStream,
        videoFile: File,
        audioFile: File,
        isCancelled: () -> Boolean,
        perStreamConcurrency: Int = DUAL_STREAM_CONCURRENCY,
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
        val workers = perStreamConcurrency.coerceIn(2, 6)

        val videoJob = async(Dispatchers.IO) {
            downloadToFile(
                processKey = processKey,
                stream = videoStream,
                destFile = videoFile,
                isCancelled = checkCancel,
                concurrency = workers,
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
                concurrency = workers,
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
