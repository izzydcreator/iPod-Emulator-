package com.example.player.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Metadata record discovered from the device's [MediaStore.Audio.Media] index.
 */
data class ScannedAudioFile(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val trackNumber: Int,
    val albumId: Long?,
    val sizeBytes: Long,
    val displayName: String,
    val mimeType: String? = null,
) {
    val durationSec: Int
        get() = (durationMs / 1000L).toInt().coerceAtLeast(0)
}

interface AudioScanner {
    suspend fun scanAudioFiles(onFoundCount: (Int) -> Unit = {}): List<ScannedAudioFile>
    fun cacheAlbumArt(albumId: Long?): String? = null
    fun uriExists(uriString: String): Boolean = true
}

object DeviceAudioPermissions {
    fun requiredPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
}

/**
 * Pure filtering rules shared by [MediaStoreAudioScanner] and JVM unit tests.
 */
object AudioScanFilters {
    const val MIN_DURATION_MS = 5_000L

    val SUPPORTED_MIME_TYPES = setOf(
        "audio/mpeg",
        "audio/mp3",
        "audio/mp4",
        "audio/x-m4a",
        "audio/m4a",
        "audio/wav",
        "audio/x-wav",
        "audio/wave",
        "audio/flac",
        "audio/x-flac",
        "audio/ogg",
        "application/ogg",
        "audio/aac",
        "audio/vorbis",
    )

    val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a", "wav", "flac", "ogg", "aac")

    fun isSupportedAudio(mimeType: String?, displayName: String): Boolean {
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        if (!normalizedMime.isNullOrEmpty() && normalizedMime in SUPPORTED_MIME_TYPES) {
            return true
        }
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_EXTENSIONS
    }

    fun isValidTrack(durationMs: Long, sizeBytes: Long, mimeType: String?, displayName: String): Boolean {
        if (durationMs < MIN_DURATION_MS) return false
        if (sizeBytes <= 0L) return false
        return isSupportedAudio(mimeType, displayName)
    }

    fun normalizeTag(raw: String?, fallback: String): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed.isEmpty() || trimmed.equals("<unknown>", ignoreCase = true)) {
            fallback
        } else {
            trimmed
        }
    }
}

/**
 * Native Kotlin scanner querying [MediaStore.Audio.Media] directly without filesystem recursion.
 * Resolves and caches album artwork into app-private storage (`filesDir/library_art`).
 */
class MediaStoreAudioScanner(
    private val context: Context,
) : AudioScanner {

    private val artDir: File = File(context.filesDir, "library_art").apply { mkdirs() }
    private val albumArtCache = mutableMapOf<Long, String?>()

    override suspend fun scanAudioFiles(
        onFoundCount: (Int) -> Unit,
    ): List<ScannedAudioFile> = withContext(Dispatchers.IO) {
        val results = mutableListOf<ScannedAudioFile>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} IS NOT NULL"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        val cursor = runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder,
            )
        }.getOrNull() ?: return@withContext emptyList()

        cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val durCol = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val trackCol = c.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val albumIdCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val sizeCol = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val nameCol = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val mimeCol = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val durationMs = if (durCol >= 0) c.getLong(durCol) else 0L
                val sizeBytes = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                val displayName = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
                val mimeType = if (mimeCol >= 0) c.getString(mimeCol) else null

                if (!AudioScanFilters.isValidTrack(durationMs, sizeBytes, mimeType, displayName)) {
                    continue
                }

                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    id,
                ).toString()

                val (fallbackTitle, fallbackArtist) = if (displayName.isNotBlank()) {
                    TrackMetadataParser.parseFilenameFallback(displayName)
                } else {
                    "Untitled" to null
                }

                val rawTitle = if (titleCol >= 0) c.getString(titleCol) else null
                val rawArtist = if (artistCol >= 0) c.getString(artistCol) else null
                val rawAlbum = if (albumCol >= 0) c.getString(albumCol) else null
                val rawTrackNum = if (trackCol >= 0) c.getInt(trackCol) else 0
                val trackNum = if (rawTrackNum >= 1000) rawTrackNum % 1000 else rawTrackNum.coerceAtLeast(0)
                val albumId = if (albumIdCol >= 0 && !c.isNull(albumIdCol)) {
                    c.getLong(albumIdCol).takeIf { it > 0L }
                } else {
                    null
                }

                results.add(
                    ScannedAudioFile(
                        uri = contentUri,
                        title = AudioScanFilters.normalizeTag(rawTitle, fallbackTitle),
                        artist = AudioScanFilters.normalizeTag(rawArtist, fallbackArtist ?: "Unknown Artist"),
                        album = AudioScanFilters.normalizeTag(rawAlbum, "Unknown Album"),
                        durationMs = durationMs,
                        trackNumber = trackNum,
                        albumId = albumId,
                        sizeBytes = sizeBytes,
                        displayName = displayName.ifBlank { "${AudioScanFilters.normalizeTag(rawTitle, fallbackTitle)}" },
                        mimeType = mimeType,
                    ),
                )
                onFoundCount(results.size)
            }
        }
        results
    }

    override fun cacheAlbumArt(albumId: Long?): String? {
        if (albumId == null || albumId <= 0L) return null
        if (albumArtCache.containsKey(albumId)) {
            return albumArtCache[albumId]
        }

        val targetFile = File(artDir, "album_$albumId.jpg")
        if (targetFile.exists() && targetFile.length() > 0L) {
            albumArtCache[albumId] = targetFile.absolutePath
            return targetFile.absolutePath
        }

        val savedPath = runCatching {
            val bitmap = loadAlbumBitmap(albumId) ?: return@runCatching null
            val scaled = scaleBitmapIfNeeded(bitmap, MAX_ART_PX)
            FileOutputStream(targetFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
            }
            if (scaled !== bitmap) bitmap.recycle()
            scaled.recycle()
            targetFile.absolutePath
        }.getOrNull()

        albumArtCache[albumId] = savedPath
        return savedPath
    }

    override fun uriExists(uriString: String): Boolean {
        if (!uriString.startsWith("content://")) {
            return File(uriString).exists()
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(uriString), "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    private fun loadAlbumBitmap(albumId: Long): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val albumUri = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId)
            val thumb = runCatching {
                context.contentResolver.loadThumbnail(albumUri, Size(MAX_ART_PX, MAX_ART_PX), null)
            }.getOrNull()
            if (thumb != null) return thumb
        }

        val legacyUri = ContentUris.withAppendedId(LEGACY_ALBUM_ART_URI, albumId)
        return runCatching {
            context.contentResolver.openInputStream(legacyUri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
    }

    private fun scaleBitmapIfNeeded(decoded: Bitmap, maxEdgePx: Int): Bitmap {
        val maxEdge = maxOf(decoded.width, decoded.height)
        if (maxEdge <= maxEdgePx) return decoded
        val ratio = maxEdgePx.toFloat() / maxEdge.toFloat()
        val w = (decoded.width * ratio).toInt().coerceAtLeast(1)
        val h = (decoded.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(decoded, w, h, true)
    }

    companion object {
        private const val MAX_ART_PX = 384
        private val LEGACY_ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
    }
}
