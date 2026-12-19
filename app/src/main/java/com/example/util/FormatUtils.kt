package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import java.util.Locale
import java.util.regex.Pattern

object FormatUtils {
    private val URL_PATTERN = Pattern.compile(
        "(https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+)",
        Pattern.CASE_INSENSITIVE
    )

    fun extractValidUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val matcher = URL_PATTERN.matcher(trimmed)
        if (!matcher.find()) return null
        val candidate = matcher.group(1)?.trimEnd('.', ',', ')', ']', '"', '\'') ?: return null
        val lower = candidate.lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        if (!candidate.contains('.')) return null
        return candidate
    }

    fun formatBytes(bytes: Long?): String {
        if (bytes == null || bytes <= 0L) return "--"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatDurationSeconds(totalSeconds: Long): String {
        if (totalSeconds <= 0L) return "0:00"
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatDurationMs(totalMs: Long): String {
        if (totalMs <= 0L) return "0:00"
        return formatDurationSeconds(totalMs / 1000L)
    }

    fun sanitizeFileName(raw: String, maxLen: Int = 80): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}\\p{Cs}]"), " ")
            .replace(Regex("[^\\p{L}\\p{N}\\s._\\-()\\[\\]]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.', '-', '_')
        val fallback = if (cleaned.isEmpty()) "velo_media_${System.currentTimeMillis()}" else cleaned
        return if (fallback.length > maxLen) fallback.take(maxLen).trim(' ', '.', '-', '_') else fallback
    }

    fun isNetworkConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isWifiConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun hasSufficientStorage(context: Context, minRequiredBytes: Long = 25L * 1024L * 1024L): Boolean {
        return try {
            val stat = StatFs(context.cacheDir.absolutePath)
            stat.availableBytes >= minRequiredBytes
        } catch (_: Throwable) {
            true
        }
    }

    private val YT_ID_PATTERNS = listOf(
        Pattern.compile("(?:youtu\\.be/|youtube\\.com/(?:embed/|shorts/|live/|v/))([A-Za-z0-9_-]{11})"),
        Pattern.compile("[?&]v=([A-Za-z0-9_-]{11})")
    )

    fun extractYouTubeVideoId(url: String): String? {
        if (!isYouTubeUrl(url)) return null
        for (pattern in YT_ID_PATTERNS) {
            val matcher = pattern.matcher(url)
            if (matcher.find()) {
                return matcher.group(1)
            }
        }
        return null
    }

    fun mediaCacheKey(url: String): String {
        val trimmed = url.trim().trimEnd('/')
        val ytId = extractYouTubeVideoId(trimmed)
        return if (ytId != null) "yt:$ytId" else trimmed
    }

    fun formatByteProgress(downloadedBytes: Long, totalBytes: Long): String {
        val done = formatBytes(downloadedBytes.coerceAtLeast(0L))
        return if (totalBytes > 0L) {
            "$done / ${formatBytes(totalBytes)}"
        } else {
            done
        }
    }

    fun isYouTubeUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("youtube.com/") ||
            lower.contains("youtu.be/") ||
            lower.contains("youtube-nocookie.com/")
    }

    fun cleanErrorMessage(raw: String, maxLen: Int = 140): String {
        val line = raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("ERROR:", ignoreCase = true) }
            ?: raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() }
            ?: return ""
        return line
            .replace(Regex("^ERROR:\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\[[^\\]]+]\\s*[^:]*:\\s*"), "")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLen)
    }
}
