package com.example.player.data

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/**
 * Extracts audio file URIs from incoming share/view intents cleanly across API levels.
 */
object SharedIntentParser {
    fun extractAudioUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val uris = linkedSetOf<Uri>()

        when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.let(uris::add)
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.forEach { if (it != null) uris.add(it) }
            }

            Intent.ACTION_VIEW -> {
                intent.data?.let(uris::add)
            }
        }

        // Also inspect clipData fallback (some file managers supply URIs via ClipData)
        val clip = intent.clipData
        if (uris.isEmpty() && clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let(uris::add)
            }
        }

        return uris.toList()
    }
}

/**
 * Parses clean title & artist fallbacks from raw filenames like "Kaito Mori - Silverline Express".
 */
object TrackMetadataParser {
    fun parseFilenameFallback(rawName: String): Pair<String, String?> {
        val base = rawName.substringBeforeLast('.').replace('_', ' ').trim()
        if (base.isEmpty()) return "Untitled" to null

        val separators = listOf(" - ", " – ", " — ")
        for (sep in separators) {
            if (base.contains(sep)) {
                val left = base.substringBefore(sep).trim()
                val right = base.substringAfter(sep).trim()
                if (left.isNotEmpty() && right.isNotEmpty()) {
                    return right to left // (title, artist)
                }
            }
        }
        return base to null
    }
}
