package com.example.player.data

import android.net.Uri
import com.example.player.model.ScreenRoute
import com.example.player.model.Track
import com.example.player.ui.ClickDeckViewModel
import com.example.player.ui.ScanPhase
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceScannerTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun filters_enforceFiveSecondMinNonZeroSizeAndSupportedMime() {
        assertFalse(AudioScanFilters.isValidTrack(4_999L, 1_000_000L, "audio/mpeg", "short.mp3"))
        assertFalse(AudioScanFilters.isValidTrack(180_000L, 0L, "audio/mpeg", "empty.mp3"))
        assertFalse(AudioScanFilters.isValidTrack(180_000L, 1_000_000L, "video/mp4", "clip.mp4"))

        assertTrue(AudioScanFilters.isValidTrack(5_000L, 500_000L, "audio/mpeg", "song.mp3"))
        assertTrue(AudioScanFilters.isValidTrack(120_000L, 800_000L, "audio/x-m4a", "song.m4a"))
        assertTrue(AudioScanFilters.isValidTrack(120_000L, 800_000L, "audio/flac", "song.flac"))
        assertTrue(AudioScanFilters.isValidTrack(120_000L, 800_000L, "audio/ogg", "song.ogg"))
        assertTrue(AudioScanFilters.isValidTrack(120_000L, 800_000L, "audio/aac", "song.aac"))
        assertTrue(AudioScanFilters.isValidTrack(120_000L, 800_000L, "audio/wav", "song.wav"))
    }

    @Test
    fun deduplicator_dedupesByUriThenFingerprintAndPreservesJamendoTracks() {
        val jamendoTrack = Track(
            id = "jam-999",
            path = "/data/user/0/com.aistudio.clickdeck/files/library_audio/jam-999.mp3",
            title = "Cloud Drift",
            artist = "Solaris",
            album = "Jamendo",
            durationSec = 200,
            sizeBytes = 3_200_000L,
        )
        val existingScanned = Track(
            id = "scan-1",
            path = "content://media/external/audio/media/10",
            title = "Evening Walk",
            artist = "Lo-Fi Club",
            album = "Tape 1",
            durationSec = 180,
            sizeBytes = 2_400_000L,
        )
        val staleScanned = Track(
            id = "scan-stale",
            path = "content://media/external/audio/media/99",
            title = "Deleted Song",
            artist = "Gone",
            album = "Old",
            durationSec = 150,
            sizeBytes = 1_500_000L,
        )

        val incoming = listOf(
            // Exact URI duplicate
            ScannedAudioFile("content://media/external/audio/media/10", "Evening Walk", "Lo-Fi Club", "Tape 1", 180_000L, 1, 7L, 2_400_000L, "walk.mp3"),
            // Metadata + size duplicate (different URI)
            ScannedAudioFile("content://media/external/audio/media/11", "cloud drift", "solaris", "Other", 200_000L, 2, 8L, 3_200_000L, "drift.mp3"),
            // Genuinely new track
            ScannedAudioFile("content://media/external/audio/media/12", "Night Train", "Synthwave", "Neon", 210_000L, 3, 9L, 4_100_000L, "train.flac"),
        )

        val result = ScanDeduplicator.merge(
            existingTracks = listOf(jamendoTrack, existingScanned, staleScanned),
            scannedFiles = incoming,
            pruneMissingContentUris = true,
            contentUriExists = { uri -> !uri.endsWith("/99") },
        )

        assertEquals(1, result.addedTracks.size)
        assertEquals("Night Train", result.addedTracks.first().title)
        assertEquals(2, result.skippedDuplicates)
        assertEquals(1, result.removedMissingCount)
        assertTrue(result.mergedTracks.any { it.id == "jam-999" })
        assertFalse(result.mergedTracks.any { it.id == "scan-stale" })

        // Re-scan should add 0 new tracks
        val rescan = ScanDeduplicator.merge(
            existingTracks = result.mergedTracks,
            scannedFiles = incoming,
            pruneMissingContentUris = true,
            contentUriExists = { true },
        )
        assertEquals(0, rescan.addedTracks.size)
        assertEquals(3, rescan.skippedDuplicates)
    }

    @Test
    fun libraryCodec_roundTripsScanFieldsAndKeepsContentUrisOnReconcile() {
        val original = LibraryIndex(
            tracks = listOf(
                Track(
                    id = "scan-abc",
                    path = "content://media/external/audio/media/42",
                    title = "Analog Glow",
                    artist = "Pulse",
                    album = "Cassette",
                    durationSec = 195,
                    artworkPath = "/tmp/album_5.jpg",
                    sizeBytes = 5_120_000L,
                    trackNumber = 4,
                    albumId = 5L,
                ),
            ),
        )
        val encoded = LibraryIndexCodec.encode(original)
        val decoded = LibraryIndexCodec.decode(encoded)
        assertEquals(original.tracks.first(), decoded.tracks.first())

        val (kept, removed) = LibraryIndexCodec.reconcileMissing(decoded.tracks)
        assertEquals(1, kept.size)
        assertEquals(0, removed)
    }

    @Test
    fun viewModel_scanDeviceFlowHandlesPermissionDeniedGrantAndSummary() = runTest {
        val fakeScanner = object : AudioScanner {
            override suspend fun scanAudioFiles(onFoundCount: (Int) -> Unit): List<ScannedAudioFile> {
                val items = listOf(
                    ScannedAudioFile("content://media/external/audio/media/1", "Song One", "Artist A", "Album 1", 120_000L, 1, 10L, 1_000_000L, "1.mp3"),
                    ScannedAudioFile("content://media/external/audio/media/2", "Song Two", "Artist B", "Album 2", 180_000L, 2, 11L, 2_000_000L, "2.mp3"),
                )
                onFoundCount(items.size)
                return items
            }
        }
        val fakeStore = object : LibraryStore {
            private var current = emptyList<Track>()
            override suspend fun loadAndReconcile() = LibraryIndex(current) to 0
            override suspend fun importAudioUris(uris: List<Uri>) = ImportResult(0, 0, 0, 0, current)
            override suspend fun importScannedAudioFiles(
                scanned: List<ScannedAudioFile>,
                artResolver: (Long?) -> String?,
                contentUriExists: (String) -> Boolean,
                pruneMissingContentUris: Boolean,
            ): ScanSummary {
                val merged = ScanDeduplicator.merge(current, scanned, artResolver)
                current = merged.mergedTracks
                return ScanSummary(scanned.size, merged.addedTracks.size, merged.skippedDuplicates, 0, current)
            }
        }

        val vm = ClickDeckViewModel(libraryStore = fakeStore, audioScanner = fakeScanner)
        advanceUntilIdle()

        vm.onItemTap(0) // Main -> Music
        val scanIdx = vm.uiState.value.currentItems.indexOfFirst { it.label == "Scan Device" }
        assertTrue(scanIdx >= 0)
        vm.onItemTap(scanIdx)
        assertEquals(ScreenRoute.DeviceScan, vm.uiState.value.currentRoute)
        assertEquals(1L, vm.uiState.value.scanPermissionRequestId)

        // Denied shows PermissionDenied state
        vm.onScanPermissionResult(granted = false)
        assertTrue(vm.uiState.value.scanPhase is ScanPhase.PermissionDenied)

        // Retry + Grant completes scan and populates tracks
        vm.onStartDeviceScan()
        assertEquals(2L, vm.uiState.value.scanPermissionRequestId)
        vm.onScanPermissionResult(granted = true)
        advanceUntilIdle()

        val complete = vm.uiState.value.scanPhase as ScanPhase.Complete
        assertEquals(2, complete.addedCount)
        assertEquals(0, complete.skippedCount)
        assertEquals(2, vm.uiState.value.tracks.size)

        vm.onOpenSongsAfterScan()
        assertEquals(ScreenRoute.Songs, vm.uiState.value.currentRoute)
    }
}
