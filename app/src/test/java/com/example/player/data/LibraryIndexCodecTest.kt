package com.example.player.data

import com.example.player.model.Playlist
import com.example.player.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryIndexCodecTest {

    @Test
    fun encodeAndDecode_roundTripsTracksAndPlaylists() {
        val original = LibraryIndex(
            tracks = listOf(
                Track("id-1", "/files/a.mp3", "Song A", "Artist A", "Album A", 185, null),
                Track("id-2", "/files/b.flac", "Song B", "Artist B", "Album B", 242, "/art/b.jpg"),
            ),
            playlists = listOf(
                Playlist("pl-1", "Road Trip", listOf("id-1", "id-2")),
            ),
        )

        val json = LibraryIndexCodec.encode(original)
        val decoded = LibraryIndexCodec.decode(json)

        assertEquals(original, decoded)
    }

    @Test
    fun reconcileMissing_removesDeletedFilesOnly() {
        val tracks = listOf(
            Track("t1", "/existing/a.mp3", "A", "X", "Y", 120),
            Track("t2", "/deleted/b.m4a", "B", "X", "Y", 150),
            Track("t3", "/existing/c.ogg", "C", "X", "Y", 90),
        )

        val (kept, removed) = LibraryIndexCodec.reconcileMissing(tracks) { path ->
            path.startsWith("/existing/")
        }

        assertEquals(1, removed)
        assertEquals(listOf("t1", "t3"), kept.map { it.id })
    }

    @Test
    fun resolveSupportedExtension_acceptsTargetFormatsAndRejectsOthers() {
        assertEquals("mp3", LocalLibraryRepository.resolveSupportedExtension("track.MP3", null))
        assertEquals("m4a", LocalLibraryRepository.resolveSupportedExtension("track.m4a", null))
        assertEquals("wav", LocalLibraryRepository.resolveSupportedExtension("track.wav", null))
        assertEquals("flac", LocalLibraryRepository.resolveSupportedExtension("track.flac", null))
        assertEquals("ogg", LocalLibraryRepository.resolveSupportedExtension("track.ogg", null))
        assertEquals("mp3", LocalLibraryRepository.resolveSupportedExtension("noext", "audio/mpeg"))
        assertNull(LocalLibraryRepository.resolveSupportedExtension("notes.pdf", "application/pdf"))
    }
}
