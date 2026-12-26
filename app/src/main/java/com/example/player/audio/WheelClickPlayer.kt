package com.example.player.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

interface ClickSoundPlayer {
    fun playTick(heavy: Boolean = false)
    fun release()
}

/**
 * Synthesizes a crisp, zero-latency classic mechanical wheel click sound
 * entirely in memory using [AudioTrack.MODE_STATIC]. Zero audio assets or permissions needed.
 */
class SynthesizedWheelClickPlayer : ClickSoundPlayer {
    private var tickTrack: AudioTrack? = null
    private var buttonTrack: AudioTrack? = null

    init {
        tickTrack = runCatching { buildClickTrack(freqHz = 2850.0, durationMs = 9, gain = 0.34) }.getOrNull()
        buttonTrack = runCatching { buildClickTrack(freqHz = 1650.0, durationMs = 14, gain = 0.42) }.getOrNull()
    }

    override fun playTick(heavy: Boolean) {
        val track = (if (heavy) buttonTrack else tickTrack) ?: return
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
            track.reloadStaticData()
            track.play()
        }
    }

    override fun release() {
        runCatching { tickTrack?.release() }
        runCatching { buttonTrack?.release() }
        tickTrack = null
        buttonTrack = null
    }

    private fun buildClickTrack(freqHz: Double, durationMs: Int, gain: Double): AudioTrack {
        val sampleRate = 24000
        val count = (sampleRate * durationMs) / 1000
        val pcm = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate.toDouble()
            // Rapid exponential decay gives an authentic tactile piezo/clicker tick
            val env = exp(-t * 420.0)
            val body = sin(2.0 * PI * freqHz * t) * 0.72 + sin(2.0 * PI * (freqHz * 1.9) * t) * 0.28
            val sample = (body * env * gain * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcm[i] = sample.toShort()
        }

        val bufferBytes = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(pcm, 0, pcm.size)
        return track
    }
}
