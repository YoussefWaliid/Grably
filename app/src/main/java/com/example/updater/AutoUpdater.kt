package com.example.updater

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import androidx.annotation.Keep
import com.example.BuildConfig
import com.example.data.model.UpdateInfo
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

@Keep
@JsonClass(generateAdapter = true)
data class ReleaseAssetDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "browser_download_url") val downloadUrl: String = "",
    @Json(name = "size") val size: Long = 0L,
    @Json(name = "content_type") val contentType: String = ""
)

@Keep
@JsonClass(generateAdapter = true)
data class ReleaseResponseDto(
    @Json(name = "tag_name") val tagName: String = "",
    @Json(name = "name") val name: String? = null,
    @Json(name = "body") val body: String? = null,
    @Json(name = "assets") val assets: List<ReleaseAssetDto> = emptyList()
)

@Keep
@JsonClass(generateAdapter = true)
data class UpdateMetaDto(
    @Json(name = "fromVersionCode") val fromVersionCode: Int = 0,
    @Json(name = "toVersionCode") val toVersionCode: Int = 0,
    @Json(name = "patchName") val patchName: String = "update.patch",
    @Json(name = "patchSize") val patchSize: Long = 0L,
    @Json(name = "fullApkSize") val fullApkSize: Long = 0L
)

sealed interface CheckResult {
    data class UpdateAvailable(val info: UpdateInfo) : CheckResult
    data object UpToDate : CheckResult
    data object Unavailable : CheckResult
    data object Failed : CheckResult
}

class AutoUpdater(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val releaseAdapter = moshi.adapter(ReleaseResponseDto::class.java)
    private val metaAdapter = moshi.adapter(UpdateMetaDto::class.java)

    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { mkdirs() }

    /**
     * Deletes previously downloaded update APK and patch files from cacheDir/updates/.
     */
    fun cleanupOldApks() {
        runCatching {
            val dir = File(context.cacheDir, "updates")
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile) file.delete()
                }
            }
        }
    }

    /**
     * Checks the injected endpoint without ever exposing repository details or URLs to UI or release logs.
     */
    suspend fun checkForUpdate(): CheckResult = withContext(Dispatchers.IO) {
        val endpoint = BuildConfig.UPDATE_API_URL.trim()
        if (endpoint.isBlank() || !endpoint.startsWith("https://")) {
            return@withContext CheckResult.Unavailable
        }

        return@withContext try {
            val request = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "VeloApp/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext CheckResult.Failed
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@withContext CheckResult.Failed

                val dto = releaseAdapter.fromJson(body) ?: return@withContext CheckResult.Failed
                val apkAsset = dto.assets.firstOrNull {
                    it.name.endsWith(".apk", ignoreCase = true) ||
                        it.contentType.equals("application/vnd.android.package-archive", ignoreCase = true)
                } ?: return@withContext CheckResult.UpToDate

                val remoteVersionName = dto.tagName.trim().removePrefix("v").removePrefix("V")
                val remoteVersionCode = parseEmbeddedVersionCode(dto.body) ?: deriveVersionCode(remoteVersionName)
                val isNewer = isNewerVersion(
                    remoteName = remoteVersionName,
                    remoteCode = remoteVersionCode,
                    currentName = BuildConfig.VERSION_NAME,
                    currentCode = BuildConfig.VERSION_CODE
                )

                if (!isNewer) return@withContext CheckResult.UpToDate

                // Check optional delta patch metadata + asset
                var patchUrl: String? = null
                var patchSize = 0L
                var patchFromVc: Int? = null
                val metaAsset = dto.assets.firstOrNull { it.name.equals("update-meta.json", true) }
                val patchAsset = dto.assets.firstOrNull { it.name.equals("update.patch", true) }
                if (metaAsset != null && patchAsset != null && metaAsset.downloadUrl.startsWith("https://")) {
                    val meta = fetchMeta(metaAsset.downloadUrl)
                    if (meta != null && meta.fromVersionCode == BuildConfig.VERSION_CODE && patchAsset.size > 0L) {
                        patchUrl = patchAsset.downloadUrl
                        patchSize = patchAsset.size
                        patchFromVc = meta.fromVersionCode
                    }
                }

                val sanitizedNotes = sanitizeReleaseNotes(dto.body)
                CheckResult.UpdateAvailable(
                    UpdateInfo(
                        versionName = remoteVersionName,
                        versionCode = remoteVersionCode,
                        releaseNotes = sanitizedNotes,
                        apkDownloadUrl = apkAsset.downloadUrl,
                        apkSizeBytes = apkAsset.size,
                        fileName = "velo_update_${remoteVersionName.replace(Regex("[^0-9A-Za-z._-]"), "_")}.apk",
                        patchDownloadUrl = patchUrl,
                        patchSizeBytes = patchSize,
                        patchFromVersionCode = patchFromVc
                    )
                )
            }
        } catch (_: Throwable) {
            CheckResult.Failed
        }
    }

    private fun fetchMeta(url: String): UpdateMetaDto? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "VeloApp/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val text = resp.body?.string().orEmpty()
                if (text.isBlank()) null else metaAdapter.fromJson(text)
            }
        }.getOrNull()
    }

    /**
     * Prefers downloading and applying a compact delta patch when it matches the installed versionCode.
     * Falls back seamlessly to downloading the full APK if the patch is missing, incompatible, or fails verification.
     */
    suspend fun downloadAndPrepareApk(
        info: UpdateInfo,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long, isDelta: Boolean, isApplying: Boolean) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        cleanupOldApks()
        val finalFile = File(updatesDir, info.fileName)

        // Step 1: Attempt delta patch first when compatible
        val canTryPatch = !info.patchDownloadUrl.isNullOrBlank() &&
            info.patchFromVersionCode == BuildConfig.VERSION_CODE &&
            info.patchSizeBytes > 0L

        if (canTryPatch) {
            val patchFile = File(updatesDir, "update.patch")
            val dlResult = streamDownload(info.patchDownloadUrl!!, patchFile, info.patchSizeBytes) { pct, done, total ->
                onProgress(pct, done, total, true, false)
            }
            if (dlResult.isSuccess) {
                onProgress(100, info.patchSizeBytes, info.patchSizeBytes, true, true)
                val patchOutcome = DeltaPatcher.applyPatch(
                    context = context,
                    patchFile = patchFile,
                    outputApk = finalFile,
                    expectedVersionCode = BuildConfig.VERSION_CODE
                )
                runCatching { patchFile.delete() }
                if (patchOutcome is DeltaPatcher.PatchResult.Success) {
                    return@withContext Result.success(patchOutcome.apkFile)
                }
            } else {
                runCatching { patchFile.delete() }
            }
        }

        // Step 2: Seamless fallback to full APK download
        if (!info.apkDownloadUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("invalid_update"))
        }
        streamDownload(info.apkDownloadUrl, finalFile, info.apkSizeBytes) { pct, done, total ->
            onProgress(pct, done, total, false, false)
        }
    }

    private fun streamDownload(
        url: String,
        targetFile: File,
        fallbackTotalBytes: Long,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> {
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "VeloApp/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("download_http_error"))
                }
                val body = response.body ?: return Result.failure(IllegalStateException("empty_body"))
                val total = if (body.contentLength() > 0L) body.contentLength() else fallbackTotalBytes

                var downloaded = 0L
                var lastPercent = -1
                val buffer = ByteArray(32 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                            if (pct != lastPercent) {
                                lastPercent = pct
                                onProgress(pct, downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                onProgress(100, downloaded, maxOf(total, downloaded))
                Result.success(targetFile)
            }
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            Result.failure(t)
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun triggerInstaller(apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() <= 0L) return false
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun isNewerVersion(
        remoteName: String,
        remoteCode: Int?,
        currentName: String,
        currentCode: Int
    ): Boolean {
        val cmp = compareSemver(remoteName, currentName)
        if (cmp > 0) return true
        if (cmp < 0) return false
        return remoteCode != null && remoteCode > currentCode
    }

    private fun compareSemver(a: String, b: String): Int {
        val aParts = a.split('.').map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val bParts = b.split('.').map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val av = aParts.getOrElse(i) { 0 }
            val bv = bParts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    private fun deriveVersionCode(versionName: String): Int? {
        val parts = versionName.split('.').map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() }
        val major = parts.getOrNull(0) ?: return null
        val minor = parts.getOrNull(1) ?: 0
        return major * 1000 + minor
    }

    private fun parseEmbeddedVersionCode(body: String?): Int? {
        if (body.isNullOrBlank()) return null
        val match = Regex("versionCode\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(body)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun sanitizeReleaseNotes(raw: String?): String {
        if (raw.isNullOrBlank()) return "Performance improvements and bug fixes."
        val gitPrefixRegex = Regex("^(feat|fix|ci|chore|refactor|perf|docs|style|test|build)(\\([^)]*\\))?!?:\\s*", RegexOption.IGNORE_CASE)
        val cleaned = raw
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
            .lines()
            .map { it.trim() }
            .filter { line ->
                val lower = line.lowercase(Locale.ROOT)
                line.isNotBlank() &&
                    !line.startsWith("<!--") &&
                    !lower.contains("github.com") &&
                    !lower.startsWith("package (") &&
                    !lower.startsWith("package:") &&
                    !lower.startsWith("smart update patch:") &&
                    !lower.startsWith("delta patch:") &&
                    !lower.startsWith("versioncode:")
            }
            .map { line ->
                val withoutBullet = line.removePrefix("-").removePrefix("•").removePrefix("*").trim()
                val withoutPrefix = withoutBullet.replace(gitPrefixRegex, "").trim()
                withoutPrefix.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
            }
            .filter { it.isNotBlank() }
            .take(8)
            .joinToString("\n")
        return cleaned.ifBlank { "Performance improvements and bug fixes." }
    }
}
