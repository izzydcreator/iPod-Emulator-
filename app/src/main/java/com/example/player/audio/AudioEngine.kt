package com.example.player.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import java.io.File
import java.io.FileInputStream

/**
 * Abstraction for the single offline audio playback engine so playback logic
 * stays unit-testable without an emulator.
 */
interface AudioEngine {
    var onTrackCompleted: (() -> Unit)?
    var onPlaybackError: ((String) -> Unit)?

    fun play(filePath: String, startPositionMs: Int = 0): Boolean
    fun pause()
    fun resume()
    fun seekTo(positionMs: Int)
    fun currentPositionMs(): Int
    fun durationMs(): Int
    fun isPlaying(): Boolean
    fun release()
}

/**
 * Single managed Android [MediaPlayer] instance for offline local files
 * (`mp3`, `m4a`, `wav`, `flac`, `ogg`, `aac`) in app-private storage or `content://` URIs.
 */
class AndroidAudioEngine(
    private val context: Context? = null,
) : AudioEngine {
    override var onTrackCompleted: (() -> Unit)? = null
    override var onPlaybackError: ((String) -> Unit)? = null

    private var player: MediaPlayer? = null
    private var isPrepared: Boolean = false

    override fun play(filePath: String, startPositionMs: Int): Boolean {
        val isContentUri = filePath.startsWith("content://")
        if (!isContentUri) {
            val file = File(filePath)
            if (!file.exists() || !file.canRead()) {
                onPlaybackError?.invoke("Audio file not found")
                return false
            }
        } else if (context == null) {
            onPlaybackError?.invoke("Content URI playback unavailable")
            return false
        }

        return try {
            val mp = ensurePlayer()
            isPrepared = false
            mp.reset()
            if (isContentUri) {
                mp.setDataSource(context!!, Uri.parse(filePath))
            } else {
                FileInputStream(File(filePath)).use { fis ->
                    mp.setDataSource(fis.fd)
                }
            }
            mp.prepare()
            isPrepared = true
            if (startPositionMs > 0) {
                mp.seekTo(startPositionMs.coerceAtMost(mp.duration.coerceAtLeast(0)))
            }
            mp.start()
            true
        } catch (_: Exception) {
            isPrepared = false
            onPlaybackError?.invoke("Could not play this audio format")
            false
        }
    }

    override fun pause() {
        runCatching {
            val mp = player ?: return
            if (isPrepared && mp.isPlaying) {
                mp.pause()
            }
        }
    }

    override fun resume() {
        runCatching {
            val mp = player ?: return
            if (isPrepared && !mp.isPlaying) {
                mp.start()
            }
        }
    }

    override fun seekTo(positionMs: Int) {
        runCatching {
            val mp = player ?: return
            if (isPrepared) {
                val safe = positionMs.coerceIn(0, mp.duration.coerceAtLeast(0))
                mp.seekTo(safe)
            }
        }
    }

    override fun currentPositionMs(): Int = runCatching {
        val mp = player ?: return 0
        if (isPrepared) mp.currentPosition.coerceAtLeast(0) else 0
    }.getOrDefault(0)

    override fun durationMs(): Int = runCatching {
        val mp = player ?: return 0
        if (isPrepared) mp.duration.coerceAtLeast(0) else 0
    }.getOrDefault(0)

    override fun isPlaying(): Boolean = runCatching {
        val mp = player ?: return false
        isPrepared && mp.isPlaying
    }.getOrDefault(false)

    override fun release() {
        runCatching {
            player?.setOnCompletionListener(null)
            player?.setOnErrorListener(null)
            player?.release()
        }
        player = null
        isPrepared = false
    }

    private fun ensurePlayer(): MediaPlayer {
        player?.let { return it }
        return MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build(),
            )
            setOnCompletionListener {
                onTrackCompleted?.invoke()
            }
            setOnErrorListener { _, _, _ ->
                isPrepared = false
                onPlaybackError?.invoke("Playback error")
                true
            }
        }.also { player = it }
    }
}
