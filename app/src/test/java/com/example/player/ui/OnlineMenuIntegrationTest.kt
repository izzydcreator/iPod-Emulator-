package com.example.player.ui

import android.net.Uri
import com.example.player.data.ImportResult
import com.example.player.data.LibraryIndex
import com.example.player.data.LibraryStore
import com.example.player.model.ScreenRoute
import com.example.player.model.Track
import com.example.player.provider.BrowseResult
import com.example.player.provider.MusicProvider
import com.example.player.provider.ProviderRegistry
import com.example.player.provider.RemotePlaylist
import com.example.player.provider.RemoteTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnlineMenuIntegrationTest {

    private val testDispatcher = StandardTestDispatcher()

    private val emptyLibrary = object : LibraryStore {
        override suspend fun loadAndReconcile(): Pair<LibraryIndex, Int> = LibraryIndex() to 0
        override suspend fun importAudioUris(uris: List<Uri>): ImportResult =
            ImportResult(0, 0, 0, 0, emptyList())
    }

    private val sampleRemote1 = RemoteTrack(
        id = "jam-1",
        providerId = "jamendo",
        title = "Starlight Echo",
        artist = "Luna",
        album = "Orbit",
        durationSec = 200,
        audioUrl = "https://example.com/1.mp3",
    )

    private val sampleRemote2 = RemoteTrack(
        id = "jam-2",
        providerId = "jamendo",
        title = "Broken Signal",
        artist = "Static",
        album = "Noise",
        durationSec = 150,
        audioUrl = "https://example.com/2.mp3",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun mainAndMusicMenus_exposeOnlineEntries() = runTest {
        val fakeProvider = object : MusicProvider {
            override val id = "jamendo"
            override val name = "Jamendo"
            override suspend fun search(query: String, page: Int) = Result.success(emptyList<RemoteTrack>())
            override suspend fun browse() = Result.success(BrowseResult(emptyList()))
            override suspend fun download(track: RemoteTrack, onProgress: (Float) -> Unit) =
                Result.failure<Track>(IllegalStateException("unused"))
        }
        val vm = ClickDeckViewModel(emptyLibrary, providerRegistry = ProviderRegistry(listOf(fakeProvider)))
        advanceUntilIdle()

        assertTrue(vm.uiState.value.currentItems.any { it.label == "Online" })

        vm.onItemTap(0) // Main -> Music
        assertTrue(vm.uiState.value.currentItems.any { it.label == "Browse Online" })
        assertTrue(vm.uiState.value.currentItems.any { it.label == "Search Online" })
    }

    @Test
    fun searchSelectDownload_addsLocalTrackAndStartsPlayback() = runTest {
        val fakeProvider = object : MusicProvider {
            override val id = "jamendo"
            override val name = "Jamendo"
            override suspend fun search(query: String, page: Int) = Result.success(listOf(sampleRemote1, sampleRemote2))
            override suspend fun browse() = Result.success(BrowseResult(emptyList()))
            override suspend fun download(track: RemoteTrack, onProgress: (Float) -> Unit): Result<Track> {
                onProgress(0.5f)
                return Result.success(
                    Track(track.id, "/tmp/${track.id}.mp3", track.title, track.artist, track.album, track.durationSec),
                )
            }
        }
        val vm = ClickDeckViewModel(emptyLibrary, providerRegistry = ProviderRegistry(listOf(fakeProvider)))
        advanceUntilIdle()

        val onlineIdx = vm.uiState.value.currentItems.indexOfFirst { it.label == "Online" }
        vm.onItemTap(onlineIdx)
        val searchIdx = vm.uiState.value.currentItems.indexOfFirst { it.label == "Search Online" }
        vm.onItemTap(searchIdx)
        assertTrue(vm.uiState.value.onlineState.isSearchOverlayOpen)

        vm.onSearchQuerySubmit("starlight")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.onlineState.isSearchOverlayOpen)

        val trackIdx = vm.uiState.value.currentItems.indexOfFirst { it.label == "Starlight Echo" }
        assertTrue(trackIdx >= 0)
        vm.onItemTap(trackIdx)
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.tracks.size)
        assertEquals("jam-1", vm.uiState.value.tracks.first().id)
        assertTrue(vm.uiState.value.isNowPlayingOpen)
        assertEquals("Starlight Echo", vm.uiState.value.playerState.currentTrack?.title)
    }

    @Test
    fun queuingMultipleDownloads_opensDownloadingQueueScreen() = runTest {
        val gate = CompletableDeferred<Unit>()
        val fakeProvider = object : MusicProvider {
            override val id = "jamendo"
            override val name = "Jamendo"
            override suspend fun search(query: String, page: Int) = Result.success(emptyList<RemoteTrack>())
            override suspend fun browse() = Result.success(
                BrowseResult(listOf(RemotePlaylist("pl1", "jamendo", "Featured", "", listOf(sampleRemote1, sampleRemote2)))),
            )
            override suspend fun download(track: RemoteTrack, onProgress: (Float) -> Unit): Result<Track> {
                gate.await()
                return Result.failure(IllegalStateException("Network offline"))
            }
        }
        val vm = ClickDeckViewModel(emptyLibrary, providerRegistry = ProviderRegistry(listOf(fakeProvider)))
        advanceUntilIdle()

        val onlineIdx = vm.uiState.value.currentItems.indexOfFirst { it.label == "Online" }
        vm.onItemTap(onlineIdx)
        vm.onItemTap(0) // Browse Online
        advanceUntilIdle()
        vm.onItemTap(0) // Featured playlist

        vm.onItemTap(0) // Enqueue first
        vm.onItemTap(1) // Enqueue second -> opens Downloading… screen
        assertEquals(ScreenRoute.DownloadQueue, vm.uiState.value.currentRoute)

        gate.complete(Unit)
        advanceUntilIdle()

        val failedRows = vm.uiState.value.currentItems.filter { it.isFailed }
        assertEquals(2, failedRows.size)
        assertTrue(failedRows.all { it.trailingText == "Retry" })
    }
}
