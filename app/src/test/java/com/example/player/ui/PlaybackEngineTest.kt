package com.example.player.ui

import android.net.Uri
import com.example.player.audio.AudioEngine
import com.example.player.data.ImportResult
import com.example.player.data.LibraryIndex
import com.example.player.data.LibraryStore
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

private class FakeAudioEngine : AudioEngine {
    override var onTrackCompleted: (() -> Unit)? = null
    override var onPlaybackError: ((String) -> Unit)? = null

    var lastPlayedPath: String? = null
    var positionMs: Int = 0
    var durationMsValue: Int = 180_000
    var playing: Boolean = false
    var released: Boolean = false

    override fun play(filePath: String, startPositionMs: Int): Boolean {
        lastPlayedPath = filePath
        positionMs = startPositionMs
        playing = true
        return true
    }

    override fun pause() {
        playing = false
    }

    override fun resume() {
        playing = true
    }

    override fun seekTo(positionMs: Int) {
        this.positionMs = positionMs
    }

    override fun currentPositionMs(): Int = positionMs
    override fun durationMs(): Int = durationMsValue
    override fun isPlaying(): Boolean = playing
    override fun release() {
        released = true
        playing = false
    }
}

private class StaticLibraryStore(private val tracks: List<Track>) : LibraryStore {
    override suspend fun loadAndReconcile(): Pair<LibraryIndex, Int> = LibraryIndex(tracks) to 0
    override suspend fun importAudioUris(uris: List<Uri>): ImportResult =
        ImportResult(0, 0, 0, 0, tracks)
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackEngineTest {

    private val testDispatcher = StandardTestDispatcher()

    private val tracks = listOf(
        Track("t1", "/audio/1.mp3", "Alpha", "Artist", "Album", 180),
        Track("t2", "/audio/2.mp3", "Beta", "Artist", "Album", 180),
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
    fun playPauseNextAndCompletion_controlSingleEngine() = runTest {
        val engine = FakeAudioEngine()
        val vm = ClickDeckViewModel(StaticLibraryStore(tracks), engine)
        advanceUntilIdle()

        // Navigate Main -> Music -> Songs and play track 0
        vm.onItemTap(0)
        vm.onItemTap(0)
        vm.onItemTap(0)

        assertTrue(vm.uiState.value.isNowPlayingOpen)
        assertTrue(vm.uiState.value.playerState.isPlaying)
        assertEquals("/audio/1.mp3", engine.lastPlayedPath)

        // Pause via wheel
        vm.onZonePress(WheelZone.PLAY_PAUSE)
        assertFalse(engine.isPlaying())
        assertFalse(vm.uiState.value.playerState.isPlaying)

        // Resume via wheel
        vm.onZonePress(WheelZone.PLAY_PAUSE)
        assertTrue(engine.isPlaying())

        // Track completion auto-advances to track 1
        engine.onTrackCompleted?.invoke()
        assertEquals(1, vm.uiState.value.playerState.index)
        assertEquals("/audio/2.mp3", engine.lastPlayedPath)

        // Track completion at end of queue stops cleanly
        engine.onTrackCompleted?.invoke()
        assertFalse(vm.uiState.value.playerState.isPlaying)
        assertEquals(0, vm.uiState.value.playerState.positionMs)
    }
}
