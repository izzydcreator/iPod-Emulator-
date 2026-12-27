package com.example.player.provider

import com.example.player.data.ImportResult
import com.example.player.data.LibraryIndex
import com.example.player.data.LibraryStore
import com.example.player.model.Track
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JamendoProviderTest {

    private val fakeLibraryStore = object : LibraryStore {
        override suspend fun loadAndReconcile(): Pair<LibraryIndex, Int> = LibraryIndex() to 0
        override suspend fun importAudioUris(uris: List<Uri>): ImportResult =
            ImportResult(0, 0, 0, 0, emptyList())
        override suspend fun indexDownloadedFile(
            tempFile: File,
            suggestedId: String,
            extension: String,
            fallbackTitle: String,
            fallbackArtist: String,
            fallbackAlbum: String,
            fallbackDurationSec: Int,
            artworkBytes: ByteArray?,
        ): Track? = null
    }

    @Test
    fun parseTracks_prefersAudioDownloadAndFallsBackToStream() {
        val raw = """
            {
              "headers": { "status": "success", "code": 0 },
              "results": [
                {
                  "id": "101",
                  "name": "Night Drive",
                  "artist_name": "SynthWave",
                  "album_name": "Midnight",
                  "duration": 215,
                  "audiodownload_allowed": true,
                  "audiodownload": "https://prod-1.storage.jamendo.com/download/101.mp3",
                  "audio": "https://prod-1.storage.jamendo.com/stream/101.mp3",
                  "image": "https://usercontent.jamendo.com/101.jpg"
                },
                {
                  "id": "102",
                  "name": "Stream Only",
                  "artist_name": "Echoes",
                  "album_name": "Horizon",
                  "duration": 180,
                  "audiodownload_allowed": false,
                  "audiodownload": "https://prod-1.storage.jamendo.com/download/102.mp3",
                  "audio": "http://prod-1.storage.jamendo.com/stream/102.mp3",
                  "album_image": "http://usercontent.jamendo.com/102.jpg"
                },
                {
                  "id": "103",
                  "name": "No Audio URL",
                  "artist_name": "Ghost",
                  "audio": "",
                  "audiodownload": ""
                }
              ]
            }
        """.trimIndent()

        val tracks = JamendoJsonParser.parseTracksResponse(raw).getOrThrow()
        assertEquals(2, tracks.size)

        assertEquals("jam-101", tracks[0].id)
        assertEquals("https://prod-1.storage.jamendo.com/download/101.mp3", tracks[0].audioUrl)
        assertEquals("Night Drive", tracks[0].title)
        assertEquals("SynthWave", tracks[0].artist)
        assertEquals(215, tracks[0].durationSec)

        // Falls back to stream URL upgraded to HTTPS when audiodownload is disallowed
        assertEquals("jam-102", tracks[1].id)
        assertEquals("https://prod-1.storage.jamendo.com/stream/102.mp3", tracks[1].audioUrl)
        assertEquals("https://usercontent.jamendo.com/102.jpg", tracks[1].artworkUrl)
    }

    @Test
    fun parseTracks_returnsFailureOnApiErrorHeader() {
        val raw = """
            {
              "headers": {
                "status": "failed",
                "code": 5,
                "error_message": "Invalid client_id"
              },
              "results": []
            }
        """.trimIndent()

        val result = JamendoJsonParser.parseTracksResponse(raw)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Invalid client_id") == true)
    }

    @Test
    fun searchAndBrowse_failCleanlyWhenClientIdMissingOrPlaceholder() = runBlocking {
        val blankProvider = JamendoProvider(
            libraryStore = fakeLibraryStore,
            cacheDir = File(System.getProperty("java.io.tmpdir") ?: "."),
            clientIdProvider = { "" },
        )
        val placeholderProvider = JamendoProvider(
            libraryStore = fakeLibraryStore,
            cacheDir = File(System.getProperty("java.io.tmpdir") ?: "."),
            clientIdProvider = { "YOUR_JAMENDO_CLIENT_ID" },
        )

        assertTrue(blankProvider.search("ambient").isFailure)
        assertTrue(blankProvider.browse().isFailure)
        assertTrue(placeholderProvider.search("ambient").isFailure)
        assertTrue(placeholderProvider.browse().isFailure)
    }
}
