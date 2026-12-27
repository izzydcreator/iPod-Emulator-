package com.example.player.ui

import androidx.compose.runtime.Immutable
import com.example.player.provider.DownloadQueueState
import com.example.player.provider.RemotePlaylist
import com.example.player.provider.RemoteTrack

@Immutable
data class OnlineUiState(
    val providerId: String = "jamendo",
    val providerName: String = "Jamendo",
    val isBrowsing: Boolean = false,
    val browsePlaylists: List<RemotePlaylist> = emptyList(),
    val browseError: String? = null,
    val browseLoadedOnce: Boolean = false,
    val isSearchOverlayOpen: Boolean = false,
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val searchResults: List<RemoteTrack> = emptyList(),
    val searchPage: Int = 0,
    val searchHasMore: Boolean = false,
    val searchError: String? = null,
    val searchExecutedOnce: Boolean = false,
    val clientIdDiagnostic: String = "",
    val downloadQueue: DownloadQueueState = DownloadQueueState(),
)
