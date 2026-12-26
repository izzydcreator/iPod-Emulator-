package com.example.player.data

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MetadataAndIntentTest {

    @Test
    fun parseFilenameFallback_splitsArtistAndTitle() {
        val (title, artist) = TrackMetadataParser.parseFilenameFallback("Kaito_Mori - Silverline_Express.mp3")
        assertEquals("Silverline Express", title)
        assertEquals("Kaito Mori", artist)

        val (soloTitle, soloArtist) = TrackMetadataParser.parseFilenameFallback("late_night_tape.flac")
        assertEquals("late night tape", soloTitle)
        assertNull(soloArtist)
    }

    @Test
    fun sharedIntentParser_handlesSendMultipleAndView() {
        val uri1 = Uri.parse("content://media/audio/1")
        val uri2 = Uri.parse("content://media/audio/2")

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mpeg"
            putExtra(Intent.EXTRA_STREAM, uri1)
        }
        assertEquals(listOf(uri1), SharedIntentParser.extractAudioUris(sendIntent))

        val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "audio/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(uri1, uri2))
        }
        assertEquals(listOf(uri1, uri2), SharedIntentParser.extractAudioUris(multiIntent))

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri2, "audio/ogg")
        }
        assertEquals(listOf(uri2), SharedIntentParser.extractAudioUris(viewIntent))
    }
}
