package com.example.player.ui

import com.example.player.model.LibraryQueries
import com.example.player.model.MenuAction
import com.example.player.model.MenuIcon
import com.example.player.model.MenuItem
import com.example.player.model.PlayerState
import com.example.player.model.Playlist
import com.example.player.model.ScreenRoute
import com.example.player.model.Track

/**
 * Pure menu builder mapping each [ScreenRoute] to its list of [MenuItem] rows
 * backed by the real local library index (`library.json`).
 */
object MenuBuilder {

    fun itemsFor(
        route: ScreenRoute,
        tracks: List<Track>,
        playlists: List<Playlist>,
        playerState: PlayerState,
        stackDepth: Int,
        wheelClicksEnabled: Boolean = false,
        wheelHapticsEnabled: Boolean = true,
        onlineState: OnlineUiState = OnlineUiState(),
    ): List<MenuItem> = when (route) {
        ScreenRoute.Main -> buildMainMenu(tracks, playlists, playerState, onlineState)
        ScreenRoute.Music -> buildMusicMenu(tracks, playlists)
        ScreenRoute.Songs -> buildSongsMenu(tracks)
        ScreenRoute.Artists -> buildArtistsMenu(tracks)
        is ScreenRoute.ArtistDetail -> buildArtistDetailMenu(tracks, route.artistName)
        ScreenRoute.Albums -> buildAlbumsMenu(tracks)
        is ScreenRoute.AlbumDetail -> buildAlbumDetailMenu(tracks, route.albumName, route.artistName)
        ScreenRoute.Playlists -> buildPlaylistsMenu(playlists)
        is ScreenRoute.PlaylistDetail -> buildPlaylistDetailMenu(tracks, playlists, route.playlistId)
        ScreenRoute.Settings -> buildSettingsMenu(tracks, wheelClicksEnabled, wheelHapticsEnabled)
        ScreenRoute.About -> buildAboutMenu(tracks, stackDepth)
        ScreenRoute.Online -> OnlineMenuBuilder.buildOnlineMenu(onlineState)
        ScreenRoute.OnlineBrowse -> OnlineMenuBuilder.buildOnlineBrowseMenu(onlineState)
        is ScreenRoute.OnlinePlaylistDetail -> OnlineMenuBuilder.buildOnlinePlaylistDetailMenu(onlineState, route.playlistId)
        ScreenRoute.OnlineSearch -> OnlineMenuBuilder.buildOnlineSearchMenu(onlineState)
        ScreenRoute.DownloadQueue -> OnlineMenuBuilder.buildDownloadQueueMenu(onlineState.downloadQueue)
        ScreenRoute.DeviceScan -> emptyList()
    }

    private fun buildMainMenu(
        tracks: List<Track>,
        playlists: List<Playlist>,
        playerState: PlayerState,
        onlineState: OnlineUiState,
    ): List<MenuItem> = buildList {
        add(
            MenuItem(
                id = "main_music",
                label = "Music",
                trailingText = if (tracks.isNotEmpty()) "${tracks.size}" else null,
                icon = MenuIcon.MUSIC,
                action = MenuAction.Push(ScreenRoute.Music),
            ),
        )
        add(
            MenuItem(
                id = "main_playlists",
                label = "Playlists",
                trailingText = if (playlists.isNotEmpty()) "${playlists.size}" else null,
                icon = MenuIcon.PLAYLISTS,
                action = MenuAction.Push(ScreenRoute.Playlists),
            ),
        )
        add(
            MenuItem(
                id = "main_import",
                label = "Import Audio",
                subtitle = "mp3, m4a, wav, flac, ogg",
                icon = MenuIcon.IMPORT,
                showChevron = false,
                action = MenuAction.ImportAudio,
            ),
        )
        add(
            MenuItem(
                id = "main_shuffle",
                label = "Shuffle Songs",
                icon = MenuIcon.SHUFFLE,
                showChevron = false,
                action = if (tracks.isNotEmpty()) {
                    MenuAction.StartPlayback(queue = tracks.shuffled(), startIndex = 0)
                } else {
                    MenuAction.ShowInfo("Import audio files first")
                },
            ),
        )
        add(
            MenuItem(
                id = "main_online",
                label = "Online",
                trailingText = if (onlineState.downloadQueue.activeCount > 0) {
                    "${onlineState.downloadQueue.activeCount} dl"
                } else {
                    onlineState.providerName
                },
                icon = MenuIcon.ONLINE,
                action = MenuAction.Push(ScreenRoute.Online),
            ),
        )
        add(
            MenuItem(
                id = "main_settings",
                label = "Settings",
                icon = MenuIcon.SETTINGS,
                action = MenuAction.Push(ScreenRoute.Settings),
            ),
        )
        add(
            MenuItem(
                id = "main_about",
                label = "About",
                icon = MenuIcon.INFO,
                action = MenuAction.Push(ScreenRoute.About),
            ),
        )
        if (playerState.currentTrack != null) {
            add(
                MenuItem(
                    id = "main_now_playing",
                    label = "Now Playing",
                    subtitle = playerState.currentTrack?.title,
                    icon = MenuIcon.NOW_PLAYING,
                    action = MenuAction.OpenNowPlaying,
                ),
            )
        }
    }

    private fun buildMusicMenu(
        tracks: List<Track>,
        playlists: List<Playlist>,
    ): List<MenuItem> = listOf(
        MenuItem(
            id = "music_songs",
            label = "Songs",
            trailingText = "${tracks.size}",
            icon = MenuIcon.SONGS,
            action = MenuAction.Push(ScreenRoute.Songs),
        ),
        MenuItem(
            id = "music_albums",
            label = "Albums",
            trailingText = "${LibraryQueries.allAlbums(tracks).size}",
            icon = MenuIcon.ALBUMS,
            action = MenuAction.Push(ScreenRoute.Albums),
        ),
        MenuItem(
            id = "music_artists",
            label = "Artists",
            trailingText = "${LibraryQueries.allArtists(tracks).size}",
            icon = MenuIcon.ARTISTS,
            action = MenuAction.Push(ScreenRoute.Artists),
        ),
        MenuItem(
            id = "music_playlists",
            label = "Playlists",
            trailingText = "${playlists.size}",
            icon = MenuIcon.PLAYLISTS,
            action = MenuAction.Push(ScreenRoute.Playlists),
        ),
        MenuItem(
            id = "music_scan_device",
            label = "Scan Device",
            subtitle = "Auto-import local audio offline",
            icon = MenuIcon.SCAN,
            action = MenuAction.StartDeviceScan,
        ),
        MenuItem(
            id = "music_import",
            label = "Import Audio",
            icon = MenuIcon.IMPORT,
            showChevron = false,
            action = MenuAction.ImportAudio,
        ),
        MenuItem(
            id = "music_browse_online",
            label = "Browse Online",
            icon = MenuIcon.ONLINE,
            action = MenuAction.Push(ScreenRoute.OnlineBrowse),
        ),
        MenuItem(
            id = "music_search_online",
            label = "Search Online",
            icon = MenuIcon.SEARCH,
            action = MenuAction.Push(ScreenRoute.OnlineSearch),
        ),
    )

    private fun buildSongsMenu(tracks: List<Track>): List<MenuItem> {
        val songs = LibraryQueries.allSongs(tracks)
        if (songs.isEmpty()) return listOf(importPromptItem("songs_import_prompt"))
        return songs.mapIndexed { idx, track ->
            MenuItem(
                id = "song_${track.id}",
                label = track.title,
                subtitle = "${track.artist} — ${track.album}",
                trailingText = if (track.durationSec > 0) track.formattedDuration else null,
                icon = MenuIcon.TRACK,
                showChevron = false,
                action = MenuAction.StartPlayback(queue = songs, startIndex = idx),
            )
        }
    }

    private fun buildArtistsMenu(tracks: List<Track>): List<MenuItem> {
        val artists = LibraryQueries.allArtists(tracks)
        if (artists.isEmpty()) return listOf(importPromptItem("artists_import_prompt"))
        return artists.map { artist ->
            val albumsLabel = if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums"
            val songsLabel = if (artist.trackCount == 1) "1 song" else "${artist.trackCount} songs"
            MenuItem(
                id = "artist_${artist.name}",
                label = artist.name,
                subtitle = "$albumsLabel • $songsLabel",
                icon = MenuIcon.ARTISTS,
                action = MenuAction.Push(ScreenRoute.ArtistDetail(artist.name)),
            )
        }
    }

    private fun buildArtistDetailMenu(tracks: List<Track>, artistName: String): List<MenuItem> {
        val allTracks = LibraryQueries.tracksByArtist(tracks, artistName)
        val albums = LibraryQueries.albumsByArtist(tracks, artistName)
        return buildList {
            if (allTracks.isNotEmpty()) {
                add(
                    MenuItem(
                        id = "artist_all_$artistName",
                        label = "All Songs",
                        trailingText = "${allTracks.size}",
                        icon = MenuIcon.SONGS,
                        showChevron = false,
                        action = MenuAction.StartPlayback(queue = allTracks, startIndex = 0),
                    ),
                )
            }
            albums.forEach { album ->
                add(
                    MenuItem(
                        id = "artist_album_${album.artist}_${album.name}",
                        label = album.name,
                        subtitle = "${album.trackCount} ${if (album.trackCount == 1) "track" else "tracks"}",
                        icon = MenuIcon.ALBUMS,
                        action = MenuAction.Push(
                            ScreenRoute.AlbumDetail(albumName = album.name, artistName = album.artist),
                        ),
                    ),
                )
            }
        }
    }

    private fun buildAlbumsMenu(tracks: List<Track>): List<MenuItem> {
        val albums = LibraryQueries.allAlbums(tracks)
        if (albums.isEmpty()) return listOf(importPromptItem("albums_import_prompt"))
        return albums.map { album ->
            MenuItem(
                id = "album_${album.artist}_${album.name}",
                label = album.name,
                subtitle = album.artist,
                trailingText = "${album.trackCount}",
                icon = MenuIcon.ALBUMS,
                action = MenuAction.Push(
                    ScreenRoute.AlbumDetail(albumName = album.name, artistName = album.artist),
                ),
            )
        }
    }

    private fun buildAlbumDetailMenu(
        tracks: List<Track>,
        albumName: String,
        artistName: String,
    ): List<MenuItem> {
        val albumTracks = LibraryQueries.tracksByAlbum(tracks, albumName, artistName)
        return albumTracks.mapIndexed { idx, track ->
            MenuItem(
                id = "album_track_${track.id}",
                label = track.title,
                subtitle = track.artist,
                trailingText = if (track.durationSec > 0) track.formattedDuration else null,
                icon = MenuIcon.TRACK,
                showChevron = false,
                action = MenuAction.StartPlayback(queue = albumTracks, startIndex = idx),
            )
        }
    }

    private fun buildPlaylistsMenu(playlists: List<Playlist>): List<MenuItem> {
        if (playlists.isEmpty()) {
            return listOf(
                MenuItem(
                    id = "playlists_empty",
                    label = "No Playlists Yet",
                    subtitle = "Imported tracks appear under Songs",
                    icon = MenuIcon.PLAYLISTS,
                    showChevron = false,
                    action = MenuAction.ShowInfo("No local playlists saved in library.json"),
                ),
            )
        }
        return playlists.map { playlist ->
            MenuItem(
                id = "playlist_${playlist.id}",
                label = playlist.name,
                trailingText = "${playlist.trackIds.size}",
                icon = MenuIcon.PLAYLISTS,
                action = MenuAction.Push(
                    ScreenRoute.PlaylistDetail(playlistId = playlist.id, playlistName = playlist.name),
                ),
            )
        }
    }

    private fun buildPlaylistDetailMenu(
        tracks: List<Track>,
        playlists: List<Playlist>,
        playlistId: String,
    ): List<MenuItem> {
        val plTracks = LibraryQueries.tracksForPlaylist(tracks, playlists, playlistId)
        return plTracks.mapIndexed { idx, track ->
            MenuItem(
                id = "pl_track_${playlistId}_${track.id}",
                label = track.title,
                subtitle = track.artist,
                trailingText = if (track.durationSec > 0) track.formattedDuration else null,
                icon = MenuIcon.TRACK,
                showChevron = false,
                action = MenuAction.StartPlayback(queue = plTracks, startIndex = idx),
            )
        }
    }

    private fun buildSettingsMenu(
        tracks: List<Track>,
        wheelClicksEnabled: Boolean,
        wheelHapticsEnabled: Boolean,
    ): List<MenuItem> = listOf(
        MenuItem(
            id = "set_import",
            label = "Import Audio Files",
            trailingText = "${tracks.size}",
            icon = MenuIcon.IMPORT,
            showChevron = false,
            action = MenuAction.ImportAudio,
        ),
        MenuItem(
            id = "set_click_sound",
            label = "Wheel Clicks",
            subtitle = "Optional mechanical tick sound",
            trailingText = if (wheelClicksEnabled) "On" else "Off",
            icon = MenuIcon.SETTINGS,
            showChevron = false,
            action = MenuAction.ToggleClickSound,
        ),
        MenuItem(
            id = "set_haptics",
            label = "Wheel Haptics",
            subtitle = "Tactile vibration on wheel ticks",
            trailingText = if (wheelHapticsEnabled) "On" else "Off",
            icon = MenuIcon.SETTINGS,
            showChevron = false,
            action = MenuAction.ToggleHaptics,
        ),
        MenuItem(
            id = "set_library",
            label = "Storage",
            trailingText = "library.json",
            icon = MenuIcon.MUSIC,
            showChevron = false,
            action = MenuAction.ShowInfo("App-private storage • reconciled on launch"),
        ),
        MenuItem(
            id = "set_mode",
            label = "Network",
            trailingText = "Online / Offline",
            icon = MenuIcon.INFO,
            showChevron = false,
            action = MenuAction.ShowInfo("Local tracks play offline • Jamendo downloads on demand"),
        ),
    )

    private fun buildAboutMenu(tracks: List<Track>, stackDepth: Int): List<MenuItem> = listOf(
        MenuItem(
            id = "about_name",
            label = "ClickDeck",
            trailingText = "v1.0",
            icon = MenuIcon.INFO,
            showChevron = false,
            action = MenuAction.ShowInfo("All 9 milestones complete"),
        ),
        MenuItem(
            id = "about_songs",
            label = "Songs",
            trailingText = "${tracks.size}",
            showChevron = false,
            action = MenuAction.ShowInfo("${tracks.size} local files indexed"),
        ),
        MenuItem(
            id = "about_artists",
            label = "Artists",
            trailingText = "${LibraryQueries.allArtists(tracks).size}",
            showChevron = false,
            action = MenuAction.ShowInfo("Derived from local library.json"),
        ),
        MenuItem(
            id = "about_albums",
            label = "Albums",
            trailingText = "${LibraryQueries.allAlbums(tracks).size}",
            showChevron = false,
            action = MenuAction.ShowInfo("Derived from local library.json"),
        ),
        MenuItem(
            id = "about_stack",
            label = "Stack Depth",
            trailingText = "$stackDepth",
            showChevron = false,
            action = MenuAction.ShowInfo("MENU pops back through each screen"),
        ),
    )

    private fun importPromptItem(id: String): MenuItem = MenuItem(
        id = id,
        label = "Import Audio Files…",
        subtitle = "No local tracks yet • mp3, m4a, wav, flac, ogg",
        icon = MenuIcon.IMPORT,
        showChevron = false,
        action = MenuAction.ImportAudio,
    )
}
