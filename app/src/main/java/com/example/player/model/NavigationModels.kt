package com.example.player.model

import androidx.compose.runtime.Immutable

/**
 * Explicit stack-based navigation destinations for the LCD screen.
 * Now Playing is intentionally modeled as a modal overlay flag, NOT a stack entry.
 */
sealed interface ScreenRoute {
    val stackKey: String
    val title: String

    data object Main : ScreenRoute {
        override val stackKey = "main"
        override val title = "ClickDeck"
    }

    data object Music : ScreenRoute {
        override val stackKey = "music"
        override val title = "Music"
    }

    data object Songs : ScreenRoute {
        override val stackKey = "songs"
        override val title = "Songs"
    }

    data object Artists : ScreenRoute {
        override val stackKey = "artists"
        override val title = "Artists"
    }

    data class ArtistDetail(val artistName: String) : ScreenRoute {
        override val stackKey = "artist:${artistName.lowercase().replace(' ', '_')}"
        override val title = artistName
    }

    data object Albums : ScreenRoute {
        override val stackKey = "albums"
        override val title = "Albums"
    }

    data class AlbumDetail(val albumName: String, val artistName: String) : ScreenRoute {
        override val stackKey = "album:${albumName.lowercase().replace(' ', '_')}"
        override val title = albumName
    }

    data object Playlists : ScreenRoute {
        override val stackKey = "playlists"
        override val title = "Playlists"
    }

    data class PlaylistDetail(val playlistId: String, val playlistName: String) : ScreenRoute {
        override val stackKey = "playlist:$playlistId"
        override val title = playlistName
    }

    data object Settings : ScreenRoute {
        override val stackKey = "settings"
        override val title = "Settings"
    }

    data object About : ScreenRoute {
        override val stackKey = "about"
        override val title = "About"
    }

    data object Online : ScreenRoute {
        override val stackKey = "online"
        override val title = "Online"
    }

    data object OnlineBrowse : ScreenRoute {
        override val stackKey = "online_browse"
        override val title = "Browse Online"
    }

    data class OnlinePlaylistDetail(val playlistId: String, val playlistName: String) : ScreenRoute {
        override val stackKey = "online_pl:$playlistId"
        override val title = playlistName
    }

    data object OnlineSearch : ScreenRoute {
        override val stackKey = "online_search"
        override val title = "Search Online"
    }

    data object DownloadQueue : ScreenRoute {
        override val stackKey = "downloads"
        override val title = "Downloading…"
    }

    data object DeviceScan : ScreenRoute {
        override val stackKey = "device_scan"
        override val title = "Scan Device"
    }
}

enum class MenuIcon {
    MUSIC,
    SONGS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    SHUFFLE,
    NOW_PLAYING,
    SETTINGS,
    INFO,
    TRACK,
    IMPORT,
    ONLINE,
    SEARCH,
    DOWNLOAD,
    SCAN,
}

sealed interface MenuAction {
    data class Push(val route: ScreenRoute) : MenuAction
    data class StartPlayback(val queue: List<Track>, val startIndex: Int) : MenuAction
    data object OpenNowPlaying : MenuAction
    data object ImportAudio : MenuAction
    data object StartDeviceScan : MenuAction
    data object ToggleClickSound : MenuAction
    data object ToggleHaptics : MenuAction
    data class ShowInfo(val message: String) : MenuAction
    data object OpenOnlineSearch : MenuAction
    data object RefreshOnlineBrowse : MenuAction
    data object LoadMoreOnlineSearch : MenuAction
    data class DownloadAndPlay(val remoteTrackId: String) : MenuAction
    data class RetryDownload(val remoteTrackId: String) : MenuAction
}

@Immutable
data class MenuItem(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val trailingText: String? = null,
    val icon: MenuIcon? = null,
    val showChevron: Boolean = true,
    val progress: Float? = null,
    val isFailed: Boolean = false,
    val action: MenuAction,
)

@Immutable
data class NavStackEntry(
    val route: ScreenRoute,
    val selectedIndex: Int = 0,
)

enum class NavDirection { PUSH, POP, NONE }
