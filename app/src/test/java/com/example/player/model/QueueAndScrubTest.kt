package com.example.player.model

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueAndScrubTest {

    private val queue = listOf(
        Track("t1", "/1.mp3", "One", "A", "Alb", 120),
        Track("t2", "/2.mp3", "Two", "A", "Alb", 120),
        Track("t3", "/3.mp3", "Three", "A", "Alb", 120),
        Track("t4", "/4.mp3", "Four", "A", "Alb", 120),
    )

    @Test
    fun toggleShuffle_keepsCurrentTrackAndRestoresOriginalOrder() {
        val (shuffled, shuffledIdx) = QueueController.toggleShuffle(
            currentQueue = queue,
            originalQueue = queue,
            currentIndex = 2, // "t3"
            enableShuffle = true,
            random = Random(42),
        )
        assertEquals(0, shuffledIdx)
        assertEquals("t3", shuffled.first().id)
        assertEquals(4, shuffled.map { it.id }.toSet().size)

        val (restored, restoredIdx) = QueueController.toggleShuffle(
            currentQueue = shuffled,
            originalQueue = queue,
            currentIndex = shuffledIdx,
            enableShuffle = false,
        )
        assertEquals(queue, restored)
        assertEquals(2, restoredIdx)
    }

    @Test
    fun repeatModes_controlSkipAndCompletion() {
        // OFF
        assertNull(QueueController.nextIndexOnSkip(4, 3, RepeatMode.OFF))
        assertNull(QueueController.prevIndexOnSkip(4, 0, RepeatMode.OFF))
        assertNull(QueueController.nextIndexOnCompletion(4, 3, RepeatMode.OFF))

        // ALL wraps around cleanly
        assertEquals(0, QueueController.nextIndexOnSkip(4, 3, RepeatMode.ALL))
        assertEquals(3, QueueController.prevIndexOnSkip(4, 0, RepeatMode.ALL))
        assertEquals(0, QueueController.nextIndexOnCompletion(4, 3, RepeatMode.ALL))

        // ONE replays same index on completion but still allows manual skip
        assertEquals(2, QueueController.nextIndexOnCompletion(4, 2, RepeatMode.ONE))
        assertEquals(3, QueueController.nextIndexOnSkip(4, 2, RepeatMode.ONE))
    }

    @Test
    fun scrubPositionMs_scalesWithAccelerationAndClampsBounds() {
        assertEquals(4_000, QueueController.scrubPositionMs(0, 60_000, deltaTicks = 2, multiplier = 1))
        assertEquals(15_000, QueueController.scrubPositionMs(5_000, 60_000, deltaTicks = 2, multiplier = 2))
        assertEquals(60_000, QueueController.scrubPositionMs(55_000, 60_000, deltaTicks = 3, multiplier = 3))
        assertEquals(0, QueueController.scrubPositionMs(2_000, 60_000, deltaTicks = -5, multiplier = 1))
    }
}
