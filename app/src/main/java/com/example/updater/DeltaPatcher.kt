package com.example.updater

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Pure-Kotlin applier for VLP1 binary delta patches.
 * Reconstructs the exact new signed APK bit-for-bit (preserving zipalign and v2/v3/v4 signatures)
 * directly from the installed base APK (`context.applicationInfo.sourceDir`), then verifies SHA-256.
 */
object DeltaPatcher {

    private const val MAGIC = "VLP1"
    private const val OP_END = 0
    private const val OP_COPY = 1
    private const val OP_ADD = 2
    private const val IO_BUFFER = 64 * 1024

    sealed interface PatchResult {
        data class Success(val apkFile: File) : PatchResult
        data class Failure(val reason: String) : PatchResult
    }

    suspend fun applyPatch(
        context: Context,
        patchFile: File,
        outputApk: File,
        expectedVersionCode: Int
    ): PatchResult = withContext(Dispatchers.IO) {
        val baseApkPath = context.applicationInfo?.sourceDir
            ?: return@withContext PatchResult.Failure("missing_base")
        val baseApk = File(baseApkPath)
        if (!baseApk.exists() || !patchFile.exists() || patchFile.length() < 52L) {
            return@withContext PatchResult.Failure("missing_files")
        }

        val tempOut = File(outputApk.parentFile, "${outputApk.name}.patching")
        if (tempOut.exists()) tempOut.delete()

        return@withContext try {
            val digest = MessageDigest.getInstance("SHA-256")
            var writtenTotal = 0L
            val expectedSize: Long
            val expectedSha: ByteArray

            FileInputStream(patchFile).use { fis ->
                val rawHeader = DataInputStream(BufferedInputStream(fis, IO_BUFFER))
                val magicBytes = ByteArray(4)
                rawHeader.readFully(magicBytes)
                if (String(magicBytes, Charsets.US_ASCII) != MAGIC) {
                    return@withContext PatchResult.Failure("bad_magic")
                }

                val fromVersionCode = rawHeader.readInt()
                rawHeader.readInt() // toVersionCode
                expectedSize = rawHeader.readLong()
                expectedSha = ByteArray(32)
                rawHeader.readFully(expectedSha)

                if (fromVersionCode != expectedVersionCode || expectedSize <= 0L) {
                    return@withContext PatchResult.Failure("version_mismatch")
                }

                RandomAccessFile(baseApk, "r").use { raf ->
                    GZIPInputStream(rawHeader, IO_BUFFER).use { gz ->
                        val dis = DataInputStream(BufferedInputStream(gz, IO_BUFFER))
                        BufferedOutputStream(FileOutputStream(tempOut), IO_BUFFER).use { out ->
                            val buf = ByteArray(IO_BUFFER)
                            while (true) {
                                val op = dis.read()
                                if (op == -1 || op == OP_END) break
                                when (op) {
                                    OP_COPY -> {
                                        val srcOffset = dis.readLong()
                                        var remaining = dis.readInt()
                                        if (srcOffset < 0L || remaining < 0 || srcOffset + remaining > raf.length()) {
                                            return@withContext PatchResult.Failure("copy_bounds")
                                        }
                                        raf.seek(srcOffset)
                                        while (remaining > 0) {
                                            val toRead = minOf(remaining, buf.size)
                                            val read = raf.read(buf, 0, toRead)
                                            if (read <= 0) {
                                                return@withContext PatchResult.Failure("copy_eof")
                                            }
                                            out.write(buf, 0, read)
                                            digest.update(buf, 0, read)
                                            writtenTotal += read
                                            remaining -= read
                                        }
                                    }
                                    OP_ADD -> {
                                        var remaining = dis.readInt()
                                        if (remaining < 0) {
                                            return@withContext PatchResult.Failure("add_bounds")
                                        }
                                        while (remaining > 0) {
                                            val toRead = minOf(remaining, buf.size)
                                            val read = dis.read(buf, 0, toRead)
                                            if (read <= 0) {
                                                return@withContext PatchResult.Failure("add_eof")
                                            }
                                            out.write(buf, 0, read)
                                            digest.update(buf, 0, read)
                                            writtenTotal += read
                                            remaining -= read
                                        }
                                    }
                                    else -> return@withContext PatchResult.Failure("bad_opcode")
                                }
                            }
                            out.flush()
                        }
                    }
                }
            }

            val actualSha = digest.digest()
            if (writtenTotal != expectedSize || !actualSha.contentEquals(expectedSha)) {
                tempOut.delete()
                return@withContext PatchResult.Failure("verify_failed")
            }

            if (outputApk.exists()) outputApk.delete()
            if (!tempOut.renameTo(outputApk)) {
                tempOut.copyTo(outputApk, overwrite = true)
                tempOut.delete()
            }
            PatchResult.Success(outputApk)
        } catch (_: Throwable) {
            runCatching { tempOut.delete() }
            PatchResult.Failure("exception")
        }
    }
}
