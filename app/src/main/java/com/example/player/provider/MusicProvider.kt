package com.example.player.provider

import androidx.compose.runtime.Immutable
import com.example.player.model.Track

/**
 * External catalog track metadata prior to downloading into app-private storage.
 * Once downloaded, it becomes a standard local [Track] inside `library.json`.
 */
@Immutable
data class RemoteTrack(
    val id: String,
    val providerId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val audioUrl: String,
    val artworkUrl: String? = null,
) {
    val formattedDuration: String
        get() {
            val mins = durationSec / 60
            val secs = durationSec % 60
            return "%d:%02d".format(mins, secs)
        }
}

@Immutable
data class RemotePlaylist(
    val id: String,
    val providerId: String,
    val name: String,
    val description: String = "",
    val tracks: List<RemoteTrack>,
)

@Immutable
data class BrowseResult(
    val playlists: List<RemotePlaylist>,
)

/**
 * Swappable content-source abstraction so external catalogs only populate the
 * local library index without leaking into the player engine or navigation stack.
 */
interface MusicProvider {
    val id: String
    val name: String

    suspend fun search(query: String, page: Int = 0): Result<List<RemoteTrack>>
    suspend fun browse(): Result<BrowseResult>
    suspend fun download(
        track: RemoteTrack,
        onProgress: (Float) -> Unit = {},
    ): Result<Track>
}

class ProviderRegistry(
    providers: List<MusicProvider>,
) {
    private val byId = providers.associateBy { it.id }

    fun all(): List<MusicProvider> = byId.values.toList()
    fun get(id: String): MusicProvider? = byId[id]
}
