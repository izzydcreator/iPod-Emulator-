package com.example.player.data

import com.example.player.model.RepeatMode
import com.example.player.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackPersistenceTest {

    private val library = listOf(
        Track("t1", "/1.mp3", "One", "A", "Alb", 120),
        Track("t2", "/2.mp3", "Two", "A", "Alb", 180),
        Track("t3", "/3.mp3", "Three", "B", "Alb2", 200),
    )

    @Test
    fun encodeDecode_roundTripsSnapshot() {
        val original = PersistedPlaybackSnapshot(
            queueTrackIds = listOf("t2", "t3", "t1"),
            originalQueueTrackIds = listOf("t1", "t2", "t3"),
            currentTrackId = "t3",
            positionMs = 45_250,
            shuffle = true,
            repeat = RepeatMode.ALL,
            wheelClicksEnabled = true,
            wheelHapticsEnabled = false,
        )

        val json = PlaybackSnapshotCodec.encode(original)
        val decoded = PlaybackSnapshotCodec.decode(json)

        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun reconcile_restoresPausedAtSavedPositionAndSkipsDeletedTracks() {
        val snapshot = PersistedPlaybackSnapshot(
            queueTrackIds = listOf("deleted-id", "t2", "t3"),
            originalQueueTrackIds = listOf("t1", "t2", "t3"),
            currentTrackId = "t3",
            positionMs = 62_000,
            shuffle = true,
            repeat = RepeatMode.ONE,
        )

        val restored = PlaybackSnapshotCodec.reconcile(snapshot, library)
        assertFalse(restored.isPlaying)
        assertEquals(listOf("t2", "t3"), restored.queue.map { it.id })
        assertEquals(1, restored.index)
        assertEquals(62_000, restored.positionMs)
        assertEquals(true, restored.shuffle)
        assertEquals(RepeatMode.ONE, restored.repeat)
    }
}
