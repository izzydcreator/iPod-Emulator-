package com.example.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.player.model.Playlist
import com.example.player.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

data class ImportResult(
    val importedCount: Int,
    val skippedDuplicateCount: Int,
    val unsupportedCount: Int,
    val failedCount: Int,
    val updatedTracks: List<Track>,
) {
    fun summaryMessage(): String {
        val parts = buildList {
            if (importedCount > 0) {
                add("Imported $importedCount ${if (importedCount == 1) "track" else "tracks"}")
            }
            if (skippedDuplicateCount > 0) add("$skippedDuplicateCount duplicate")
            if (unsupportedCount > 0) add("$unsupportedCount unsupported")
            if (failedCount > 0) add("$failedCount failed")
        }
        return if (parts.isEmpty()) "No files selected" else parts.joinToString(" • ")
    }
}

data class LibraryIndex(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
)

/**
 * Pure JSON codec for library.json so persistence can be unit tested on the JVM.
 */
object LibraryIndexCodec {
    fun encode(index: LibraryIndex): String {
        val root = JSONObject()
        val tracksArray = JSONArray()
        index.tracks.forEach { t ->
            tracksArray.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("path", t.path)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("durationSec", t.durationSec)
                    if (t.artworkPath != null) put("artworkPath", t.artworkPath)
                    else put("artworkPath", JSONObject.NULL)
                    put("sizeBytes", t.sizeBytes)
                    put("trackNumber", t.trackNumber)
                    if (t.albumId != null) put("albumId", t.albumId)
                    else put("albumId", JSONObject.NULL)
                },
            )
        }
        val playlistsArray = JSONArray()
        index.playlists.forEach { p ->
            val ids = JSONArray()
            p.trackIds.forEach { ids.put(it) }
            playlistsArray.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("trackIds", ids)
                },
            )
        }
        root.put("tracks", tracksArray)
        root.put("playlists", playlistsArray)
        return root.toString(2)
    }

    fun decode(rawJson: String): LibraryIndex {
        if (rawJson.isBlank()) return LibraryIndex()
        val root = JSONObject(rawJson)
        val tracksArray = root.optJSONArray("tracks") ?: JSONArray()
        val tracks = buildList {
            for (i in 0 until tracksArray.length()) {
                val obj = tracksArray.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val path = obj.optString("path").takeIf { it.isNotBlank() } ?: continue
                val art = obj.optString("artworkPath").takeIf { it.isNotBlank() && it != "null" }
                add(
                    Track(
                        id = id,
                        path = path,
                        title = obj.optString("title").ifBlank { "Untitled" },
                        artist = obj.optString("artist").ifBlank { "Unknown Artist" },
                        album = obj.optString("album").ifBlank { "Unknown Album" },
                        durationSec = obj.optInt("durationSec", 0).coerceAtLeast(0),
                        artworkPath = art,
                        sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                        trackNumber = obj.optInt("trackNumber", 0).coerceAtLeast(0),
                        albumId = if (obj.has("albumId") && !obj.isNull("albumId")) {
                            obj.optLong("albumId").takeIf { it > 0L }
                        } else null,
                    ),
                )
            }
        }
        val playlistsArray = root.optJSONArray("playlists") ?: JSONArray()
        val playlists = buildList {
            for (i in 0 until playlistsArray.length()) {
                val obj = playlistsArray.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").ifBlank { "Playlist" }
                val idsJson = obj.optJSONArray("trackIds") ?: JSONArray()
                val ids = buildList {
                    for (j in 0 until idsJson.length()) {
                        idsJson.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
                add(Playlist(id = id, name = name, trackIds = ids))
            }
        }
        return LibraryIndex(tracks = tracks, playlists = playlists)
    }

    /**
     * Filters out tracks whose backing audio file is missing on disk.
     * Clears dangling artwork paths when the image file no longer exists.
     */
    fun reconcileMissing(
        tracks: List<Track>,
        fileExists: (String) -> Boolean = { path ->
            if (path.startsWith("content://")) true else File(path).exists()
        },
    ): Pair<List<Track>, Int> {
        val kept = tracks
            .filter { fileExists(it.path) }
            .map { track ->
                if (track.artworkPath != null && !fileExists(track.artworkPath)) {
                    track.copy(artworkPath = null)
                } else track
            }
        return kept to (tracks.size - kept.size)
    }
}

interface LibraryStore {
    suspend fun loadAndReconcile(): Pair<LibraryIndex, Int>
    suspend fun importAudioUris(uris: List<Uri>): ImportResult
    suspend fun indexDownloadedFile(
        tempFile: File,
        suggestedId: String,
        extension: String,
        fallbackTitle: String,
        fallbackArtist: String,
        fallbackAlbum: String,
        fallbackDurationSec: Int,
        artworkBytes: ByteArray? = null,
    ): Track? = null
    suspend fun importScannedAudioFiles(
        scanned: List<ScannedAudioFile>,
        artResolver: (Long?) -> String? = { null },
        contentUriExists: (String) -> Boolean = { true },
        pruneMissingContentUris: Boolean = true,
    ): ScanSummary = ScanSummary(scanned.size, 0, scanned.size, 0, emptyList())
}

/**
 * Manages offline audio files & extracted album art in app-private storage,
 * persisted in `filesDir/library.json`. Zero runtime storage permissions required.
 */
class LocalLibraryRepository(private val context: Context) : LibraryStore {

    private val audioDir: File = File(context.filesDir, "library_audio").apply { mkdirs() }
    private val artDir: File = File(context.filesDir, "library_art").apply { mkdirs() }
    private val indexFile: File = File(context.filesDir, "library.json")
    private val tmpIndexFile: File = File(context.filesDir, "library.json.tmp")

    override suspend fun loadAndReconcile(): Pair<LibraryIndex, Int> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            if (indexFile.exists()) indexFile.readText() else ""
        }.getOrDefault("")

        val parsed = runCatching { LibraryIndexCodec.decode(raw) }.getOrDefault(LibraryIndex())
        val (validTracks, removedCount) = LibraryIndexCodec.reconcileMissing(parsed.tracks)
        val artCleared = parsed.tracks.zip(validTracks).any { (old, now) -> old.artworkPath != now.artworkPath }
        val validIds = validTracks.map { it.id }.toSet()
        val reconciledPlaylists = parsed.playlists.map { pl ->
            pl.copy(trackIds = pl.trackIds.filter { it in validIds })
        }
        val reconciled = LibraryIndex(tracks = validTracks, playlists = reconciledPlaylists)

        if (removedCount > 0 || artCleared || !indexFile.exists()) {
            writeIndexAtomically(reconciled)
        }
        reconciled to removedCount
    }

    override suspend fun importAudioUris(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        val (currentIndex, _) = loadAndReconcile()
        val mutableTracks = currentIndex.tracks.toMutableList()

        val existingHashes = mutableTracks.mapNotNull { track ->
            val f = File(track.path)
            if (f.exists()) sha256(f) else null
        }.toMutableSet()

        var imported = 0
        var duplicates = 0
        var unsupported = 0
        var failed = 0

        for (uri in uris) {
            val displayName = queryDisplayName(uri) ?: "audio_track"
            val ext = resolveSupportedExtension(displayName, context.contentResolver.getType(uri))
            if (ext == null) {
                unsupported++
                continue
            }

            val id = "trk-${UUID.randomUUID().toString().take(8)}"
            val destFile = File(audioDir, "$id.$ext")

            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                    true
                } ?: false
            }.getOrDefault(false)

            if (!copied || !destFile.exists() || destFile.length() == 0L) {
                destFile.delete()
                failed++
                continue
            }

            val fileHash = sha256(destFile)
            if (fileHash != null && !existingHashes.add(fileHash)) {
                destFile.delete()
                duplicates++
                continue
            }

            val track = extractMetadataAndArtwork(
                id = id,
                file = destFile,
                rawDisplayName = displayName,
            )
            mutableTracks.add(track)
            imported++
        }

        if (imported > 0) {
            writeIndexAtomically(LibraryIndex(tracks = mutableTracks, playlists = currentIndex.playlists))
        }

        ImportResult(
            importedCount = imported,
            skippedDuplicateCount = duplicates,
            unsupportedCount = unsupported,
            failedCount = failed,
            updatedTracks = mutableTracks,
        )
    }

    override suspend fun indexDownloadedFile(
        tempFile: File,
        suggestedId: String,
        extension: String,
        fallbackTitle: String,
        fallbackArtist: String,
        fallbackAlbum: String,
        fallbackDurationSec: Int,
        artworkBytes: ByteArray?,
    ): Track? = withContext(Dispatchers.IO) {
        if (!tempFile.exists() || tempFile.length() == 0L) {
            tempFile.delete()
            return@withContext null
        }

        val safeExt = extension.lowercase().takeIf { it in SUPPORTED_EXTENSIONS } ?: "mp3"
        val (currentIndex, _) = loadAndReconcile()
        val incomingHash = sha256(tempFile)

        // If the same track audio is already in the local library, reuse it without duplicating.
        if (incomingHash != null) {
            val existing = currentIndex.tracks.firstOrNull { track ->
                val f = File(track.path)
                f.exists() && sha256(f) == incomingHash
            }
            if (existing != null) {
                tempFile.delete()
                return@withContext existing
            }
        }

        val sanitizedId = suggestedId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank {
            "dl-${UUID.randomUUID().toString().take(8)}"
        }
        val destFile = File(audioDir, "$sanitizedId.$safeExt")
        if (destFile.exists()) {
            destFile.delete()
        }
        val moved = tempFile.renameTo(destFile) || runCatching {
            tempFile.copyTo(destFile, overwrite = true)
            tempFile.delete()
            true
        }.getOrDefault(false)

        if (!moved || !destFile.exists() || destFile.length() == 0L) {
            tempFile.delete()
            destFile.delete()
            return@withContext null
        }

        val extracted = extractMetadataAndArtwork(
            id = sanitizedId,
            file = destFile,
            rawDisplayName = "$fallbackArtist - $fallbackTitle.$safeExt",
        )
        val mergedArtwork = extracted.artworkPath ?: artworkBytes?.let { saveScaledArtwork(sanitizedId, it) }
        val finalTrack = extracted.copy(
            title = extracted.title.takeIf { it.isNotBlank() && it != "Untitled" } ?: fallbackTitle.ifBlank { "Untitled" },
            artist = extracted.artist.takeIf { it.isNotBlank() && it != "Unknown Artist" } ?: fallbackArtist.ifBlank { "Unknown Artist" },
            album = extracted.album.takeIf { it.isNotBlank() && it != "Unknown Album" } ?: fallbackAlbum.ifBlank { "Online Library" },
            durationSec = if (extracted.durationSec > 0) extracted.durationSec else fallbackDurationSec.coerceAtLeast(0),
            artworkPath = mergedArtwork,
        )

        val updatedTracks = currentIndex.tracks.filterNot { it.id == finalTrack.id } + finalTrack
        writeIndexAtomically(LibraryIndex(tracks = updatedTracks, playlists = currentIndex.playlists))
        finalTrack
    }

    override suspend fun importScannedAudioFiles(
        scanned: List<ScannedAudioFile>,
        artResolver: (Long?) -> String?,
        contentUriExists: (String) -> Boolean,
        pruneMissingContentUris: Boolean,
    ): ScanSummary = withContext(Dispatchers.IO) {
        val (currentIndex, _) = loadAndReconcile()
        val mergeResult = ScanDeduplicator.merge(
            existingTracks = currentIndex.tracks,
            scannedFiles = scanned,
            artResolver = artResolver,
            pruneMissingContentUris = pruneMissingContentUris,
            contentUriExists = contentUriExists,
        )

        if (mergeResult.addedTracks.isNotEmpty() || mergeResult.removedMissingCount > 0) {
            val validIds = mergeResult.mergedTracks.map { it.id }.toSet()
            val cleanedPlaylists = currentIndex.playlists.map { pl ->
                pl.copy(trackIds = pl.trackIds.filter { it in validIds })
            }
            writeIndexAtomically(LibraryIndex(tracks = mergeResult.mergedTracks, playlists = cleanedPlaylists))
        }

        ScanSummary(
            totalFound = scanned.size,
            addedCount = mergeResult.addedTracks.size,
            skippedDuplicateCount = mergeResult.skippedDuplicates,
            removedMissingCount = mergeResult.removedMissingCount,
            updatedTracks = mergeResult.mergedTracks,
        )
    }

    private fun writeIndexAtomically(index: LibraryIndex) {
        runCatching {
            tmpIndexFile.writeText(LibraryIndexCodec.encode(index))
            if (!tmpIndexFile.renameTo(indexFile)) {
                indexFile.writeText(LibraryIndexCodec.encode(index))
                tmpIndexFile.delete()
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()

    private fun extractMetadataAndArtwork(
        id: String,
        file: File,
        rawDisplayName: String,
    ): Track {
        val (fallbackTitle, fallbackArtist) = TrackMetadataParser.parseFilenameFallback(rawDisplayName)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: fallbackTitle
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                ?: fallbackArtist
                ?: "Unknown Artist"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "Unknown Album"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
            val artPath = retriever.embeddedPicture?.let { bytes ->
                saveScaledArtwork(id, bytes)
            }
            Track(
                id = id,
                path = file.absolutePath,
                title = title,
                artist = artist,
                album = album,
                durationSec = (durationMs / 1000L).toInt().coerceAtLeast(0),
                artworkPath = artPath,
            )
        } catch (_: Exception) {
            Track(
                id = id,
                path = file.absolutePath,
                title = fallbackTitle,
                artist = fallbackArtist ?: "Unknown Artist",
                album = "Unknown Album",
                durationSec = 0,
                artworkPath = null,
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveScaledArtwork(trackId: String, rawBytes: ByteArray): String? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val maxEdge = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        if (maxEdge <= 0) return null

        var sampleSize = 1
        while (maxEdge / sampleSize > MAX_ART_PX * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null

        val scaled = if (maxOf(decoded.width, decoded.height) > MAX_ART_PX) {
            val ratio = MAX_ART_PX.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
            val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val artFile = File(artDir, "$trackId.jpg")
        FileOutputStream(artFile).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        scaled.recycle()
        artFile.absolutePath
    }.getOrNull()

    private fun sha256(file: File): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buf = ByteArray(8192)
            var read = stream.read(buf)
            while (read > 0) {
                md.update(buf, 0, read)
                read = stream.read(buf)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    companion object {
        private const val MAX_ART_PX = 384
        val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a", "wav", "flac", "ogg")

        fun resolveSupportedExtension(displayName: String, mimeType: String?): String? {
            val fromName = displayName.substringAfterLast('.', "").lowercase()
            if (fromName in SUPPORTED_EXTENSIONS) return fromName

            return when (mimeType?.lowercase()) {
                "audio/mpeg", "audio/mp3" -> "mp3"
                "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac" -> "m4a"
                "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
                "audio/flac", "audio/x-flac" -> "flac"
                "audio/ogg", "application/ogg", "audio/vorbis" -> "ogg"
                else -> null
            }
        }
    }
}
