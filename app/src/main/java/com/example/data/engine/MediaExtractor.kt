package com.example.data.engine

import android.util.LruCache
import com.example.data.model.MediaFormatOption
import com.example.data.model.MediaInfo
import com.example.data.model.MediaKind
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToLong

data class QuickMediaPreview(
    val title: String?,
    val channel: String?,
    val thumbnailUrl: String?
)

class MediaExtractor {

    private val infoCache = LruCache<String, MediaInfo>(24)
    private val activeProcessId = AtomicReference<String?>(null)
    private val processCounter = AtomicInteger(0)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getCachedInfo(url: String): MediaInfo? = infoCache.get(normalizeUrl(url))

    fun cancelCurrent() {
        val procId = activeProcessId.getAndSet(null) ?: return
        runCatching { YoutubeDL.getInstance().destroyProcessById(procId) }
    }

    /**
     * Ultra-fast lightweight preview fetch (oEmbed) so the user sees title/thumbnail/channel
     * almost immediately while full format extraction runs in the background.
     */
    suspend fun fetchQuickPreview(url: String): QuickMediaPreview? = withContext(Dispatchers.IO) {
        val lower = url.lowercase()
        val oembedUrl = when {
            lower.contains("youtube.com/") || lower.contains("youtu.be/") -> {
                "https://www.youtube.com/oembed?url=${URLEncoder.encode(url, "UTF-8")}&format=json"
            }
            lower.contains("vimeo.com/") -> {
                "https://vimeo.com/api/oembed.json?url=${URLEncoder.encode(url, "UTF-8")}"
            }
            else -> return@withContext null
        }

        return@withContext runCatching {
            val req = Request.Builder()
                .url(oembedUrl)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val json = JSONObject(body)
                QuickMediaPreview(
                    title = json.optString("title").takeIf { it.isNotBlank() },
                    channel = json.optString("author_name").takeIf { it.isNotBlank() },
                    thumbnailUrl = json.optString("thumbnail_url").takeIf { it.startsWith("http") }
                )
            }
        }.getOrNull()
    }

    suspend fun fetchMediaInfo(url: String): Result<MediaInfo> = withContext(Dispatchers.IO) {
        val cacheKey = normalizeUrl(url)
        infoCache.get(cacheKey)?.let { cached ->
            return@withContext Result.success(cached)
        }

        // Cancel any previous stale extraction process before launching a new one
        cancelCurrent()
        val procId = "velo_extract_${processCounter.incrementAndGet()}"
        activeProcessId.set(procId)

        return@withContext try {
            val isYouTube = com.example.util.FormatUtils.isYouTubeUrl(url)
            val rawOut = runExtractAttempt(url, procId, attempt = 0, isYouTube = isYouTube)
                .ifBlank { runExtractAttempt(url, procId, attempt = 1, isYouTube = isYouTube) }
                .ifBlank {
                    if (isYouTube) runExtractAttempt(url, procId, attempt = 2, isYouTube = true) else ""
                }
            if (rawOut.isBlank()) {
                return@withContext Result.failure(IllegalStateException("extract_empty"))
            }

            val jsonLine = rawOut.lineSequence().firstOrNull { it.trim().startsWith("{") }
                ?: rawOut
            val json = JSONObject(jsonLine)
            val info = parseJsonToMediaInfo(url, json)
            infoCache.put(cacheKey, info)
            Result.success(info)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            activeProcessId.compareAndSet(procId, null)
        }
    }

    private fun runExtractAttempt(
        url: String,
        procId: String,
        attempt: Int,
        isYouTube: Boolean
    ): String {
        return runCatching {
            val request = YoutubeDLRequest(url).apply {
                addOption("--dump-single-json")
                addOption("--no-playlist")
                addOption("--skip-download")
                addOption("--no-check-certificates")
                addOption("--no-warnings")
                addOption("--quiet")
                addOption("--no-write-comments")
                addOption("--no-write-subs")
                addOption("--no-write-auto-subs")
                addOption("--no-write-thumbnail")
                addOption("--no-write-info-json")
                addOption("--socket-timeout", "20")
                if (attempt >= 1) {
                    addOption("--rm-cache-dir")
                }
                if (isYouTube) {
                    when (attempt) {
                        1 -> addOption("--extractor-args", "youtube:player_client=ios,mweb,android_vr")
                        2 -> addOption("--extractor-args", "youtube:player_client=tv,web_safari,android")
                    }
                }
            }
            YoutubeDL.getInstance().execute(request, procId).out?.trim().orEmpty()
        }.getOrDefault("")
    }

    private fun normalizeUrl(raw: String): String {
        return raw.trim().trimEnd('/')
    }

    private fun parseJsonToMediaInfo(url: String, json: JSONObject): MediaInfo {
        val title = json.optString("title").ifBlank { "Untitled Media" }
        val channel = json.optString("uploader")
            .ifBlank { json.optString("channel") }
            .ifBlank { "Media Source" }
        val durationSec = json.optLong("duration", 0L).coerceAtLeast(0L)
        val thumbnailUrl = json.optString("thumbnail").takeIf { it.startsWith("http") }

        val bestSizeByHeight = mutableMapOf<Int, Long>()
        var bestAudioSize: Long? = null

        val formats = json.optJSONArray("formats")
        if (formats != null) {
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val vcodec = f.optString("vcodec", "none")
                val acodec = f.optString("acodec", "none")
                val height = f.optInt("height", 0)
                val size = f.optLong("filesize", 0L).takeIf { it > 0L }
                    ?: f.optLong("filesize_approx", 0L).takeIf { it > 0L }
                val tbrKbps = f.optDouble("tbr", 0.0)
                val estimatedFromTbr = if (size == null && tbrKbps > 0.0 && durationSec > 0L) {
                    ((tbrKbps * 1000.0 / 8.0) * durationSec).roundToLong()
                } else {
                    size
                }

                if (vcodec == "none" && acodec != "none" && estimatedFromTbr != null) {
                    bestAudioSize = maxOf(bestAudioSize ?: 0L, estimatedFromTbr)
                }

                if (vcodec != "none" && height > 0 && estimatedFromTbr != null) {
                    val bucket = when {
                        height >= 900 -> 1080
                        height >= 640 -> 720
                        height >= 420 -> 480
                        else -> 360
                    }
                    val prev = bestSizeByHeight[bucket]
                    if (prev == null || estimatedFromTbr > prev) {
                        bestSizeByHeight[bucket] = estimatedFromTbr
                    }
                }
            }
        }

        val audioOverhead = bestAudioSize ?: estimateBytes(durationSec, 128)

        val videoOptions = listOf(1080, 720, 480, 360).map { h ->
            val fallbackBitrate = when (h) {
                1080 -> 3800
                720 -> 2000
                480 -> 1000
                else -> 550
            }
            val sizeEst = bestSizeByHeight[h]?.let { it + (audioOverhead ?: 0L) }
                ?: estimateBytes(durationSec, fallbackBitrate)
            val sub = when (h) {
                1080 -> "Full HD · MP4"
                720 -> "HD · MP4"
                480 -> "Standard · MP4"
                else -> "Data Saver · MP4"
            }
            MediaFormatOption(
                id = "video_$h",
                label = "${h}p",
                subLabel = sub,
                kind = MediaKind.VIDEO,
                container = "mp4",
                qualityHeight = h,
                estimatedBytes = sizeEst,
                formatSelector = "bestvideo[height<=$h][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$h]+bestaudio/best[height<=$h]/best",
                isRecommended = h == 720
            )
        }

        val audioOptions = buildList {
            for (container in listOf("mp3", "m4a")) {
                for (kbps in listOf(320, 256, 192, 128)) {
                    add(
                        MediaFormatOption(
                            id = "audio_${container}_$kbps",
                            label = "$kbps kbps",
                            subLabel = container.uppercase(),
                            kind = MediaKind.AUDIO,
                            container = container,
                            audioBitrateKbps = kbps,
                            estimatedBytes = estimateBytes(durationSec, kbps),
                            formatSelector = "bestaudio/best",
                            isRecommended = container == "mp3" && kbps == 192
                        )
                    )
                }
            }
        }

        return MediaInfo(
            url = url,
            title = title,
            channel = channel,
            durationSeconds = durationSec,
            thumbnailUrl = thumbnailUrl,
            videoFormats = videoOptions,
            audioFormats = audioOptions
        )
    }

    private fun estimateBytes(durationSec: Long, bitrateKbps: Int): Long? {
        if (durationSec <= 0L) return null
        return ((bitrateKbps * 1000.0 / 8.0) * durationSec).roundToLong()
    }
}
