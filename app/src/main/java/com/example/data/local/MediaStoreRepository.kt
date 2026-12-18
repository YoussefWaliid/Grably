package com.example.data.local

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.model.LocalMediaItem
import com.example.data.model.MediaKind
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class MediaStoreRepository(private val context: Context) {

    data class SavedResult(
        val contentUri: String,
        val folderDisplay: String,
        val sizeBytes: Long
    )

    suspend fun saveToMediaStore(
        sourceFile: File,
        title: String,
        kind: MediaKind,
        extension: String
    ): SavedResult? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return@withContext null

        val cleanExt = extension.lowercase().trimStart('.').ifBlank {
            if (kind == MediaKind.AUDIO) "mp3" else "mp4"
        }
        val safeTitle = FormatUtils.sanitizeFileName(title)
        val displayName = "$safeTitle.$cleanExt"
        val mimeType = resolveMimeType(cleanExt, kind)
        val fileSize = sourceFile.length()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection: Uri
            val relativePath: String
            val folderDisplay: String

            if (kind == MediaKind.AUDIO) {
                collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                relativePath = "${Environment.DIRECTORY_MUSIC}/Velo"
                folderDisplay = "Music/Velo"
            } else {
                collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                relativePath = "${Environment.DIRECTORY_DOWNLOADS}/Velo"
                folderDisplay = "Downloads/Velo"
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                if (kind == MediaKind.AUDIO) {
                    put(MediaStore.Audio.Media.TITLE, safeTitle)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                }
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values) ?: return@withContext null
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: run {
                    resolver.delete(uri, null, null)
                    return@withContext null
                }

                val finalizeValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, finalizeValues, null, null)

                return@withContext SavedResult(
                    contentUri = uri.toString(),
                    folderDisplay = folderDisplay,
                    sizeBytes = fileSize
                )
            } catch (_: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                return@withContext null
            }
        } else {
            val baseDir = if (kind == MediaKind.AUDIO) {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            } else {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            }
            val targetDir = File(baseDir, "Velo").apply { mkdirs() }
            var destFile = File(targetDir, displayName)
            var counter = 1
            while (destFile.exists()) {
                destFile = File(targetDir, "${safeTitle}_$counter.$cleanExt")
                counter++
            }
            try {
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(destFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
                val folderDisplay = if (kind == MediaKind.AUDIO) "Music/Velo" else "Downloads/Velo"
                return@withContext SavedResult(
                    contentUri = Uri.fromFile(destFile).toString(),
                    folderDisplay = folderDisplay,
                    sizeBytes = destFile.length()
                )
            } catch (_: Throwable) {
                return@withContext null
            }
        }
    }

    suspend fun loadLibraryItems(completedEntities: List<DownloadEntity>): List<LocalMediaItem> =
        withContext(Dispatchers.IO) {
            val items = mutableListOf<LocalMediaItem>()
            val seenUris = HashSet<String>()

            for (entity in completedEntities) {
                val uriStr = entity.savedUri ?: continue
                if (!seenUris.add(uriStr)) continue
                val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: continue
                if (!isUriAccessible(uri)) continue

                val durationMs = if (entity.durationSeconds > 0L) {
                    entity.durationSeconds * 1000L
                } else {
                    queryDurationMs(uri)
                }

                items.add(
                    LocalMediaItem(
                        id = entity.id,
                        contentUri = uriStr,
                        title = entity.title,
                        displayName = "${entity.title}.${entity.container.lowercase()}",
                        kind = entity.mediaKind,
                        mimeType = resolveMimeType(entity.container, entity.mediaKind),
                        sizeBytes = entity.fileSizeBytes,
                        durationMs = durationMs,
                        dateAddedSec = entity.updatedAt / 1000L,
                        relativeFolder = entity.savedFolder
                            ?: if (entity.mediaKind == MediaKind.AUDIO) "Music/Velo" else "Downloads/Velo",
                        thumbnailUri = entity.thumbnailUrl
                    )
                )
            }

            // Also scan MediaStore Velo subfolders on API 29+ for any files added earlier
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                queryVeloCollection(
                    collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    folderMatch = "Downloads/Velo",
                    kind = MediaKind.VIDEO,
                    seenUris = seenUris,
                    out = items
                )
                queryVeloCollection(
                    collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    folderMatch = "Music/Velo",
                    kind = MediaKind.AUDIO,
                    seenUris = seenUris,
                    out = items
                )
            }

            items.sortedByDescending { it.dateAddedSec }
        }

    suspend fun deleteMediaUri(uriString: String): Boolean = withContext(Dispatchers.IO) {
        return@withContext try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val path = uri.path ?: return@withContext false
                val file = File(path)
                !file.exists() || file.delete()
            } else {
                val deleted = context.contentResolver.delete(uri, null, null)
                deleted > 0 || !isUriAccessible(uri)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun queryVeloCollection(
        collection: Uri,
        folderMatch: String,
        kind: MediaKind,
        seenUris: MutableSet<String>,
        out: MutableList<LocalMediaItem>
    ) {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("%Velo%")

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                args,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(collection, mediaId)
                    val uriStr = uri.toString()
                    if (!seenUris.add(uriStr)) continue

                    val displayName = cursor.getString(nameCol) ?: continue
                    val mime = cursor.getString(mimeCol) ?: resolveMimeType("", kind)
                    val size = cursor.getLong(sizeCol)
                    val dateAdded = cursor.getLong(dateCol)
                    val title = displayName.substringBeforeLast('.')

                    out.add(
                        LocalMediaItem(
                            id = -mediaId,
                            contentUri = uriStr,
                            title = title,
                            displayName = displayName,
                            kind = if (mime.startsWith("audio/")) MediaKind.AUDIO else kind,
                            mimeType = mime,
                            sizeBytes = size,
                            durationMs = 0L,
                            dateAddedSec = dateAdded,
                            relativeFolder = folderMatch,
                            thumbnailUri = null
                        )
                    )
                }
            }
        }
    }

    private fun isUriAccessible(uri: Uri): Boolean {
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return false
                File(path).exists()
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun queryDurationMs(uri: Uri): Long {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val value = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            retriever.release()
            value?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    fun resolveMimeType(ext: String, kind: MediaKind): String {
        return when (ext.lowercase().trimStart('.')) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus" -> "audio/opus"
            "webm" -> if (kind == MediaKind.AUDIO) "audio/webm" else "video/webm"
            "mkv" -> "video/x-matroska"
            "mp4" -> "video/mp4"
            else -> if (kind == MediaKind.AUDIO) "audio/mpeg" else "video/mp4"
        }
    }
}
