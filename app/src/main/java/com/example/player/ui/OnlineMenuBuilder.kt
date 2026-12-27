package com.example.player.ui

import com.example.player.model.MenuAction
import com.example.player.model.MenuIcon
import com.example.player.model.MenuItem
import com.example.player.model.ScreenRoute
import com.example.player.provider.DownloadItemStatus
import com.example.player.provider.DownloadQueueState
import com.example.player.provider.RemoteTrack

/**
 * Pure menu builder for external content-source screens so MenuBuilder stays focused on
 * the local offline library and keeps files modular.
 */
object OnlineMenuBuilder {

    fun buildOnlineMenu(online: OnlineUiState): List<MenuItem> = buildList {
        add(
            MenuItem(
                id = "online_browse",
                label = "Browse Online",
                subtitle = "Featured & curated ${online.providerName} picks",
                icon = MenuIcon.ONLINE,
                action = MenuAction.Push(ScreenRoute.OnlineBrowse),
            ),
        )
        add(
            MenuItem(
                id = "online_search",
                label = "Search Online",
                subtitle = if (online.searchQuery.isNotBlank()) "Last: \"${online.searchQuery}\"" else "Find tracks by title or artist",
                icon = MenuIcon.SEARCH,
                action = MenuAction.Push(ScreenRoute.OnlineSearch),
            ),
        )
        val activeCount = online.downloadQueue.activeCount
        val failedCount = online.downloadQueue.tasks.values.count { it.status is DownloadItemStatus.Failed }
        val totalTasks = online.downloadQueue.tasks.size
        val badge = when {
            activeCount > 0 -> "$activeCount active"
            failedCount > 0 -> "$failedCount failed"
            totalTasks > 0 -> "$totalTasks"
            else -> null
        }
        add(
            MenuItem(
                id = "online_downloads",
                label = if (activeCount > 0) "Downloading…" else "Downloads",
                subtitle = when {
                    activeCount > 0 -> "Sequential queue running"
                    failedCount > 0 -> "Tap to retry failed tracks"
                    else -> "Saved directly to local library"
                },
                trailingText = badge,
                icon = MenuIcon.DOWNLOAD,
                isFailed = activeCount == 0 && failedCount > 0,
                action = MenuAction.Push(ScreenRoute.DownloadQueue),
            ),
        )
        add(
            MenuItem(
                id = "online_provider_info",
                label = "Source: ${online.providerName}",
                subtitle = "Downloaded tracks play 100% offline",
                icon = MenuIcon.INFO,
                showChevron = false,
                action = MenuAction.ShowInfo("${online.providerName} catalog • local offline storage"),
            ),
        )
    }

    fun buildOnlineBrowseMenu(online: OnlineUiState): List<MenuItem> {
        if (online.isBrowsing && online.browsePlaylists.isEmpty()) {
            return listOf(
                MenuItem(
                    id = "browse_loading",
                    label = "Loading ${online.providerName}…",
                    subtitle = "Fetching featured & curated playlists",
                    icon = MenuIcon.ONLINE,
                    showChevron = false,
                    action = MenuAction.ShowInfo("Fetching catalog…"),
                ),
            )
        }
        if (online.browseError != null && online.browsePlaylists.isEmpty()) {
            return listOf(
                MenuItem(
                    id = "browse_error",
                    label = "Retry Loading Catalog",
                    subtitle = online.browseError,
                    trailingText = "Retry",
                    icon = MenuIcon.ONLINE,
                    showChevron = false,
                    isFailed = true,
                    action = MenuAction.RefreshOnlineBrowse,
                ),
                MenuItem(
                    id = "browse_debug_key",
                    label = "Debug: Client ID",
                    subtitle = online.clientIdDiagnostic.ifBlank { "Key: unknown" },
                    icon = MenuIcon.INFO,
                    showChevron = false,
                    action = MenuAction.ShowInfo(online.clientIdDiagnostic.ifBlank { "Key status unavailable" }),
                ),
            )
        }
        if (online.browsePlaylists.isEmpty()) {
            return listOf(
                MenuItem(
                    id = "browse_empty",
                    label = "Load Featured Playlists",
                    subtitle = "Tap SELECT to connect to ${online.providerName}",
                    icon = MenuIcon.ONLINE,
                    showChevron = false,
                    action = MenuAction.RefreshOnlineBrowse,
                ),
            )
        }
        return buildList {
            online.browsePlaylists.forEach { pl ->
                add(
                    MenuItem(
                        id = "online_pl_${pl.id}",
                        label = pl.name,
                        subtitle = pl.description.ifBlank { null },
                        trailingText = "${pl.tracks.size}",
                        icon = MenuIcon.PLAYLISTS,
                        action = MenuAction.Push(
                            ScreenRoute.OnlinePlaylistDetail(pl.id, pl.name),
                        ),
                    ),
                )
            }
            add(
                MenuItem(
                    id = "browse_refresh",
                    label = "Refresh Catalog",
                    icon = MenuIcon.ONLINE,
                    showChevron = false,
                    action = MenuAction.RefreshOnlineBrowse,
                ),
            )
        }
    }

    fun buildOnlinePlaylistDetailMenu(online: OnlineUiState, playlistId: String): List<MenuItem> {
        val playlist = online.browsePlaylists.firstOrNull { it.id == playlistId }
            ?: return listOf(
                MenuItem(
                    id = "online_pl_missing",
                    label = "Playlist unavailable",
                    subtitle = "Go back and refresh catalog",
                    showChevron = false,
                    action = MenuAction.ShowInfo("Playlist not loaded"),
                ),
            )
        return playlist.tracks.map { track ->
            remoteTrackMenuItem(track, online.downloadQueue, prefix = "btrack_${playlistId}")
        }
    }

    fun buildOnlineSearchMenu(online: OnlineUiState): List<MenuItem> = buildList {
        add(
            MenuItem(
                id = "online_search_trigger",
                label = if (online.searchQuery.isBlank()) "Enter Search Query…" else "Search: \"${online.searchQuery}\"",
                subtitle = "Tap SELECT to type track or artist",
                trailingText = "Edit",
                icon = MenuIcon.SEARCH,
                showChevron = false,
                action = MenuAction.OpenOnlineSearch,
            ),
        )

        if (online.isSearching && online.searchResults.isEmpty()) {
            add(
                MenuItem(
                    id = "search_loading",
                    label = "Searching ${online.providerName}…",
                    subtitle = online.searchQuery,
                    icon = MenuIcon.ONLINE,
                    showChevron = false,
                    action = MenuAction.ShowInfo("Searching…"),
                ),
            )
            return@buildList
        }

        if (online.searchError != null && online.searchResults.isEmpty()) {
            add(
                MenuItem(
                    id = "search_error",
                    label = "Retry Search",
                    subtitle = online.searchError,
                    trailingText = "Retry",
                    icon = MenuIcon.SEARCH,
                    showChevron = false,
                    isFailed = true,
                    action = MenuAction.OpenOnlineSearch,
                ),
            )
            return@buildList
        }

        if (online.searchExecutedOnce && online.searchResults.isEmpty()) {
            add(
                MenuItem(
                    id = "search_empty",
                    label = "No results found",
                    subtitle = "Try a different artist or keyword",
                    icon = MenuIcon.INFO,
                    showChevron = false,
                    action = MenuAction.OpenOnlineSearch,
                ),
            )
            return@buildList
        }

        online.searchResults.forEach { track ->
            add(remoteTrackMenuItem(track, online.downloadQueue, prefix = "strack"))
        }

        if (online.searchHasMore) {
            add(
                MenuItem(
                    id = "search_load_more",
                    label = if (online.isSearching) "Loading more…" else "Load More Results…",
                    trailingText = "Page ${online.searchPage + 2}",
                    icon = MenuIcon.ONLINE,
                    showChevron = false,
                    action = MenuAction.LoadMoreOnlineSearch,
                ),
            )
        }
    }

    fun buildDownloadQueueMenu(queue: DownloadQueueState): List<MenuItem> {
        if (queue.tasks.isEmpty()) {
            return listOf(
                MenuItem(
                    id = "downloads_empty",
                    label = "No downloads yet",
                    subtitle = "Pick a track in Browse Online or Search",
                    icon = MenuIcon.DOWNLOAD,
                    showChevron = false,
                    action = MenuAction.ShowInfo("Downloads appear here"),
                ),
            )
        }
        val ordered = queue.tasks.values.sortedBy { task ->
            when (task.status) {
                is DownloadItemStatus.Downloading -> 0
                is DownloadItemStatus.Queued -> 1
                is DownloadItemStatus.Failed -> 2
                is DownloadItemStatus.Completed -> 3
            }
        }
        return ordered.map { task ->
            when (val st = task.status) {
                is DownloadItemStatus.Downloading -> {
                    val pct = (st.progress * 100f).toInt().coerceIn(0, 100)
                    MenuItem(
                        id = "dl_${task.remoteTrack.id}",
                        label = task.remoteTrack.title,
                        subtitle = "Downloading… • ${task.remoteTrack.artist}",
                        trailingText = "$pct%",
                        icon = MenuIcon.DOWNLOAD,
                        showChevron = false,
                        progress = st.progress,
                        action = MenuAction.ShowInfo("Downloading ${task.remoteTrack.title} ($pct%)"),
                    )
                }

                DownloadItemStatus.Queued -> MenuItem(
                    id = "dl_${task.remoteTrack.id}",
                    label = task.remoteTrack.title,
                    subtitle = "Queued • ${task.remoteTrack.artist}",
                    trailingText = "Wait",
                    icon = MenuIcon.DOWNLOAD,
                    showChevron = false,
                    action = MenuAction.ShowInfo("Waiting in download queue"),
                )

                is DownloadItemStatus.Failed -> MenuItem(
                    id = "dl_${task.remoteTrack.id}",
                    label = task.remoteTrack.title,
                    subtitle = "Failed: ${st.errorMessage}",
                    trailingText = "Retry",
                    icon = MenuIcon.DOWNLOAD,
                    showChevron = false,
                    isFailed = true,
                    action = MenuAction.RetryDownload(task.remoteTrack.id),
                )

                is DownloadItemStatus.Completed -> MenuItem(
                    id = "dl_${task.remoteTrack.id}",
                    label = task.remoteTrack.title,
                    subtitle = "Saved offline • ${st.localTrack.artist}",
                    trailingText = "Play",
                    icon = MenuIcon.TRACK,
                    showChevron = false,
                    action = MenuAction.StartPlayback(listOf(st.localTrack), 0),
                )
            }
        }
    }

    private fun remoteTrackMenuItem(
        track: RemoteTrack,
        queue: DownloadQueueState,
        prefix: String,
    ): MenuItem {
        val status = queue.statusOf(track.id)
        val duration = if (track.durationSec > 0) track.formattedDuration else null
        return when (status) {
            is DownloadItemStatus.Downloading -> {
                val pct = (status.progress * 100f).toInt().coerceIn(0, 100)
                MenuItem(
                    id = "${prefix}_${track.id}",
                    label = track.title,
                    subtitle = "Downloading… • ${track.artist}",
                    trailingText = "$pct%",
                    icon = MenuIcon.DOWNLOAD,
                    showChevron = false,
                    progress = status.progress,
                    action = MenuAction.ShowInfo("Downloading ${track.title} ($pct%)"),
                )
            }

            DownloadItemStatus.Queued -> MenuItem(
                id = "${prefix}_${track.id}",
                label = track.title,
                subtitle = "Queued • ${track.artist}",
                trailingText = "Wait",
                icon = MenuIcon.DOWNLOAD,
                showChevron = false,
                action = MenuAction.ShowInfo("Queued for sequential download"),
            )

            is DownloadItemStatus.Failed -> MenuItem(
                id = "${prefix}_${track.id}",
                label = track.title,
                subtitle = "${track.artist} • Tap to retry",
                trailingText = "Retry",
                icon = MenuIcon.DOWNLOAD,
                showChevron = false,
                isFailed = true,
                action = MenuAction.RetryDownload(track.id),
            )

            is DownloadItemStatus.Completed -> MenuItem(
                id = "${prefix}_${track.id}",
                label = track.title,
                subtitle = "${track.artist} • Saved offline",
                trailingText = duration ?: "Play",
                icon = MenuIcon.TRACK,
                showChevron = false,
                action = MenuAction.StartPlayback(listOf(status.localTrack), 0),
            )

            null -> MenuItem(
                id = "${prefix}_${track.id}",
                label = track.title,
                subtitle = "${track.artist} — ${track.album}",
                trailingText = duration,
                icon = MenuIcon.ONLINE,
                showChevron = false,
                action = MenuAction.DownloadAndPlay(track.id),
            )
        }
    }
}
