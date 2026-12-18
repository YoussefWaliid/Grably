package com.example.data.engine

import com.example.data.model.MediaFormatOption
import com.example.data.model.MediaInfo
import com.example.data.model.MediaKind
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToLong

class MediaExtractor {

    suspend fun fetchMediaInfo(url: String): Result<MediaInfo> = withContext(Dispatchers.IO) {
        return@withContext try {
            val request = YoutubeDLRequest(url).apply {
                addOption("--dump-json")
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--skip-download")
                addOption("--socket-timeout", "20")
            }

            val response = YoutubeDL.getInstance().execute(request)
            val rawOut = response.out?.trim().orEmpty()
            if (rawOut.isBlank()) {
                return@withContext Result.failure(IllegalStateException("extract_empty"))
            }

            val jsonLine = rawOut.lineSequence().firstOrNull { it.trim().startsWith("{") }
                ?: rawOut
            val json = JSONObject(jsonLine)
            Result.success(parseJsonToMediaInfo(url, json))
        } catch (t: Throwable) {
            Result.failure(t)
        }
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

        // Add estimated audio stream overhead when estimating merged MP4 sizes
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
