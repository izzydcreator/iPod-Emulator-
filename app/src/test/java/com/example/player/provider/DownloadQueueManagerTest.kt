package com.example.player.provider

import com.example.player.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadQueueManagerTest {

    private class FakeMusicProvider(
        private val shouldFailOnceIds: MutableSet<String> = mutableSetOf(),
    ) : MusicProvider {
        override val id = "fake"
        override val name = "Fake"
        val startedOrder = mutableListOf<String>()
        val completedOrder = mutableListOf<String>()

        override suspend fun search(query: String, page: Int): Result<List<RemoteTrack>> =
            Result.success(emptyList())

        override suspend fun browse(): Result<BrowseResult> =
            Result.success(BrowseResult(emptyList()))

        override suspend fun download(
            track: RemoteTrack,
            onProgress: (Float) -> Unit,
        ): Result<Track> {
            startedOrder.add(track.id)
            onProgress(0.5f)
            if (shouldFailOnceIds.remove(track.id)) {
                return Result.failure(IllegalStateException("Network timeout"))
            }
            onProgress(1f)
            completedOrder.add(track.id)
            return Result.success(
                Track(
                    id = "local-${track.id}",
                    path = "/files/${track.id}.mp3",
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationSec = track.durationSec,
                ),
            )
        }
    }

    @Test
    fun queue_downloadsSequentiallyAndContinuesAfterFailureThenRetries() = runTest {
        val provider = FakeMusicProvider(shouldFailOnceIds = mutableSetOf("r1"))
        val indexedCallbacks = mutableListOf<Pair<String, Boolean>>()

        val manager = DownloadQueueManager(
            scope = this,
            providerLookup = { provider },
            onTrackDownloaded = { remote, _, playWhenReady ->
                indexedCallbacks.add(remote.id to playWhenReady)
            },
        )

        val t1 = RemoteTrack("r1", "fake", "One", "A", "Alb", 120, "https://example.com/1.mp3")
        val t2 = RemoteTrack("r2", "fake", "Two", "A", "Alb", 150, "https://example.com/2.mp3")

        manager.enqueue(t1, playWhenReady = true)
        manager.enqueue(t2, playWhenReady = false)
        advanceUntilIdle()

        assertEquals(listOf("r1", "r2"), provider.startedOrder)
        assertTrue(manager.state.value.statusOf("r1") is DownloadItemStatus.Failed)
        assertTrue(manager.state.value.statusOf("r2") is DownloadItemStatus.Completed)
        assertEquals(listOf("r2" to false), indexedCallbacks)

        // Retry failed track without re-running completed ones
        manager.retry("r1")
        advanceUntilIdle()

        assertTrue(manager.state.value.statusOf("r1") is DownloadItemStatus.Completed)
        assertEquals(listOf("r2" to false, "r1" to true), indexedCallbacks)
    }
}
