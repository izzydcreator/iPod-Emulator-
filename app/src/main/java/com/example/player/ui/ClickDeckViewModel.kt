package com.example.player.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.player.audio.AndroidAudioEngine
import com.example.player.audio.AudioEngine
import com.example.player.audio.ClickSoundPlayer
import com.example.player.audio.SynthesizedWheelClickPlayer
import com.example.player.data.AudioScanner
import com.example.player.data.LibraryStore
import com.example.player.data.LocalLibraryRepository
import com.example.player.data.LocalPlaybackStateStore
import com.example.player.data.MediaStoreAudioScanner
import com.example.player.data.PlaybackSnapshotCodec
import com.example.player.data.PlaybackStateStore
import com.example.player.model.MenuAction
import com.example.player.model.MenuItem
import com.example.player.model.NavDirection
import com.example.player.model.NavStackEntry
import com.example.player.model.PlayerState
import com.example.player.model.Playlist
import com.example.player.model.QueueController
import com.example.player.model.RepeatMode
import com.example.player.model.ScreenRoute
import com.example.player.model.Track
import com.example.player.model.WheelScrollFeedback
import com.example.player.model.WheelZone
import com.example.BuildConfig
import com.example.R
import com.example.player.provider.DownloadQueueManager
import com.example.player.provider.JamendoClientIdResolver
import com.example.player.provider.JamendoProvider
import com.example.player.provider.ProviderRegistry
import com.example.player.provider.RemoteTrack
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

@Immutable
data class ClickDeckUiState(
    val navStack: List<NavStackEntry> = listOf(NavStackEntry(ScreenRoute.Main)),
    val navDirection: NavDirection = NavDirection.NONE,
    val isNowPlayingOpen: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val isLibraryLoaded: Boolean = false,
    val isImporting: Boolean = false,
    val importRequestId: Long = 0L,
    val playerState: PlayerState = PlayerState(),
    val wheelClicksEnabled: Boolean = false,
    val wheelHapticsEnabled: Boolean = true,
    val lastZonePressed: WheelZone? = null,
    val activeZone: WheelZone? = null,
    val totalTicks: Int = 0,
    val scrollFeedback: WheelScrollFeedback = WheelScrollFeedback(),
    val statusBanner: String? = null,
    val lastActionEventId: Long = 0L,
    val onlineState: OnlineUiState = OnlineUiState(),
    val scanPhase: ScanPhase = ScanPhase.Idle,
    val scanPermissionRequestId: Long = 0L,
) {
    val currentEntry: NavStackEntry
        get() = navStack.last()

    val currentRoute: ScreenRoute
        get() = currentEntry.route

    val title: String
        get() = if (isNowPlayingOpen) "Now Playing" else currentRoute.title

    val currentItems: List<MenuItem>
        get() = MenuBuilder.itemsFor(
            route = currentRoute,
            tracks = tracks,
            playlists = playlists,
            playerState = playerState,
            stackDepth = navStack.size,
            wheelClicksEnabled = wheelClicksEnabled,
            wheelHapticsEnabled = wheelHapticsEnabled,
            onlineState = onlineState,
        )

    val selectedIndex: Int
        get() {
            val items = currentItems
            return if (items.isEmpty()) 0 else currentEntry.selectedIndex.coerceIn(0, items.lastIndex)
        }

    val isPlaying: Boolean
        get() = playerState.isPlaying

    val stackBreadcrumb: String
        get() = navStack.joinToString(" › ") { it.route.stackKey }

    val canNavigateBack: Boolean
        get() = onlineState.isSearchOverlayOpen || isNowPlayingOpen || navStack.size > 1
}

/**
 * Manages stack-based navigation, local library index (`library.json`),
 * offline [AudioEngine] playback, persistent playback & preference state,
 * optional synthesized mechanical wheel clicks, 4-tier wheel scrubbing,
 * shuffle/repeat, and queue logic.
 */
class ClickDeckViewModel(
    private val libraryStore: LibraryStore? = null,
    private val audioEngine: AudioEngine? = null,
    private val playbackStateStore: PlaybackStateStore? = null,
    private val clickSoundPlayer: ClickSoundPlayer? = null,
    private val providerRegistry: ProviderRegistry? = null,
    private val audioScanner: AudioScanner? = null,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ClickDeckUiState())
    val uiState: StateFlow<ClickDeckUiState> = _uiState.asStateFlow()

    private val activeProvider get() = providerRegistry?.all()?.firstOrNull()

    private val downloadQueueManager: DownloadQueueManager? = if (providerRegistry != null) {
        DownloadQueueManager(
            scope = viewModelScope,
            providerLookup = { id -> providerRegistry.get(id) },
            onTrackDownloaded = { remote, local, playWhenReady ->
                handleDownloadedTrack(remote, local, playWhenReady)
            },
        )
    } else {
        null
    }

    private var bannerJob: Job? = null
    private var wheelIdleJob: Job? = null
    private var zoneFlashJob: Job? = null
    private var tickerJob: Job? = null
    private var tickCounter: Int = 0

    init {
        activeProvider?.let { provider ->
            val diag = (provider as? JamendoProvider)?.resolveClientIdStatus()?.diagnosticLine.orEmpty()
            _uiState.update { state ->
                state.copy(
                    onlineState = state.onlineState.copy(
                        providerId = provider.id,
                        providerName = provider.name,
                        clientIdDiagnostic = diag,
                    ),
                )
            }
        }
        downloadQueueManager?.let { manager ->
            viewModelScope.launch {
                manager.state.collect { queueState ->
                    _uiState.update { state ->
                        state.copy(onlineState = state.onlineState.copy(downloadQueue = queueState))
                    }
                }
            }
        }
        audioEngine?.onTrackCompleted = {
            handleTrackCompleted()
        }
        audioEngine?.onPlaybackError = { message ->
            _uiState.update { state ->
                state.copy(
                    playerState = state.playerState.copy(isPlaying = false),
                    statusBanner = message,
                )
            }
            stopProgressTicker()
            persistPlaybackState()
            scheduleBannerClear(2400L)
        }
        if (libraryStore != null) {
            loadLibraryAndRestorePlayback()
        }
    }

    override fun onCleared() {
        persistPlaybackState()
        stopProgressTicker()
        audioEngine?.release()
        clickSoundPlayer?.release()
        super.onCleared()
    }

    fun onAppStopped() {
        persistPlaybackState()
    }

    private fun loadLibraryAndRestorePlayback() {
        val store = libraryStore ?: return
        viewModelScope.launch {
            val (index, removedCount) = store.loadAndReconcile()
            val savedSnapshot = playbackStateStore?.load()
            val restoredPlayer = if (savedSnapshot != null) {
                PlaybackSnapshotCodec.reconcile(savedSnapshot, index.tracks)
            } else {
                PlayerState()
            }

            _uiState.update { state ->
                state.copy(
                    tracks = index.tracks,
                    playlists = index.playlists,
                    playerState = restoredPlayer,
                    wheelClicksEnabled = savedSnapshot?.wheelClicksEnabled ?: false,
                    wheelHapticsEnabled = savedSnapshot?.wheelHapticsEnabled ?: true,
                    isLibraryLoaded = true,
                    statusBanner = when {
                        removedCount > 0 -> "Cleaned $removedCount missing ${if (removedCount == 1) "file" else "files"}"
                        restoredPlayer.currentTrack != null && restoredPlayer.positionMs > 0 -> "Ready to resume"
                        else -> null
                    },
                )
            }
            if (_uiState.value.statusBanner != null) scheduleBannerClear()
        }
    }

    private fun persistPlaybackState() {
        val store = playbackStateStore ?: return
        val current = _uiState.value
        val snapshot = PlaybackSnapshotCodec.fromPlayerState(
            state = current.playerState,
            wheelClicksEnabled = current.wheelClicksEnabled,
            wheelHapticsEnabled = current.wheelHapticsEnabled,
        )
        viewModelScope.launch {
            store.save(snapshot)
        }
    }

    private fun playClickSound(heavy: Boolean = false) {
        if (_uiState.value.wheelClicksEnabled) {
            clickSoundPlayer?.playTick(heavy = heavy)
        }
    }

    fun onImportUrisSelected(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val store = libraryStore ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, statusBanner = "Importing ${uris.size}…") }
            val result = store.importAudioUris(uris)
            _uiState.update { state ->
                state.copy(
                    tracks = result.updatedTracks,
                    isImporting = false,
                    isLibraryLoaded = true,
                    statusBanner = result.summaryMessage(),
                )
            }
            scheduleBannerClear(durationMs = 2400L)
        }
    }

    fun onStartDeviceScan() {
        _uiState.update { state ->
            val nextStack = if (state.currentRoute == ScreenRoute.DeviceScan) {
                state.navStack
            } else {
                state.navStack + NavStackEntry(ScreenRoute.DeviceScan, selectedIndex = 0)
            }
            state.copy(
                navStack = nextStack,
                navDirection = if (state.currentRoute == ScreenRoute.DeviceScan) NavDirection.NONE else NavDirection.PUSH,
                isNowPlayingOpen = false,
                scanPhase = ScanPhase.RequestingPermission,
                scanPermissionRequestId = state.scanPermissionRequestId + 1,
                statusBanner = null,
            )
        }
    }

    fun onScanPermissionResult(granted: Boolean) {
        if (!granted) {
            _uiState.update { state ->
                state.copy(
                    scanPhase = ScanPhase.PermissionDenied(showSettingsHint = true),
                    statusBanner = "Audio permission required",
                )
            }
            scheduleBannerClear(2400L)
            return
        }

        val scanner = audioScanner ?: run {
            _uiState.update { it.copy(scanPhase = ScanPhase.Error("Device scanner unavailable")) }
            return
        }
        val store = libraryStore ?: run {
            _uiState.update { it.copy(scanPhase = ScanPhase.Error("Library storage unavailable")) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(scanPhase = ScanPhase.Scanning(foundCount = 0)) }
            runCatching {
                val scanned = scanner.scanAudioFiles { count ->
                    _uiState.update { state ->
                        if (state.scanPhase is ScanPhase.Scanning) {
                            state.copy(scanPhase = ScanPhase.Scanning(foundCount = count))
                        } else {
                            state
                        }
                    }
                }
                _uiState.update { it.copy(scanPhase = ScanPhase.Saving(foundCount = scanned.size)) }
                val summary = store.importScannedAudioFiles(
                    scanned = scanned,
                    artResolver = scanner::cacheAlbumArt,
                    contentUriExists = scanner::uriExists,
                    pruneMissingContentUris = true,
                )
                summary
            }.fold(
                onSuccess = { summary ->
                    _uiState.update { state ->
                        state.copy(
                            tracks = summary.updatedTracks,
                            isLibraryLoaded = true,
                            scanPhase = ScanPhase.Complete(
                                addedCount = summary.addedCount,
                                skippedCount = summary.skippedDuplicateCount,
                                removedCount = summary.removedMissingCount,
                                totalFound = summary.totalFound,
                            ),
                            statusBanner = summary.summaryMessage(),
                        )
                    }
                    scheduleBannerClear(2800L)
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            scanPhase = ScanPhase.Error(error.message ?: "Scan failed"),
                            statusBanner = "Scan failed",
                        )
                    }
                    scheduleBannerClear(2400L)
                },
            )
        }
    }

    fun onOpenSongsAfterScan() {
        _uiState.update { state ->
            val withoutScan = state.navStack.filterNot { it.route == ScreenRoute.DeviceScan }
            val nextStack = if (withoutScan.lastOrNull()?.route == ScreenRoute.Songs) {
                withoutScan
            } else {
                withoutScan + NavStackEntry(ScreenRoute.Songs, selectedIndex = 0)
            }
            state.copy(
                navStack = nextStack,
                navDirection = NavDirection.PUSH,
                isNowPlayingOpen = false,
            )
        }
    }

    fun onDismissSearchOverlay() {
        _uiState.update { state ->
            state.copy(onlineState = state.onlineState.copy(isSearchOverlayOpen = false))
        }
    }

    fun onSearchQuerySubmit(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val provider = activeProvider ?: return
        _uiState.update { state ->
            state.copy(
                onlineState = state.onlineState.copy(
                    isSearchOverlayOpen = false,
                    searchQuery = trimmed,
                    isSearching = true,
                    searchError = null,
                    searchPage = 0,
                    searchResults = emptyList(),
                    searchHasMore = false,
                    searchExecutedOnce = true,
                ),
            )
        }
        viewModelScope.launch {
            val result = provider.search(trimmed, page = 0)
            result.fold(
                onSuccess = { tracks ->
                    _uiState.update { state ->
                        state.copy(
                            onlineState = state.onlineState.copy(
                                isSearching = false,
                                searchResults = tracks,
                                searchPage = 0,
                                searchHasMore = tracks.size >= JamendoProvider.PAGE_SIZE,
                                searchError = null,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            onlineState = state.onlineState.copy(
                                isSearching = false,
                                searchError = error.message ?: "Search failed",
                            ),
                            statusBanner = error.message ?: "Search failed",
                        )
                    }
                    scheduleBannerClear(2600L)
                },
            )
        }
    }

    fun onOpenDownloadQueue() {
        val state = _uiState.value
        if (state.currentRoute == ScreenRoute.DownloadQueue) return
        _uiState.update { current ->
            current.copy(
                navStack = current.navStack + NavStackEntry(ScreenRoute.DownloadQueue, selectedIndex = 0),
                navDirection = NavDirection.PUSH,
                isNowPlayingOpen = false,
            )
        }
    }

    private fun refreshOnlineBrowse() {
        val provider = activeProvider ?: return
        if (_uiState.value.onlineState.isBrowsing) return
        _uiState.update { state ->
            state.copy(
                onlineState = state.onlineState.copy(
                    isBrowsing = true,
                    browseError = null,
                    browseLoadedOnce = true,
                ),
            )
        }
        viewModelScope.launch {
            provider.browse().fold(
                onSuccess = { browseResult ->
                    _uiState.update { state ->
                        state.copy(
                            onlineState = state.onlineState.copy(
                                isBrowsing = false,
                                browsePlaylists = browseResult.playlists,
                                browseError = null,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            onlineState = state.onlineState.copy(
                                isBrowsing = false,
                                browseError = error.message ?: "Failed to load catalog",
                            ),
                            statusBanner = error.message ?: "Failed to load catalog",
                        )
                    }
                    scheduleBannerClear(2600L)
                },
            )
        }
    }

    private fun loadMoreOnlineSearch() {
        val provider = activeProvider ?: return
        val online = _uiState.value.onlineState
        if (online.isSearching || !online.searchHasMore || online.searchQuery.isBlank()) return
        val nextPage = online.searchPage + 1
        _uiState.update { state ->
            state.copy(onlineState = state.onlineState.copy(isSearching = true))
        }
        viewModelScope.launch {
            provider.search(online.searchQuery, page = nextPage).fold(
                onSuccess = { moreTracks ->
                    _uiState.update { state ->
                        val existingIds = state.onlineState.searchResults.map { it.id }.toSet()
                        val merged = state.onlineState.searchResults + moreTracks.filterNot { it.id in existingIds }
                        state.copy(
                            onlineState = state.onlineState.copy(
                                isSearching = false,
                                searchResults = merged,
                                searchPage = nextPage,
                                searchHasMore = moreTracks.size >= JamendoProvider.PAGE_SIZE,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            onlineState = state.onlineState.copy(isSearching = false),
                            statusBanner = error.message ?: "Failed to load more",
                        )
                    }
                    scheduleBannerClear(2400L)
                },
            )
        }
    }

    private fun findRemoteTrackById(remoteTrackId: String): RemoteTrack? {
        val online = _uiState.value.onlineState
        online.searchResults.firstOrNull { it.id == remoteTrackId }?.let { return it }
        online.browsePlaylists.forEach { pl ->
            pl.tracks.firstOrNull { it.id == remoteTrackId }?.let { return it }
        }
        return online.downloadQueue.tasks[remoteTrackId]?.remoteTrack
    }

    private fun handleDownloadedTrack(remote: RemoteTrack, local: Track, playWhenReady: Boolean) {
        _uiState.update { state ->
            val updatedTracks = state.tracks.filterNot { it.id == local.id } + local
            state.copy(
                tracks = updatedTracks,
                statusBanner = "Saved: ${local.title}",
            )
        }
        scheduleBannerClear(2000L)
        if (playWhenReady) {
            val currentTracks = _uiState.value.tracks
            val idx = currentTracks.indexOfFirst { it.id == local.id }.coerceAtLeast(0)
            startQueuePlayback(
                queue = currentTracks,
                startIndex = idx,
                openNowPlaying = true,
                preserveOriginal = false,
            )
        }
    }

    fun onToggleShuffle() {
        playClickSound(heavy = true)
        _uiState.update { state ->
            val nextShuffle = !state.playerState.shuffle
            val original = if (state.playerState.originalQueue.isNotEmpty()) {
                state.playerState.originalQueue
            } else {
                state.playerState.queue
            }
            val (newQueue, newIndex) = QueueController.toggleShuffle(
                currentQueue = state.playerState.queue,
                originalQueue = original,
                currentIndex = state.playerState.index,
                enableShuffle = nextShuffle,
            )
            state.copy(
                playerState = state.playerState.copy(
                    queue = newQueue,
                    originalQueue = original,
                    index = newIndex,
                    shuffle = nextShuffle,
                ),
                statusBanner = if (nextShuffle) "Shuffle: On" else "Shuffle: Off",
            )
        }
        persistPlaybackState()
        scheduleBannerClear()
    }

    fun onToggleRepeat() {
        playClickSound(heavy = true)
        _uiState.update { state ->
            val nextRepeat = QueueController.nextRepeatMode(state.playerState.repeat)
            val label = when (nextRepeat) {
                RepeatMode.OFF -> "Repeat: Off"
                RepeatMode.ALL -> "Repeat: All"
                RepeatMode.ONE -> "Repeat: One"
            }
            state.copy(
                playerState = state.playerState.copy(repeat = nextRepeat),
                statusBanner = label,
            )
        }
        persistPlaybackState()
        scheduleBannerClear()
    }

    fun onSeekFraction(fraction: Float) {
        val state = _uiState.value
        val duration = state.playerState.effectiveDurationMs
        if (duration <= 0) return
        val targetMs = (duration * fraction.coerceIn(0f, 1f)).toInt()
        audioEngine?.seekTo(targetMs)
        _uiState.update {
            it.copy(playerState = it.playerState.copy(positionMs = targetMs))
        }
        persistPlaybackState()
    }

    fun onWheelRotate(deltaTicks: Int, multiplier: Int, angleRad: Float) {
        if (deltaTicks == 0) {
            _uiState.update { state ->
                state.copy(
                    scrollFeedback = WheelScrollFeedback(
                        direction = state.scrollFeedback.direction,
                        multiplier = multiplier,
                        angleRad = angleRad,
                        isRotating = true,
                    ),
                )
            }
            scheduleWheelIdleReset()
            return
        }

        val currentState = _uiState.value
        if (currentState.isNowPlayingOpen) {
            if (currentState.playerState.isScrubMode) {
                playClickSound(heavy = false)
                val duration = currentState.playerState.effectiveDurationMs
                val targetMs = QueueController.scrubPositionMs(
                    currentPosMs = currentState.playerState.positionMs,
                    durationMs = duration,
                    deltaTicks = deltaTicks,
                    multiplier = multiplier,
                )
                audioEngine?.seekTo(targetMs)
                _uiState.update { state ->
                    state.copy(
                        playerState = state.playerState.copy(positionMs = targetMs),
                        totalTicks = state.totalTicks + abs(deltaTicks),
                        scrollFeedback = WheelScrollFeedback(
                            direction = if (deltaTicks > 0) 1 else -1,
                            multiplier = multiplier,
                            angleRad = angleRad,
                            isRotating = true,
                        ),
                    )
                }
            } else {
                _uiState.update { state ->
                    state.copy(
                        scrollFeedback = WheelScrollFeedback(
                            direction = if (deltaTicks > 0) 1 else -1,
                            multiplier = multiplier,
                            angleRad = angleRad,
                            isRotating = true,
                        ),
                        statusBanner = "Tap SELECT for scrub mode",
                    )
                }
                scheduleBannerClear()
            }
            scheduleWheelIdleReset()
            return
        }

        val items = currentState.currentItems
        if (items.isNotEmpty()) {
            val nextIndex = (currentState.selectedIndex + deltaTicks).coerceIn(0, items.lastIndex)
            if (nextIndex != currentState.selectedIndex) {
                playClickSound(heavy = false)
            }
            val updatedStack = currentState.navStack.dropLast(1) + currentState.currentEntry.copy(selectedIndex = nextIndex)
            _uiState.update { state ->
                state.copy(
                    navStack = updatedStack,
                    totalTicks = state.totalTicks + abs(deltaTicks),
                    scrollFeedback = WheelScrollFeedback(
                        direction = if (deltaTicks > 0) 1 else -1,
                        multiplier = multiplier,
                        angleRad = angleRad,
                        isRotating = true,
                    ),
                )
            }
        }
        scheduleWheelIdleReset()
    }

    fun onWheelRotationEnded() {
        wheelIdleJob?.cancel()
        val wasScrubbing = _uiState.value.isNowPlayingOpen && _uiState.value.playerState.isScrubMode
        _uiState.update { state ->
            state.copy(
                scrollFeedback = state.scrollFeedback.copy(isRotating = false, multiplier = 1),
            )
        }
        if (wasScrubbing) {
            persistPlaybackState()
        }
    }

    fun onZonePress(zone: WheelZone) {
        playClickSound(heavy = true)
        when (zone) {
            WheelZone.MENU -> handleMenuPress()
            WheelZone.PLAY_PAUSE -> handlePlayPausePress()
            WheelZone.PREV -> handleStepPress(delta = -1, zone = zone)
            WheelZone.NEXT -> handleStepPress(delta = +1, zone = zone)
            WheelZone.SELECT -> handleSelectPress()
        }
        scheduleZoneFlashClear()
        scheduleBannerClear()
    }

    fun onSystemBack() {
        if (_uiState.value.onlineState.isSearchOverlayOpen) {
            onDismissSearchOverlay()
            return
        }
        if (_uiState.value.canNavigateBack) {
            playClickSound(heavy = true)
            handleMenuPress()
            scheduleBannerClear()
        }
    }

    fun onItemTap(index: Int) {
        val state = _uiState.value
        val item = state.currentItems.getOrNull(index) ?: return
        playClickSound(heavy = true)
        val updatedStack = state.navStack.dropLast(1) + state.currentEntry.copy(selectedIndex = index)
        _uiState.update {
            it.copy(
                navStack = updatedStack,
                lastZonePressed = WheelZone.SELECT,
                lastActionEventId = it.lastActionEventId + 1,
            )
        }
        executeAction(item.action)
        scheduleBannerClear()
    }

    private fun startQueuePlayback(
        queue: List<Track>,
        startIndex: Int,
        openNowPlaying: Boolean,
        preserveOriginal: Boolean = false,
    ) {
        if (queue.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, queue.lastIndex)
        val track = queue[safeIdx]
        val started = audioEngine?.play(track.path, startPositionMs = 0) ?: true
        val realDurationMs = audioEngine?.durationMs()?.takeIf { it > 0 } ?: (track.durationSec * 1000)

        _uiState.update { state ->
            val orig = if (preserveOriginal && state.playerState.originalQueue.isNotEmpty()) {
                state.playerState.originalQueue
            } else {
                queue
            }
            state.copy(
                playerState = state.playerState.copy(
                    queue = queue,
                    originalQueue = orig,
                    index = safeIdx,
                    isPlaying = started,
                    positionMs = 0,
                    durationMs = realDurationMs,
                    isScrubMode = if (openNowPlaying) false else state.playerState.isScrubMode,
                ),
                isNowPlayingOpen = if (openNowPlaying) true else state.isNowPlayingOpen,
                navDirection = if (openNowPlaying) NavDirection.PUSH else state.navDirection,
                statusBanner = if (started) null else "Cannot play ${track.title}",
            )
        }

        if (started) {
            startProgressTicker()
        } else {
            stopProgressTicker()
        }
        persistPlaybackState()
    }

    private fun handleMenuPress() {
        _uiState.update { state ->
            when {
                state.onlineState.isSearchOverlayOpen -> {
                    state.copy(onlineState = state.onlineState.copy(isSearchOverlayOpen = false))
                }

                state.isNowPlayingOpen -> {
                    state.copy(
                        isNowPlayingOpen = false,
                        playerState = state.playerState.copy(isScrubMode = false),
                        navDirection = NavDirection.POP,
                        lastZonePressed = WheelZone.MENU,
                        activeZone = WheelZone.MENU,
                        lastActionEventId = state.lastActionEventId + 1,
                    )
                }

                state.navStack.size > 1 -> {
                    val popped = state.navStack.dropLast(1)
                    state.copy(
                        navStack = popped,
                        navDirection = NavDirection.POP,
                        lastZonePressed = WheelZone.MENU,
                        activeZone = WheelZone.MENU,
                        lastActionEventId = state.lastActionEventId + 1,
                    )
                }

                else -> {
                    val resetTop = listOf(state.currentEntry.copy(selectedIndex = 0))
                    state.copy(
                        navStack = resetTop,
                        navDirection = NavDirection.NONE,
                        lastZonePressed = WheelZone.MENU,
                        activeZone = WheelZone.MENU,
                        statusBanner = "Main Menu",
                        lastActionEventId = state.lastActionEventId + 1,
                    )
                }
            }
        }
    }

    private fun handlePlayPausePress() {
        val state = _uiState.value
        val currentTrack = state.playerState.currentTrack
        if (currentTrack == null) {
            if (state.tracks.isNotEmpty()) {
                startQueuePlayback(state.tracks, 0, openNowPlaying = false)
            } else {
                _uiState.update {
                    it.copy(
                        lastZonePressed = WheelZone.PLAY_PAUSE,
                        activeZone = WheelZone.PLAY_PAUSE,
                        statusBanner = "Import audio files first",
                        lastActionEventId = it.lastActionEventId + 1,
                    )
                }
            }
            return
        }

        if (state.playerState.isPlaying) {
            audioEngine?.pause()
            stopProgressTicker()
            _uiState.update {
                it.copy(
                    playerState = it.playerState.copy(isPlaying = false),
                    lastZonePressed = WheelZone.PLAY_PAUSE,
                    activeZone = WheelZone.PLAY_PAUSE,
                    lastActionEventId = it.lastActionEventId + 1,
                )
            }
            persistPlaybackState()
        } else {
            val engine = audioEngine
            val started = if (engine != null) {
                if (engine.durationMs() > 0) {
                    engine.resume()
                    true
                } else {
                    engine.play(currentTrack.path, state.playerState.positionMs)
                }
            } else {
                true
            }
            if (started) {
                startProgressTicker()
            }
            _uiState.update {
                it.copy(
                    playerState = it.playerState.copy(isPlaying = started),
                    lastZonePressed = WheelZone.PLAY_PAUSE,
                    activeZone = WheelZone.PLAY_PAUSE,
                    lastActionEventId = it.lastActionEventId + 1,
                )
            }
            persistPlaybackState()
        }
    }

    private fun handleStepPress(delta: Int, zone: WheelZone) {
        val state = _uiState.value
        if (state.isNowPlayingOpen && state.playerState.queue.isNotEmpty()) {
            if (delta < 0 && state.playerState.positionMs > 3000) {
                audioEngine?.seekTo(0)
                _uiState.update {
                    it.copy(
                        playerState = it.playerState.copy(positionMs = 0),
                        lastZonePressed = zone,
                        activeZone = zone,
                        statusBanner = "Restarted track",
                        lastActionEventId = it.lastActionEventId + 1,
                    )
                }
                persistPlaybackState()
                return
            }

            val targetIndex = if (delta > 0) {
                QueueController.nextIndexOnSkip(
                    queueSize = state.playerState.queue.size,
                    currentIndex = state.playerState.index,
                    repeat = state.playerState.repeat,
                )
            } else {
                QueueController.prevIndexOnSkip(
                    queueSize = state.playerState.queue.size,
                    currentIndex = state.playerState.index,
                    repeat = state.playerState.repeat,
                )
            }

            if (targetIndex != null) {
                _uiState.update {
                    it.copy(
                        lastZonePressed = zone,
                        activeZone = zone,
                        lastActionEventId = it.lastActionEventId + 1,
                    )
                }
                startQueuePlayback(
                    queue = state.playerState.queue,
                    startIndex = targetIndex,
                    openNowPlaying = false,
                    preserveOriginal = true,
                )
            } else {
                _uiState.update {
                    it.copy(
                        lastZonePressed = zone,
                        activeZone = zone,
                        statusBanner = if (delta < 0) "Start of queue" else "End of queue",
                        lastActionEventId = it.lastActionEventId + 1,
                    )
                }
            }
        } else {
            val items = state.currentItems
            if (items.isEmpty()) return
            val nextIndex = (state.selectedIndex + delta).coerceIn(0, items.lastIndex)
            val updatedStack = state.navStack.dropLast(1) + state.currentEntry.copy(selectedIndex = nextIndex)
            _uiState.update {
                it.copy(
                    navStack = updatedStack,
                    lastZonePressed = zone,
                    activeZone = zone,
                    lastActionEventId = it.lastActionEventId + 1,
                )
            }
        }
    }

    private fun handleSelectPress() {
        val state = _uiState.value
        if (state.isNowPlayingOpen) {
            val nextScrub = !state.playerState.isScrubMode
            _uiState.update {
                it.copy(
                    playerState = it.playerState.copy(isScrubMode = nextScrub),
                    lastZonePressed = WheelZone.SELECT,
                    activeZone = WheelZone.SELECT,
                    statusBanner = if (nextScrub) "Scrub mode ON" else "Scrub mode OFF",
                    lastActionEventId = it.lastActionEventId + 1,
                )
            }
            if (!nextScrub) persistPlaybackState()
            return
        }
        val item = state.currentItems.getOrNull(state.selectedIndex) ?: return
        _uiState.update {
            it.copy(
                lastZonePressed = WheelZone.SELECT,
                activeZone = WheelZone.SELECT,
                lastActionEventId = it.lastActionEventId + 1,
            )
        }
        executeAction(item.action)
    }

    private fun executeAction(action: MenuAction) {
        when (action) {
            is MenuAction.Push -> {
                _uiState.update { state ->
                    val openSearch = action.route == ScreenRoute.OnlineSearch && !state.onlineState.searchExecutedOnce
                    state.copy(
                        navStack = state.navStack + NavStackEntry(action.route, selectedIndex = 0),
                        navDirection = NavDirection.PUSH,
                        statusBanner = null,
                        onlineState = if (openSearch) {
                            state.onlineState.copy(isSearchOverlayOpen = true)
                        } else {
                            state.onlineState
                        },
                    )
                }
                if (action.route == ScreenRoute.OnlineBrowse && !_uiState.value.onlineState.browseLoadedOnce) {
                    refreshOnlineBrowse()
                }
            }

            is MenuAction.StartPlayback -> {
                startQueuePlayback(
                    queue = action.queue,
                    startIndex = action.startIndex,
                    openNowPlaying = true,
                    preserveOriginal = false,
                )
            }

            MenuAction.OpenNowPlaying -> {
                _uiState.update { state ->
                    state.copy(
                        isNowPlayingOpen = true,
                        navDirection = NavDirection.PUSH,
                        statusBanner = null,
                    )
                }
            }

            MenuAction.ImportAudio -> {
                _uiState.update { state ->
                    state.copy(
                        importRequestId = state.importRequestId + 1,
                        statusBanner = "Opening file picker…",
                    )
                }
            }

            MenuAction.StartDeviceScan -> onStartDeviceScan()

            MenuAction.ToggleClickSound -> {
                val enabled = !_uiState.value.wheelClicksEnabled
                _uiState.update { state ->
                    state.copy(
                        wheelClicksEnabled = enabled,
                        statusBanner = if (enabled) "Wheel Clicks: On" else "Wheel Clicks: Off",
                    )
                }
                if (enabled) clickSoundPlayer?.playTick(heavy = false)
                persistPlaybackState()
            }

            MenuAction.ToggleHaptics -> {
                val enabled = !_uiState.value.wheelHapticsEnabled
                _uiState.update { state ->
                    state.copy(
                        wheelHapticsEnabled = enabled,
                        statusBanner = if (enabled) "Wheel Haptics: On" else "Wheel Haptics: Off",
                    )
                }
                persistPlaybackState()
            }

            is MenuAction.ShowInfo -> {
                _uiState.update { state ->
                    state.copy(statusBanner = action.message)
                }
            }

            MenuAction.OpenOnlineSearch -> {
                _uiState.update { state ->
                    state.copy(onlineState = state.onlineState.copy(isSearchOverlayOpen = true))
                }
            }

            MenuAction.RefreshOnlineBrowse -> refreshOnlineBrowse()

            MenuAction.LoadMoreOnlineSearch -> loadMoreOnlineSearch()

            is MenuAction.DownloadAndPlay -> {
                val track = findRemoteTrackById(action.remoteTrackId) ?: return
                val manager = downloadQueueManager ?: return
                val activeBefore = manager.state.value.activeCount
                manager.enqueue(track, playWhenReady = true)
                if (activeBefore >= 1) {
                    onOpenDownloadQueue()
                } else {
                    _uiState.update { it.copy(statusBanner = "Downloading ${track.title}…") }
                }
            }

            is MenuAction.RetryDownload -> {
                downloadQueueManager?.retry(action.remoteTrackId, playWhenReady = true)
                _uiState.update { it.copy(statusBanner = "Retrying download…") }
            }
        }
    }

    private fun handleTrackCompleted() {
        val state = _uiState.value
        val queue = state.playerState.queue
        if (queue.isEmpty()) return
        val nextIndex = QueueController.nextIndexOnCompletion(
            queueSize = queue.size,
            currentIndex = state.playerState.index,
            repeat = state.playerState.repeat,
        )
        if (nextIndex != null) {
            startQueuePlayback(
                queue = queue,
                startIndex = nextIndex,
                openNowPlaying = false,
                preserveOriginal = true,
            )
        } else {
            stopProgressTicker()
            _uiState.update { s ->
                s.copy(
                    playerState = s.playerState.copy(isPlaying = false, positionMs = 0),
                    statusBanner = "End of queue",
                )
            }
            persistPlaybackState()
            scheduleBannerClear()
        }
    }

    private fun startProgressTicker() {
        tickerJob?.cancel()
        tickCounter = 0
        val engine = audioEngine ?: return
        tickerJob = viewModelScope.launch {
            while (true) {
                delay(250L)
                if (_uiState.value.scrollFeedback.isRotating && _uiState.value.playerState.isScrubMode) {
                    continue
                }
                val pos = engine.currentPositionMs()
                val dur = engine.durationMs()
                _uiState.update { state ->
                    state.copy(
                        playerState = state.playerState.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0) dur else state.playerState.durationMs,
                        ),
                    )
                }
                tickCounter++
                if (tickCounter >= 12) {
                    tickCounter = 0
                    persistPlaybackState()
                }
            }
        }
    }

    private fun stopProgressTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun scheduleZoneFlashClear() {
        zoneFlashJob?.cancel()
        zoneFlashJob = viewModelScope.launch {
            delay(160L)
            _uiState.update { it.copy(activeZone = null) }
        }
    }

    private fun scheduleBannerClear(durationMs: Long = 1600L) {
        bannerJob?.cancel()
        bannerJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(statusBanner = null) }
        }
    }

    private fun scheduleWheelIdleReset() {
        wheelIdleJob?.cancel()
        wheelIdleJob = viewModelScope.launch {
            delay(260L)
            _uiState.update { state ->
                state.copy(
                    scrollFeedback = state.scrollFeedback.copy(isRotating = false, multiplier = 1),
                )
            }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appContext = context.applicationContext
                    val libraryRepo = LocalLibraryRepository(appContext)
                    val resourceFallback = appContext.getString(R.string.jamendo_client_id_fallback)
                    val jamendo = JamendoProvider(
                        libraryStore = libraryRepo,
                        cacheDir = appContext.cacheDir,
                        clientIdResolutionProvider = {
                            JamendoClientIdResolver.resolve(
                                buildConfigValue = BuildConfig.JAMENDO_CLIENT_ID,
                                resourceFallbackValue = resourceFallback,
                            )
                        },
                    )
                    return ClickDeckViewModel(
                        libraryStore = libraryRepo,
                        audioEngine = AndroidAudioEngine(appContext),
                        playbackStateStore = LocalPlaybackStateStore(appContext),
                        clickSoundPlayer = SynthesizedWheelClickPlayer(),
                        providerRegistry = ProviderRegistry(listOf(jamendo)),
                        audioScanner = MediaStoreAudioScanner(appContext),
                    ) as T
                }
            }
    }
}
