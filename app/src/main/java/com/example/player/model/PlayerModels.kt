package com.example.player.model

import androidx.compose.runtime.Immutable

@Immutable
data class Track(
    val id: String,
    val path: String = "",
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val artworkPath: String? = null,
    val sizeBytes: Long = 0L,
    val trackNumber: Int = 0,
    val albumId: Long? = null,
) {
    val formattedDuration: String
        get() {
            val mins = durationSec / 60
            val secs = durationSec % 60
            return "%d:%02d".format(mins, secs)
        }
}

@Immutable
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String>,
)

@Immutable
data class AlbumSummary(
    val name: String,
    val artist: String,
    val trackCount: Int,
)

@Immutable
data class ArtistSummary(
    val name: String,
    val albumCount: Int,
    val trackCount: Int,
)

enum class RepeatMode { OFF, ALL, ONE }

@Immutable
data class PlayerState(
    val queue: List<Track> = emptyList(),
    val originalQueue: List<Track> = emptyList(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val isScrubMode: Boolean = false,
) {
    val currentTrack: Track?
        get() = queue.getOrNull(index)

    val effectiveDurationMs: Int
        get() = when {
            durationMs > 0 -> durationMs
            currentTrack != null && currentTrack!!.durationSec > 0 -> currentTrack!!.durationSec * 1000
            else -> 0
        }

    val progressFraction: Float
        get() = if (effectiveDurationMs > 0) {
            (positionMs.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val positionSec: Int
        get() = (positionMs / 1000).coerceAtLeast(0)

    val remainingSec: Int
        get() = ((effectiveDurationMs - positionMs) / 1000).coerceAtLeast(0)
}

enum class WheelZone(val label: String) {
    MENU("MENU"),
    NEXT("NEXT"),
    PLAY_PAUSE("PLAY/PAUSE"),
    PREV("PREV"),
    SELECT("SELECT"),
}

@Immutable
data class WheelScrollFeedback(
    val direction: Int = 0, // +1 clockwise, -1 counter-clockwise
    val multiplier: Int = 1,
    val angleRad: Float = 0f,
    val isRotating: Boolean = false,
)

/**
 * Pure query helpers over any list of [Track]s and [Playlist]s (used by real local library).
 */
object LibraryQueries {
    fun allSongs(tracks: List<Track>): List<Track> =
        tracks.sortedBy { it.title.lowercase() }

    fun allArtists(tracks: List<Track>): List<ArtistSummary> =
        tracks
            .groupBy { it.artist }
            .map { (artist, group) ->
                ArtistSummary(
                    name = artist,
                    albumCount = group.map { it.album }.distinct().size,
                    trackCount = group.size,
                )
            }
            .sortedBy { it.name.lowercase() }

    fun allAlbums(tracks: List<Track>): List<AlbumSummary> =
        tracks
            .groupBy { it.album to it.artist }
            .map { (key, group) ->
                AlbumSummary(
                    name = key.first,
                    artist = key.second,
                    trackCount = group.size,
                )
            }
            .sortedBy { it.name.lowercase() }

    fun albumsByArtist(tracks: List<Track>, artistName: String): List<AlbumSummary> =
        allAlbums(tracks).filter { it.artist == artistName }

    fun tracksByAlbum(tracks: List<Track>, albumName: String, artistName: String): List<Track> =
        tracks.filter { it.album == albumName && it.artist == artistName }

    fun tracksByArtist(tracks: List<Track>, artistName: String): List<Track> =
        tracks.filter { it.artist == artistName }

    fun tracksForPlaylist(
        tracks: List<Track>,
        playlists: List<Playlist>,
        playlistId: String,
    ): List<Track> {
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return emptyList()
        val byId = tracks.associateBy { it.id }
        return playlist.trackIds.mapNotNull { byId[it] }
    }
}
