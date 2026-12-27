package com.example.player.data

import com.example.player.model.Track
import java.util.UUID

data class ScanSummary(
    val totalFound: Int,
    val addedCount: Int,
    val skippedDuplicateCount: Int,
    val removedMissingCount: Int,
    val updatedTracks: List<Track>,
) {
    fun summaryMessage(): String {
        val parts = buildList {
            add("Added $addedCount ${if (addedCount == 1) "song" else "songs"}")
            add("skipped $skippedDuplicateCount ${if (skippedDuplicateCount == 1) "duplicate" else "duplicates"}")
            if (removedMissingCount > 0) {
                add("removed $removedMissingCount missing")
            }
        }
        return parts.joinToString(", ")
    }
}

data class ScanMergeResult(
    val addedTracks: List<Track>,
    val skippedDuplicates: Int,
    val removedMissingCount: Int,
    val mergedTracks: List<Track>,
)

/**
 * Pure deduplication and merge logic for scanned device audio files.
 * Deduplicates by exact URI first, then by normalized (title, artist, durationSec, sizeBytes).
 * Leaves Jamendo-imported and SAF-imported file tracks completely untouched.
 */
object ScanDeduplicator {

    fun fingerprint(title: String, artist: String, durationSec: Int, sizeBytes: Long): String {
        val normTitle = title.trim().lowercase()
        val normArtist = artist.trim().lowercase()
        return "$normTitle|$normArtist|$durationSec|$sizeBytes"
    }

    fun merge(
        existingTracks: List<Track>,
        scannedFiles: List<ScannedAudioFile>,
        artResolver: (Long?) -> String? = { null },
        idGenerator: (ScannedAudioFile) -> String = { file ->
            "scan-${UUID.nameUUIDFromBytes(file.uri.toByteArray()).toString().take(12)}"
        },
        pruneMissingContentUris: Boolean = false,
        contentUriExists: (String) -> Boolean = { true },
    ): ScanMergeResult {
        val keptExisting = if (pruneMissingContentUris) {
            existingTracks.filter { track ->
                if (track.path.startsWith("content://")) {
                    contentUriExists(track.path)
                } else {
                    // Never prune local SAF or Jamendo-downloaded files during a device scan
                    true
                }
            }
        } else {
            existingTracks
        }
        val removedMissing = existingTracks.size - keptExisting.size

        val seenUris = keptExisting.map { it.path }.toMutableSet()
        val seenFingerprintsWithSize = keptExisting
            .filter { it.sizeBytes > 0L }
            .map { fingerprint(it.title, it.artist, it.durationSec, it.sizeBytes) }
            .toMutableSet()
        val seenBasicFingerprints = keptExisting
            .map { "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}|${it.durationSec}" }
            .toMutableSet()

        val added = mutableListOf<Track>()
        var skipped = 0

        for (file in scannedFiles) {
            if (file.uri in seenUris) {
                skipped++
                continue
            }

            val fullFp = fingerprint(file.title, file.artist, file.durationSec, file.sizeBytes)
            val basicFp = "${file.title.trim().lowercase()}|${file.artist.trim().lowercase()}|${file.durationSec}"

            val isDuplicate = when {
                file.sizeBytes > 0L && fullFp in seenFingerprintsWithSize -> true
                // Matches existing track imported without recorded size (e.g., older SAF/Jamendo index entry)
                basicFp in seenBasicFingerprints && keptExisting.any {
                    it.sizeBytes == 0L &&
                        "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}|${it.durationSec}" == basicFp
                } -> true
                else -> false
            }

            if (isDuplicate) {
                skipped++
                continue
            }

            val artworkPath = artResolver(file.albumId)
            val track = Track(
                id = idGenerator(file),
                path = file.uri,
                title = file.title,
                artist = file.artist,
                album = file.album,
                durationSec = file.durationSec,
                artworkPath = artworkPath,
                sizeBytes = file.sizeBytes,
                trackNumber = file.trackNumber,
                albumId = file.albumId,
            )
            added.add(track)
            seenUris.add(file.uri)
            if (file.sizeBytes > 0L) {
                seenFingerprintsWithSize.add(fullFp)
            }
            seenBasicFingerprints.add(basicFp)
        }

        return ScanMergeResult(
            addedTracks = added,
            skippedDuplicates = skipped,
            removedMissingCount = removedMissing,
            mergedTracks = keptExisting + added,
        )
    }
}
