package com.example.player.ui

import android.net.Uri
import com.example.player.data.ImportResult
import com.example.player.data.LibraryIndex
import com.example.player.data.LibraryStore
import com.example.player.model.ScreenRoute
import com.example.player.model.Track
import com.example.player.model.WheelZone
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

private class FakeLibraryStore(
    private val initialTracks: List<Track>,
) : LibraryStore {
    override suspend fun loadAndReconcile(): Pair<LibraryIndex, Int> =
        LibraryIndex(tracks = initialTracks) to 0

    override suspend fun importAudioUris(uris: List<Uri>): ImportResult =
        ImportResult(0, 0, 0, 0, initialTracks)
}

@OptIn(ExperimentalCoroutinesApi::class)
class NavigationStackTest {

    private val testDispatcher = StandardTestDispatcher()

    private val sampleTracks = listOf(
        Track("t1", "/tmp/1.mp3", "Midnight Cassette", "Neon Transit", "After Hours", 214),
        Track("t2", "/tmp/2.mp3", "Silverline Express", "Kaito Mori", "Station 04", 186),
        Track("t3", "/tmp/3.mp3", "Platform Rain", "Kaito Mori", "Station 04", 262),
        Track("t4", "/tmp/4.mp3", "Analog Rain", "Harbor Lights", "Wet Pavement", 203),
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
    fun pushPopAndCursorRestore_workAcrossFullArtistAlbumFlow() = runTest {
        val vm = ClickDeckViewModel(FakeLibraryStore(sampleTracks))
        advanceUntilIdle()
        assertEquals(listOf("main"), vm.uiState.value.navStack.map { it.route.stackKey })

        // main -> music
        vm.onZonePress(WheelZone.SELECT)
        assertEquals(ScreenRoute.Music, vm.uiState.value.currentRoute)

        // Move to Artists (index 2) and push
        vm.onWheelRotate(deltaTicks = 2, multiplier = 1, angleRad = 0f)
        assertEquals(2, vm.uiState.value.selectedIndex)
        vm.onZonePress(WheelZone.SELECT)
        assertEquals(ScreenRoute.Artists, vm.uiState.value.currentRoute)

        // Select Kaito Mori -> ArtistDetail
        val kaitoIndex = vm.uiState.value.currentItems.indexOfFirst { it.label == "Kaito Mori" }
        assertTrue("Expected Kaito Mori in Artists list", kaitoIndex >= 0)
        vm.onItemTap(kaitoIndex)
        assertEquals(ScreenRoute.ArtistDetail("Kaito Mori"), vm.uiState.value.currentRoute)

        // Select album "Station 04" -> AlbumDetail
        val albumIndex = vm.uiState.value.currentItems.indexOfFirst { it.label == "Station 04" }
        assertTrue("Expected Station 04 album", albumIndex >= 0)
        vm.onItemTap(albumIndex)
        assertEquals(5, vm.uiState.value.navStack.size)

        // Pop back to ArtistDetail -> restores album index
        vm.onZonePress(WheelZone.MENU)
        assertEquals(ScreenRoute.ArtistDetail("Kaito Mori"), vm.uiState.value.currentRoute)
        assertEquals(albumIndex, vm.uiState.value.selectedIndex)

        // Pop back to Artists -> restores Kaito index
        vm.onZonePress(WheelZone.MENU)
        assertEquals(ScreenRoute.Artists, vm.uiState.value.currentRoute)
        assertEquals(kaitoIndex, vm.uiState.value.selectedIndex)

        // Pop back to Music -> restores Artists index (2)
        vm.onZonePress(WheelZone.MENU)
        assertEquals(ScreenRoute.Music, vm.uiState.value.currentRoute)
        assertEquals(2, vm.uiState.value.selectedIndex)
    }

    @Test
    fun nowPlaying_isModalOverlayNotStackEntry() = runTest {
        val vm = ClickDeckViewModel(FakeLibraryStore(sampleTracks))
        advanceUntilIdle()
        vm.onItemTap(0) // main -> music
        vm.onItemTap(0) // music -> songs
        val stackBeforePlay = vm.uiState.value.navStack

        // Select second song -> opens Now Playing modal
        vm.onItemTap(1)
        assertTrue(vm.uiState.value.isNowPlayingOpen)
        assertEquals(stackBeforePlay.size, vm.uiState.value.navStack.size)
        assertEquals(1, vm.uiState.value.playerState.index)

        // NEXT advances track in queue
        vm.onZonePress(WheelZone.NEXT)
        assertEquals(2, vm.uiState.value.playerState.index)

        // MENU closes Now Playing without popping navigation stack
        vm.onZonePress(WheelZone.MENU)
        assertFalse(vm.uiState.value.isNowPlayingOpen)
        assertEquals(ScreenRoute.Songs, vm.uiState.value.currentRoute)
        assertEquals(1, vm.uiState.value.selectedIndex)
    }

    @Test
    fun emptyLibrary_showsImportPromptInSongs() = runTest {
        val vm = ClickDeckViewModel(FakeLibraryStore(emptyList()))
        advanceUntilIdle()
        vm.onItemTap(0) // main -> music
        vm.onItemTap(0) // music -> songs
        assertEquals(1, vm.uiState.value.currentItems.size)
        assertEquals("Import Audio Files…", vm.uiState.value.currentItems.first().label)
    }
}
