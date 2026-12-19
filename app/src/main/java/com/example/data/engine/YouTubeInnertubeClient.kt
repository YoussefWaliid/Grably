package com.example.data.engine

import android.os.SystemClock
import android.util.Log
import com.example.BuildConfig
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class InnertubeFormat(
    val itag: Int,
    val url: String,
    val mimeType: String,
    val ext: String,
    val vcodec: String,
    val acodec: String,
    val height: Int,
    val tbrKbps: Double,
    val abrKbps: Double,
    val contentLength: Long?,
    val headers: Map<String, String>
)

data class InnertubeMediaPayload(
    val title: String,
    val channel: String,
    val durationSeconds: Long,
    val thumbnailUrl: String?,
    val formats: List<InnertubeFormat>,
    val clientName: String
)

sealed interface InnertubeResult {
    data class Success(val payload: InnertubeMediaPayload) : InnertubeResult
    data class NeedsFallback(val reason: String) : InnertubeResult
    data class PermanentError(val reason: String) : InnertubeResult
}

/**
 * Direct pure-Kotlin YouTube Innertube Player API client using OkHttp.
 * Bypasses Python / yt-dlp startup completely for standard YouTube links and returns
 * non-throttled mobile ANDROID / IOS / ANDROID_VR direct stream URLs in <1-2 seconds.
 */
object YouTubeInnertubeClient {
    private const val TAG = "VeloPerf"
    private const val PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private data class ClientProfile(
        val name: String,
        val version: String,
        val clientHeaderId: String,
        val userAgent: String,
        val contextJson: JSONObject
    )

    private val mobileProfiles: List<ClientProfile> by lazy {
        listOf(
            ClientProfile(
                name = "ANDROID",
                version = "19.09.37",
                clientHeaderId = "3",
                userAgent = "com.google.android.youtube/19.09.37 (Linux; U; Android 11) gzip",
                contextJson = JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "ANDROID")
                        .put("clientVersion", "19.09.37")
                        .put("androidSdkVersion", 30)
                        .put("hl", "en")
                        .put("gl", "US")
                )
            ),
            ClientProfile(
                name = "IOS",
                version = "19.45.4",
                clientHeaderId = "5",
                userAgent = "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X;)",
                contextJson = JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "IOS")
                        .put("clientVersion", "19.45.4")
                        .put("deviceMake", "Apple")
                        .put("deviceModel", "iPhone16,2")
                        .put("osName", "iPhone")
                        .put("osVersion", "17.5.1.21F90")
                        .put("hl", "en")
                        .put("gl", "US")
                )
            ),
            ClientProfile(
                name = "ANDROID_VR",
                version = "1.60.19",
                clientHeaderId = "28",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                contextJson = JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "ANDROID_VR")
                        .put("clientVersion", "1.60.19")
                        .put("deviceMake", "Oculus")
                        .put("deviceModel", "Quest 3")
                        .put("osName", "Android")
                        .put("osVersion", "12L")
                        .put("androidSdkVersion", 32)
                        .put("hl", "en")
                        .put("gl", "US")
                )
            )
        )
    }

    fun fetchPlayer(videoId: String): InnertubeResult {
        val totalStart = SystemClock.elapsedRealtime()
        var lastReason = "innertube_empty"

        for (profile in mobileProfiles) {
            val attemptStart = SystemClock.elapsedRealtime()
            val bodyJson = JSONObject()
                .put("context", profile.contextJson)
                .put("videoId", videoId)
                .put("racyCheckOk", true)
                .put("contentCheckOk", true)
                .toString()

            val request = Request.Builder()
                .url(PLAYER_URL)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("Content-Type", "application/json")
                .header("User-Agent", profile.userAgent)
                .header("X-YouTube-Client-Name", profile.clientHeaderId)
                .header("X-YouTube-Client-Version", profile.version)
                .header("Origin", "https://www.youtube.com")
                .build()

            val responseJson = runCatching {
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastReason = "http_${resp.code}"
                        return@use null
                    }
                    val raw = resp.body?.string().orEmpty()
                    if (raw.isBlank()) {
                        lastReason = "empty_body"
                        return@use null
                    }
                    JSONObject(raw)
                }
            }.onFailure { t ->
                lastReason = t.message ?: "network_error"
            }.getOrNull() ?: continue

            val playability = responseJson.optJSONObject("playabilityStatus")
            val status = playability?.optString("status").orEmpty()
            val statusReason = playability?.optString("reason").orEmpty()

            if (status.equals("ERROR", ignoreCase = true)) {
                val lower = statusReason.lowercase(Locale.ROOT)
                if (lower.contains("private video") ||
                    lower.contains("video unavailable") ||
                    lower.contains("has been removed") ||
                    lower.contains("members-only")
                ) {
                    return InnertubeResult.PermanentError(statusReason)
                }
                lastReason = statusReason.ifBlank { "error" }
                continue
            }

            if (!status.equals("OK", ignoreCase = true)) {
                lastReason = statusReason.ifBlank { status.ifBlank { "unplayable" } }
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Innertube ${profile.name} status=$status reason=$lastReason")
                }
                continue
            }

            val streamingData = responseJson.optJSONObject("streamingData")
            if (streamingData == null) {
                lastReason = "no_streaming_data"
                continue
            }

            val videoDetails = responseJson.optJSONObject("videoDetails")
            val title = videoDetails?.optString("title")?.takeIf { it.isNotBlank() } ?: "Untitled Media"
            val channel = videoDetails?.optString("author")?.takeIf { it.isNotBlank() } ?: "Media Source"
            val durationSec = videoDetails?.optString("lengthSeconds")?.toLongOrNull()
                ?: videoDetails?.optLong("lengthSeconds", 0L)
                ?: 0L
            val thumbnailUrl = extractBestThumbnail(videoDetails?.optJSONObject("thumbnail"))

            // Pass the matching mobile User-Agent so downloads bypass desktop web throttling
            val streamHeaders = mapOf(
                "User-Agent" to profile.userAgent,
                "Origin" to "https://www.youtube.com"
            )

            val parsed = mutableListOf<InnertubeFormat>()
            var sawCiphered = false

            listOf("formats", "adaptiveFormats").forEach { key ->
                val arr = streamingData.optJSONArray(key) ?: return@forEach
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val directUrl = f.optString("url")
                    if (!directUrl.startsWith("http")) {
                        if (f.has("signatureCipher") || f.has("cipher")) sawCiphered = true
                        continue
                    }
                    val parsedFmt = parseFormat(f, directUrl, durationSec, streamHeaders) ?: continue
                    parsed.add(parsedFmt)
                }
            }

            val hasVideo = parsed.any { it.vcodec != "none" }
            val hasAudio = parsed.any { it.acodec != "none" }
            if (parsed.isNotEmpty() && (hasVideo || hasAudio)) {
                if (BuildConfig.DEBUG) {
                    Log.d(
                        TAG,
                        "Innertube ${profile.name} hit in ${SystemClock.elapsedRealtime() - attemptStart}ms " +
                            "(total=${SystemClock.elapsedRealtime() - totalStart}ms, formats=${parsed.size}, dur=${durationSec}s)"
                    )
                }
                return InnertubeResult.Success(
                    InnertubeMediaPayload(
                        title = title,
                        channel = channel,
                        durationSeconds = durationSec.coerceAtLeast(0L),
                        thumbnailUrl = thumbnailUrl,
                        formats = parsed,
                        clientName = profile.name
                    )
                )
            }

            lastReason = if (sawCiphered) "ciphered_streams" else "no_direct_urls"
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Innertube ${profile.name} had no usable direct URLs ($lastReason)")
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Innertube fell back after ${SystemClock.elapsedRealtime() - totalStart}ms ($lastReason)")
        }
        return InnertubeResult.NeedsFallback(lastReason)
    }

    private fun parseFormat(
        f: JSONObject,
        directUrl: String,
        durationSec: Long,
        headers: Map<String, String>
    ): InnertubeFormat? {
        val mimeType = f.optString("mimeType")
        if (mimeType.isBlank()) return null

        val mimeParts = mimeType.split(";")
        val baseMime = mimeParts.firstOrNull()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val codecsPart = mimeParts.firstOrNull { it.trim().startsWith("codecs=", ignoreCase = true) }
            ?.substringAfter("=")
            ?.trim(' ', '"', '\'')
            .orEmpty()

        val isVideoMime = baseMime.startsWith("video/")
        val isAudioMime = baseMime.startsWith("audio/")
        if (!isVideoMime && !isAudioMime) return null

        val ext = when {
            baseMime.contains("mp4") && isAudioMime -> "m4a"
            baseMime.contains("mp4") -> "mp4"
            baseMime.contains("webm") -> "webm"
            baseMime.contains("3gpp") -> "3gp"
            baseMime.contains("opus") -> "opus"
            isAudioMime -> "m4a"
            else -> "mp4"
        }

        val codecTokens = codecsPart.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val vcodec: String
        val acodec: String
        when {
            isAudioMime -> {
                vcodec = "none"
                acodec = codecTokens.firstOrNull() ?: "mp4a"
            }
            codecTokens.size >= 2 -> {
                vcodec = codecTokens[0]
                acodec = codecTokens[1]
            }
            f.has("audioQuality") || f.has("audioSampleRate") -> {
                // Progressive format (contains both video + audio)
                vcodec = codecTokens.firstOrNull() ?: "avc1"
                acodec = "mp4a"
            }
            else -> {
                vcodec = codecTokens.firstOrNull() ?: "avc1"
                acodec = "none"
            }
        }

        val height = f.optInt("height", 0).takeIf { it > 0 }
            ?: parseQualityLabelHeight(f.optString("qualityLabel"))

        val bitrateBps = f.optLong("averageBitrate", 0L).takeIf { it > 0L }
            ?: f.optLong("bitrate", 0L)
        val tbrKbps = bitrateBps / 1000.0
        val abrKbps = if (isAudioMime) tbrKbps else 0.0

        val explicitLen = f.optString("contentLength").toLongOrNull()?.takeIf { it > 0L }
            ?: f.optLong("contentLength", 0L).takeIf { it > 0L }
        val sizeBytes = explicitLen ?: if (bitrateBps > 0L && durationSec > 0L) {
            ((bitrateBps / 8.0) * durationSec).toLong().takeIf { it > 0L }
        } else {
            null
        }

        return InnertubeFormat(
            itag = f.optInt("itag", 0),
            url = directUrl,
            mimeType = mimeType,
            ext = ext,
            vcodec = vcodec,
            acodec = acodec,
            height = height,
            tbrKbps = tbrKbps,
            abrKbps = abrKbps,
            contentLength = sizeBytes,
            headers = headers
        )
    }

    private fun parseQualityLabelHeight(label: String): Int {
        if (label.isBlank()) return 0
        val digits = label.takeWhile { it.isDigit() }
        return digits.toIntOrNull() ?: 0
    }

    private fun extractBestThumbnail(thumbnailObj: JSONObject?): String? {
        val arr: JSONArray = thumbnailObj?.optJSONArray("thumbnails") ?: return null
        var bestUrl: String? = null
        var bestWidth = -1
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val u = item.optString("url")
            if (!u.startsWith("http")) continue
            val w = item.optInt("width", 0)
            if (w >= bestWidth) {
                bestWidth = w
                bestUrl = u
            }
        }
        return bestUrl
    }
}
