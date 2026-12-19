package com.example.data.engine

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight native runner invoking the bundled FFmpeg binary initialized by
 * youtubedl-android for instant -c copy remuxing and local audio conversion.
 */
object FfmpegRunner {
    private const val TAG = "VeloPerf"
    private val activeProcesses = ConcurrentHashMap<String, Process>()

    fun cancel(processKey: String) {
        activeProcesses.remove(processKey)?.let { proc ->
            runCatching { proc.destroy() }
        }
    }

    suspend fun remuxVideoAndAudio(
        context: Context,
        videoFile: File,
        audioFile: File,
        outputFile: File,
        processKey: String
    ): Boolean = withContext(Dispatchers.IO) {
        val copyCmd = listOf(
            "-y", "-loglevel", "error",
            "-i", videoFile.absolutePath,
            "-i", audioFile.absolutePath,
            "-c", "copy",
            "-movflags", "+faststart",
            outputFile.absolutePath
        )
        if (execute(context, copyCmd, processKey)) return@withContext true

        // If container codecs are incompatible with MP4 copy (e.g. Opus in WebM), copy video & encode AAC audio
        outputFile.delete()
        val fallbackCmd = listOf(
            "-y", "-loglevel", "error",
            "-i", videoFile.absolutePath,
            "-i", audioFile.absolutePath,
            "-c:v", "copy",
            "-c:a", "aac",
            "-b:a", "192k",
            "-movflags", "+faststart",
            outputFile.absolutePath
        )
        execute(context, fallbackCmd, processKey)
    }

    suspend fun convertToMp3(
        context: Context,
        inputFile: File,
        outputFile: File,
        bitrateKbps: Int,
        processKey: String
    ): Boolean = withContext(Dispatchers.IO) {
        val kbps = bitrateKbps.coerceIn(64, 320)
        val cmd = listOf(
            "-y", "-loglevel", "error",
            "-i", inputFile.absolutePath,
            "-vn",
            "-c:a", "libmp3lame",
            "-b:a", "${kbps}k",
            outputFile.absolutePath
        )
        execute(context, cmd, processKey)
    }

    suspend fun remuxOrConvertToM4a(
        context: Context,
        inputFile: File,
        outputFile: File,
        bitrateKbps: Int,
        processKey: String
    ): Boolean = withContext(Dispatchers.IO) {
        val ext = inputFile.extension.lowercase(Locale.ROOT)
        if (ext == "m4a" || ext == "aac" || ext == "mp4") {
            val copyCmd = listOf(
                "-y", "-loglevel", "error",
                "-i", inputFile.absolutePath,
                "-vn",
                "-c:a", "copy",
                outputFile.absolutePath
            )
            if (execute(context, copyCmd, processKey)) return@withContext true
            outputFile.delete()
        }
        val kbps = bitrateKbps.coerceIn(64, 320)
        val encodeCmd = listOf(
            "-y", "-loglevel", "error",
            "-i", inputFile.absolutePath,
            "-vn",
            "-c:a", "aac",
            "-b:a", "${kbps}k",
            outputFile.absolutePath
        )
        execute(context, encodeCmd, processKey)
    }

    private fun execute(context: Context, args: List<String>, processKey: String): Boolean {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val ffmpegBin = File(nativeDir, "libffmpeg.so")
        if (!ffmpegBin.exists()) return false

        val packagesDir = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val ldPath = buildList {
            add(File(packagesDir, "ffmpeg/usr/lib").absolutePath)
            add(File(packagesDir, "python/usr/lib").absolutePath)
            add(nativeDir.absolutePath)
            System.getenv("LD_LIBRARY_PATH")?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString(":")

        val command = listOf(ffmpegBin.absolutePath) + args
        val startMs = System.currentTimeMillis()
        var proc: Process? = null
        return try {
            val builder = ProcessBuilder(command).redirectErrorStream(true)
            builder.environment()["LD_LIBRARY_PATH"] = ldPath
            proc = builder.start()
            activeProcesses[processKey] = proc
            // Drain stdout/stderr to prevent pipe buffer deadlocks
            val output = proc.inputStream.bufferedReader().use { it.readText() }
            val exitCode = proc.waitFor()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "FFmpeg exit=$exitCode in ${System.currentTimeMillis() - startMs}ms")
                if (exitCode != 0 && output.isNotBlank()) {
                    Log.d(TAG, "FFmpeg err: ${output.take(300)}")
                }
            }
            exitCode == 0
        } catch (t: Throwable) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "FFmpeg failed: ${t.message}")
            }
            false
        } finally {
            activeProcesses.remove(processKey)
            proc?.destroy()
        }
    }
}
