package com.example.data.engine

import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.annotation.Keep
import com.example.BuildConfig
import com.example.data.model.MediaFormatOption
import com.example.data.model.MediaInfo
import com.example.data.model.MediaKind
import com.example.data.model.ResolvedFormatStreams
import com.example.data.model.ResolvedStream
import com.example.util.FormatUtils
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToLong

@Keep
data class QuickMediaPreview(
    val title: String?,
    val channel: String?,
    val thumbnailUrl: String?
)

@Keep
private data class CachedMediaEntry(
    val info: MediaInfo,
    val streamsByFormatId: Map<String, ResolvedFormatStreams>,
    val cachedAtMs: Long
)

@Keep
private data class ParsedFormat(
    val height: Int,
    val ext: String,
    val vcodec: String,
    val acodec: String,
    val tbrKbps: Double,
    val abrKbps: Double,
    val sizeBytes: Long?,
    val url: String,
    val isHls: Boolean,
    val headers: Map<String, String>
) {
    val isProgressive: Boolean get() = vcodec != "none" && acodec != "none"
    val isVideoOnly: Boolean get() = vcodec != "none" && acodec == "none"
    val isAudioOnly: Boolean get() = vcodec == "none" && acodec != "none"
}

class MediaExtractor {

    private val infoCache = LruCache<String, CachedMediaEntry>(32)
    private val activeProcessId = AtomicReference<String?>(null)
    private val processCounter = AtomicInteger(0)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getCachedInfo(url: String): MediaInfo? {
        val key = FormatUtils.mediaCacheKey(url)
        val entry = infoCache.get(key) ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > CACHE_TTL_MS) {
            infoCache.remove(key)
            return null
        }
        return entry.info
    }

    fun getCachedStreams(url: String, formatId: String): ResolvedFormatStreams? {
        val key = FormatUtils.mediaCacheKey(url)
        val entry = infoCache.get(key) ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > CACHE_TTL_MS) {
            infoCache.remove(key)
            return null
        }
        return entry.streamsByFormatId[formatId]
    }

    fun evictCache(url: String) {
        infoCache.remove(FormatUtils.mediaCacheKey(url))
    }

    fun cancelCurrent() {
        val procId = activeProcessId.getAndSet(null) ?: return
        runCatching { YoutubeDL.getInstance().destroyProcessById(procId) }
    }

    fun buildInstantMediaInfo(url: String, preview: QuickMediaPreview): MediaInfo {
        return MediaInfo(
            url = url,
            title = preview.title?.takeIf { it.isNotBlank() } ?: "Untitled Media",
            channel = preview.channel?.takeIf { it.isNotBlank() } ?: "Media Source",
            durationSeconds = 0L,
            thumbnailUrl = preview.thumbnailUrl,
            videoFormats = buildDefaultVideoOptions(durationSec = 0L),
            audioFormats = buildDefaultAudioOptions(durationSec = 0L),
            isLoadingDetails = true
        )
    }

    /**
     * Stage 1 (<300ms): lightweight OkHttp oEmbed call for instant title, channel, and thumbnail.
     */
    suspend fun fetchQuickPreview(url: String): QuickMediaPreview? = withContext(Dispatchers.IO) {
        val lower = url.lowercase(Locale.ROOT)
        val oembedUrl = when {
            lower.contains("youtube.com/") || lower.contains("youtu.be/") -> {
                "https://www.youtube.com/oembed?url=${URLEncoder.encode(url, "UTF-8")}&format=json"
            }
            lower.contains("vimeo.com/") -> {
                "https://vimeo.com/api/oembed.json?url=${URLEncoder.encode(url, "UTF-8")}"
            }
            else -> return@withContext null
        }

        val startMs = SystemClock.elapsedRealtime()
        val preview = runCatching {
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

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "oEmbed took ${SystemClock.elapsedRealtime() - startMs}ms (hit=${preview != null})")
        }
        preview
    }

    /**
     * Pure-Kotlin YouTube Innertube Player API fast path (<1-2s, ZERO Python overhead).
     * Returns Success when direct non-throttled mobile URLs are obtained; null when
     * caller should fall back to yt-dlp (non-YouTube, ciphered-only, or transient failure).
     */
    suspend fun fetchYouTubeInnertube(url: String): InnertubeResult? = withContext(Dispatchers.IO) {
        val videoId = FormatUtils.extractYouTubeVideoId(url) ?: return@withContext null
        YouTubeInnertubeClient.fetchPlayer(videoId)
    }

    fun cacheAndBuildFromInnertube(url: String, payload: InnertubeMediaPayload): MediaInfo {
        val cacheKey = FormatUtils.mediaCacheKey(url)
        val parsedFormats = payload.formats.map { f ->
            ParsedFormat(
                height = f.height,
                ext = f.ext,
                vcodec = f.vcodec,
                acodec = f.acodec,
                tbrKbps = f.tbrKbps,
                abrKbps = f.abrKbps,
                sizeBytes = f.contentLength,
                url = f.url,
                isHls = false,
                headers = f.headers
            )
        }
        val (info, streamsMap) = buildMediaInfoFromFormats(
            url = url,
            title = payload.title,
            channel = payload.channel,
            durationSec = payload.durationSeconds,
            thumbnailUrl = payload.thumbnailUrl,
            parsedFormats = parsedFormats
        )
        infoCache.put(
            cacheKey,
            CachedMediaEntry(
                info = info,
                streamsByFormatId = streamsMap,
                cachedAtMs = System.currentTimeMillis()
            )
        )
        return info
    }

    /**
     * Stage 2 fallback: format extraction using yt-dlp (Python subprocess) when Innertube
     * is unavailable, returns ciphered-only URLs, or the link is non-YouTube.
     */
    suspend fun fetchMediaInfo(url: String): Result<MediaInfo> = withContext(Dispatchers.IO) {
        val cacheKey = FormatUtils.mediaCacheKey(url)
        getCachedInfo(url)?.let { cached ->
            return@withContext Result.success(cached)
        }

        cancelCurrent()
        val procId = "velo_extract_${processCounter.incrementAndGet()}"
        activeProcessId.set(procId)
        val extractStartMs = SystemClock.elapsedRealtime()

        return@withContext try {
            val isYouTube = FormatUtils.isYouTubeUrl(url)
            val maxAttempts = if (isYouTube) 3 else 2
            var rawOut = ""
            var lastErr = ""

            for (attempt in 0 until maxAttempts) {
                if (activeProcessId.get() != procId) {
                    return@withContext Result.failure(IllegalStateException("cancelled"))
                }
                val (out, err) = runExtractAttempt(url, "${procId}_$attempt", attempt, isYouTube)
                val slicedJson = extractJsonObject(out)
                if (slicedJson != null) {
                    if (rawOut.isBlank()) rawOut = slicedJson
                    if (!isYouTube || hasUsableFormats(slicedJson)) {
                        rawOut = slicedJson
                        break
                    }
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Extract attempt $attempt returned JSON without playable formats; retrying")
                    }
                }
                lastErr = err
                if (BuildConfig.DEBUG && slicedJson == null) {
                    Log.d(TAG, "Extract attempt $attempt empty/failed (err=${err.take(240)})")
                }
                if (isPermanentExtractError(err)) {
                    break
                }
            }

            if (rawOut.isBlank()) {
                val errKey = if (lastErr.isNotBlank()) "extract_empty:$lastErr" else "extract_empty"
                return@withContext Result.failure(IllegalStateException(errKey))
            }

            val json = JSONObject(rawOut)
            val (info, streamsMap) = parseJsonToMediaInfo(url, json)
            infoCache.put(
                cacheKey,
                CachedMediaEntry(
                    info = info,
                    streamsByFormatId = streamsMap,
                    cachedAtMs = System.currentTimeMillis()
                )
            )
            if (BuildConfig.DEBUG) {
                Log.d(
                    TAG,
                    "Format extraction took ${SystemClock.elapsedRealtime() - extractStartMs}ms " +
                        "(streams=${streamsMap.size}, cacheKey=$cacheKey)"
                )
            }
            Result.success(info)
        } catch (t: Throwable) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Format extraction exception: ${t.message}")
            }
            Result.failure(t)
        } finally {
            activeProcessId.compareAndSet(procId, null)
        }
    }

    private fun extractJsonObject(raw: String): String? {
        if (raw.isBlank()) return null
        raw.lineSequence().firstOrNull { it.trim().startsWith("{") && it.trim().endsWith("}") }?.let {
            return it.trim()
        }
        val firstBrace = raw.indexOf('{')
        val lastBrace = raw.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            raw.substring(firstBrace, lastBrace + 1)
        } else {
            null
        }
    }

    private fun hasUsableFormats(rawJson: String): Boolean {
        return runCatching {
            val json = JSONObject(rawJson)
            val arr = json.optJSONArray("formats") ?: return@runCatching false
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                if (!f.optString("url").startsWith("http")) continue
                val v = f.optString("vcodec", "none")
                val a = f.optString("acodec", "none")
                if (v != "none" || a != "none") return@runCatching true
            }
            false
        }.getOrDefault(false)
    }

    private fun isPermanentExtractError(err: String): Boolean {
        if (err.isBlank()) return false
        val lower = err.lowercase(Locale.ROOT)
        return lower.contains("private video") ||
            lower.contains("video unavailable") ||
            lower.contains("has been removed") ||
            lower.contains("members-only") ||
            lower.contains("age-restricted") ||
            lower.contains("confirm your age")
    }

    private fun runExtractAttempt(
        url: String,
        procId: String,
        attempt: Int,
        isYouTube: Boolean
    ): Pair<String, String> {
        val capturedErr = StringBuilder()
        val out = runCatching {
            val request = YoutubeDLRequest(url).apply {
                addOption("--dump-single-json")
                addOption("--no-playlist")
                addOption("--no-check-certificates")
                addOption("--no-warnings")
                addOption("--skip-download")
                addOption("--no-progress")
                addOption("--no-write-comments")
                addOption("--no-write-subs")
                addOption("--no-write-auto-subs")
                addOption("--no-write-thumbnail")
                addOption("--no-write-info-json")
                addOption("--socket-timeout", "12")
                addOption("--extractor-retries", "1")
                addOption("--retries", "1")
                if (isYouTube) {
                    when (attempt) {
                        // Try fast mobile android client first; fall back to clean default yt-dlp args
                        0 -> addOption("--extractor-args", "youtube:player_client=android")
                        1 -> Unit // Clean default yt-dlp arguments (no custom player_client)
                        else -> addOption("--extractor-args", "youtube:player_client=ios,mweb,android_vr")
                    }
                }
            }
            // Keep stderr separated from stdout so JSON parsing is never corrupted by notices/errors
            val resp = YoutubeDL.getInstance().execute(request, procId, false) { _, _, _ -> }
            if (!resp.err.isNullOrBlank()) {
                capturedErr.append(resp.err.trim())
            }
            resp.out?.trim().orEmpty()
        }.onFailure { t ->
            if (capturedErr.isEmpty() && !t.message.isNullOrBlank()) {
                capturedErr.append(t.message)
            }
        }.getOrDefault("")
        return out to capturedErr.toString().trim()
    }

    private fun parseJsonToMediaInfo(
        url: String,
        json: JSONObject
    ): Pair<MediaInfo, Map<String, ResolvedFormatStreams>> {
        val title = json.optString("title").ifBlank { "Untitled Media" }
        val channel = json.optString("uploader")
            .ifBlank { json.optString("channel") }
            .ifBlank { "Media Source" }
        val durationSec = json.optLong("duration", 0L).coerceAtLeast(0L)
        val thumbnailUrl = json.optString("thumbnail").takeIf { it.startsWith("http") }
        val rootHeaders = parseHeaders(json.optJSONObject("http_headers"))

        val parsedFormats = mutableListOf<ParsedFormat>()
        val formatsArray = json.optJSONArray("formats")
        if (formatsArray != null) {
            for (i in 0 until formatsArray.length()) {
                val f = formatsArray.optJSONObject(i) ?: continue
                val streamUrl = f.optString("url")
                if (!streamUrl.startsWith("http")) continue
                val vcodec = f.optString("vcodec", "none")
                val acodec = f.optString("acodec", "none")
                if (vcodec == "none" && acodec == "none") continue

                val ext = f.optString("ext", "").lowercase(Locale.ROOT)
                val height = f.optInt("height", 0).takeIf { it > 0 }
                    ?: parseHeightFromResolution(f.optString("resolution"))
                val protocol = f.optString("protocol", "").lowercase(Locale.ROOT)
                val isHls = protocol.contains("m3u8") ||
                    protocol.contains("dash") ||
                    streamUrl.contains(".m3u8", ignoreCase = true) ||
                    streamUrl.contains(".mpd", ignoreCase = true)

                val explicitSize = f.optLong("filesize", 0L).takeIf { it > 0L }
                    ?: f.optLong("filesize_approx", 0L).takeIf { it > 0L }
                val tbr = f.optDouble("tbr", 0.0)
                val abr = f.optDouble("abr", 0.0).takeIf { it > 0.0 } ?: tbr
                val sizeEst = explicitSize ?: if (tbr > 0.0 && durationSec > 0L) {
                    ((tbr * 1000.0 / 8.0) * durationSec).roundToLong()
                } else {
                    null
                }

                val headers = rootHeaders + parseHeaders(f.optJSONObject("http_headers"))
                parsedFormats.add(
                    ParsedFormat(
                        height = height,
                        ext = ext,
                        vcodec = vcodec,
                        acodec = acodec,
                        tbrKbps = tbr,
                        abrKbps = abr,
                        sizeBytes = sizeEst,
                        url = streamUrl,
                        isHls = isHls,
                        headers = headers
                    )
                )
            }
        }

        // Single direct URL fallback when extractor omits formats[]
        if (parsedFormats.isEmpty()) {
            val topUrl = json.optString("url")
            if (topUrl.startsWith("http")) {
                val topExt = json.optString("ext", "mp4").lowercase(Locale.ROOT)
                parsedFormats.add(
                    ParsedFormat(
                        height = json.optInt("height", 720),
                        ext = topExt,
                        vcodec = "h264",
                        acodec = "aac",
                        tbrKbps = json.optDouble("tbr", 0.0),
                        abrKbps = 128.0,
                        sizeBytes = json.optLong("filesize", 0L).takeIf { it > 0L },
                        url = topUrl,
                        isHls = topUrl.contains(".m3u8", ignoreCase = true),
                        headers = rootHeaders
                    )
                )
            }
        }

        return buildMediaInfoFromFormats(
            url = url,
            title = title,
            channel = channel,
            durationSec = durationSec,
            thumbnailUrl = thumbnailUrl,
            parsedFormats = parsedFormats
        )
    }

    private fun buildMediaInfoFromFormats(
        url: String,
        title: String,
        channel: String,
        durationSec: Long,
        thumbnailUrl: String?,
        parsedFormats: List<ParsedFormat>
    ): Pair<MediaInfo, Map<String, ResolvedFormatStreams>> {
        val directAudioCandidates = parsedFormats.filter { it.isAudioOnly && !it.isHls }
        val bestAudioM4a = directAudioCandidates
            .filter { it.ext == "m4a" || it.ext == "aac" }
            .maxByOrNull { it.abrKbps }
        val bestAudioAny = directAudioCandidates.maxByOrNull { it.abrKbps }
        val bestAudioForMerge = bestAudioM4a ?: bestAudioAny
        val bestAudioStream = bestAudioForMerge?.toResolvedStream()
        val audioOverhead = bestAudioForMerge?.sizeBytes ?: estimateBytes(durationSec, 128)

        val streamsByFormatId = mutableMapOf<String, ResolvedFormatStreams>()

        val videoOptions = listOf(1080, 720, 480, 360).map { targetHeight ->
            val minBound = when (targetHeight) {
                1080 -> 900
                720 -> 640
                480 -> 420
                else -> 144
            }
            val directVideoMatch = pickBestVideoStream(
                candidates = parsedFormats.filter { !it.isHls && it.height in minBound..(targetHeight + 80) },
                bestAudioForMerge = bestAudioForMerge
            ) ?: pickBestVideoStream(
                candidates = parsedFormats.filter { !it.isHls && it.height in 1..targetHeight },
                bestAudioForMerge = bestAudioForMerge
            )

            val resolved = when {
                directVideoMatch == null -> null
                directVideoMatch.isProgressive -> ResolvedFormatStreams(
                    video = directVideoMatch.toResolvedStream(),
                    audio = null,
                    isProgressive = true
                )
                bestAudioStream != null -> ResolvedFormatStreams(
                    video = directVideoMatch.toResolvedStream(),
                    audio = bestAudioStream,
                    isProgressive = false
                )
                else -> null
            }

            val id = "video_$targetHeight"
            if (resolved != null) {
                streamsByFormatId[id] = resolved
            }

            val fallbackBitrate = when (targetHeight) {
                1080 -> 3800
                720 -> 2000
                480 -> 1000
                else -> 550
            }
            val sizeEst = when {
                directVideoMatch?.isProgressive == true && directVideoMatch.sizeBytes != null ->
                    directVideoMatch.sizeBytes
                directVideoMatch?.sizeBytes != null ->
                    directVideoMatch.sizeBytes + (audioOverhead ?: 0L)
                else -> estimateBytes(durationSec, fallbackBitrate)
            }
            MediaFormatOption(
                id = id,
                label = "${targetHeight}p",
                subLabel = when (targetHeight) {
                    1080 -> "Full HD · MP4"
                    720 -> "HD · MP4"
                    480 -> "Standard · MP4"
                    else -> "Data Saver · MP4"
                },
                kind = MediaKind.VIDEO,
                container = "mp4",
                qualityHeight = targetHeight,
                estimatedBytes = sizeEst,
                formatSelector = "bestvideo[height<=$targetHeight][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$targetHeight]+bestaudio/best[height<=$targetHeight]/best",
                isRecommended = targetHeight == 720,
                resolvedStreams = resolved
            )
        }

        val audioOptions = buildList {
            for (container in listOf("mp3", "m4a")) {
                for (kbps in listOf(320, 256, 192, 128)) {
                    val id = "audio_${container}_$kbps"
                    val picked = if (container == "m4a") {
                        bestAudioM4a ?: bestAudioAny
                    } else {
                        bestAudioAny ?: bestAudioM4a
                    }
                    val resolved = picked?.let {
                        ResolvedFormatStreams(
                            video = null,
                            audio = it.toResolvedStream(),
                            isProgressive = false
                        )
                    }
                    if (resolved != null) {
                        streamsByFormatId[id] = resolved
                    }
                    add(
                        MediaFormatOption(
                            id = id,
                            label = "$kbps kbps",
                            subLabel = container.uppercase(Locale.ROOT),
                            kind = MediaKind.AUDIO,
                            container = container,
                            audioBitrateKbps = kbps,
                            estimatedBytes = estimateBytes(durationSec, kbps) ?: picked?.sizeBytes,
                            formatSelector = "bestaudio/best",
                            isRecommended = container == "mp3" && kbps == 192,
                            resolvedStreams = resolved
                        )
                    )
                }
            }
        }

        val info = MediaInfo(
            url = url,
            title = title,
            channel = channel,
            durationSeconds = durationSec,
            thumbnailUrl = thumbnailUrl,
            videoFormats = videoOptions,
            audioFormats = audioOptions,
            isLoadingDetails = false
        )
        return info to streamsByFormatId
    }

    private fun pickBestVideoStream(
        candidates: List<ParsedFormat>,
        bestAudioForMerge: ParsedFormat?
    ): ParsedFormat? {
        if (candidates.isEmpty()) return null
        // Prefer progressive MP4 for zero-remux instant download when exact height matches
        val progMp4 = candidates
            .filter { it.isProgressive && it.ext == "mp4" }
            .maxByOrNull { it.height * 10_000 + it.tbrKbps.toInt() }
        if (progMp4 != null) return progMp4

        val progAny = candidates
            .filter { it.isProgressive }
            .maxByOrNull { it.height * 10_000 + it.tbrKbps.toInt() }
        if (progAny != null) return progAny

        if (bestAudioForMerge == null) return null

        val adaptMp4 = candidates
            .filter { it.isVideoOnly && it.ext == "mp4" }
            .maxByOrNull { it.height * 10_000 + it.tbrKbps.toInt() }
        if (adaptMp4 != null) return adaptMp4

        return candidates
            .filter { it.isVideoOnly }
            .maxByOrNull { it.height * 10_000 + it.tbrKbps.toInt() }
    }

    private fun ParsedFormat.toResolvedStream(): ResolvedStream {
        return ResolvedStream(
            url = url,
            headers = headers,
            ext = ext,
            contentLength = sizeBytes ?: 0L,
            isHls = isHls
        )
    }

    private fun parseHeaders(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val map = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k)
            if (k.isNotBlank() && v.isNotBlank()) {
                map[k] = v
            }
        }
        return map
    }

    private fun parseHeightFromResolution(resolution: String): Int {
        val parts = resolution.split("x", "X")
        return if (parts.size == 2) parts[1].trim().toIntOrNull() ?: 0 else 0
    }

    private fun buildDefaultVideoOptions(durationSec: Long): List<MediaFormatOption> {
        return listOf(1080, 720, 480, 360).map { h ->
            val fallbackBitrate = when (h) {
                1080 -> 3800
                720 -> 2000
                480 -> 1000
                else -> 550
            }
            MediaFormatOption(
                id = "video_$h",
                label = "${h}p",
                subLabel = when (h) {
                    1080 -> "Full HD · MP4"
                    720 -> "HD · MP4"
                    480 -> "Standard · MP4"
                    else -> "Data Saver · MP4"
                },
                kind = MediaKind.VIDEO,
                container = "mp4",
                qualityHeight = h,
                estimatedBytes = estimateBytes(durationSec, fallbackBitrate),
                formatSelector = "bestvideo[height<=$h][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$h]+bestaudio/best[height<=$h]/best",
                isRecommended = h == 720
            )
        }
    }

    private fun buildDefaultAudioOptions(durationSec: Long): List<MediaFormatOption> {
        return buildList {
            for (container in listOf("mp3", "m4a")) {
                for (kbps in listOf(320, 256, 192, 128)) {
                    add(
                        MediaFormatOption(
                            id = "audio_${container}_$kbps",
                            label = "$kbps kbps",
                            subLabel = container.uppercase(Locale.ROOT),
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
    }

    private fun estimateBytes(durationSec: Long, bitrateKbps: Int): Long? {
        if (durationSec <= 0L) return null
        return ((bitrateKbps * 1000.0 / 8.0) * durationSec).roundToLong()
    }

    companion object {
        private const val TAG = "VeloPerf"
        private const val CACHE_TTL_MS = 15L * 60L * 1000L
    }
}
