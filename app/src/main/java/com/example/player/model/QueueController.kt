package com.example.player.model

import kotlin.random.Random

/**
 * Pure queue transition helpers respecting Shuffle and Repeat (OFF / ALL / ONE).
 */
object QueueController {

    fun nextRepeatMode(current: RepeatMode): RepeatMode = when (current) {
        RepeatMode.OFF -> RepeatMode.ALL
        RepeatMode.ALL -> RepeatMode.ONE
        RepeatMode.ONE -> RepeatMode.OFF
    }

    /**
     * Toggles shuffle while keeping the currently playing track seamlessly active.
     * Returns Pair(newActiveQueue, newIndex).
     */
    fun toggleShuffle(
        currentQueue: List<Track>,
        originalQueue: List<Track>,
        currentIndex: Int,
        enableShuffle: Boolean,
        random: Random = Random.Default,
    ): Pair<List<Track>, Int> {
        if (currentQueue.isEmpty()) return currentQueue to 0
        val currentTrack = currentQueue.getOrNull(currentIndex) ?: currentQueue.first()

        return if (enableShuffle) {
            val others = currentQueue.filterIndexed { idx, _ -> idx != currentIndex }.shuffled(random)
            (listOf(currentTrack) + others) to 0
        } else {
            val restored = if (originalQueue.isNotEmpty()) originalQueue else currentQueue
            val restoredIndex = restored.indexOfFirst { it.id == currentTrack.id }.coerceAtLeast(0)
            restored to restoredIndex
        }
    }

    /**
     * Resolves the next track index on explicit NEXT press.
     * Returns null when already at the end with RepeatMode.OFF.
     */
    fun nextIndexOnSkip(
        queueSize: Int,
        currentIndex: Int,
        repeat: RepeatMode,
    ): Int? {
        if (queueSize <= 0) return null
        return when {
            currentIndex < queueSize - 1 -> currentIndex + 1
            repeat == RepeatMode.ALL -> 0
            else -> null
        }
    }

    /**
     * Resolves the previous track index on explicit PREV press (when <= 3s elapsed).
     * Returns null when already at start with RepeatMode.OFF.
     */
    fun prevIndexOnSkip(
        queueSize: Int,
        currentIndex: Int,
        repeat: RepeatMode,
    ): Int? {
        if (queueSize <= 0) return null
        return when {
            currentIndex > 0 -> currentIndex - 1
            repeat == RepeatMode.ALL -> queueSize - 1
            else -> null
        }
    }

    /**
     * Resolves what happens when a track finishes playing naturally.
     * Returns null when playback should stop cleanly at end of queue.
     */
    fun nextIndexOnCompletion(
        queueSize: Int,
        currentIndex: Int,
        repeat: RepeatMode,
    ): Int? {
        if (queueSize <= 0) return null
        return when (repeat) {
            RepeatMode.ONE -> currentIndex.coerceIn(0, queueSize - 1)
            RepeatMode.ALL -> (currentIndex + 1) % queueSize
            RepeatMode.OFF -> if (currentIndex < queueSize - 1) currentIndex + 1 else null
        }
    }

    /**
     * Computes new scrub seek position in milliseconds from wheel detent ticks & acceleration.
     */
    fun scrubPositionMs(
        currentPosMs: Int,
        durationMs: Int,
        deltaTicks: Int,
        multiplier: Int,
    ): Int {
        if (durationMs <= 0 || deltaTicks == 0) return currentPosMs.coerceAtLeast(0)
        val stepMs = when {
            multiplier >= 3 -> 10_000
            multiplier == 2 -> 5_000
            else -> 2_000
        }
        return (currentPosMs + deltaTicks * stepMs).coerceIn(0, durationMs)
    }
}
