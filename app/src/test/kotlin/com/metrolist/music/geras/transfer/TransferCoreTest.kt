package com.metrolist.music.geras.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferCoreTest {
    private fun candidate(title: String, artist: String, duration: Int? = null) =
        MatchCandidate(id = "abcdefghijk", title = title, artists = listOf(artist), durationSec = duration, thumbnail = null)

    @Test
    fun `only YouTube and SoundCloud ids are trusted from files`() {
        assertEquals("dQw4w9WgXcQ", TransferReaders.playableIdOrNull("dQw4w9WgXcQ"))
        assertEquals("sc:123456", TransferReaders.playableIdOrNull(" sc:123456 "))
        // Spotify track id: 22 characters, must be matched instead.
        assertNull(TransferReaders.playableIdOrNull("4cOdK2wGLETKBW3PvgPWqT"))
        assertNull(TransferReaders.playableIdOrNull(""))
        assertNull(TransferReaders.playableIdOrNull(null))
    }

    @Test
    fun `json export with spotify ids is matched, not played`() {
        val json = """{"name":"Mix","tracks":[{"title":"Song","artist":"Band","id":"4cOdK2wGLETKBW3PvgPWqT"}]}"""
        val playlist = TransferReaders.parseFile("mix.json", json)
        assertEquals("Mix", playlist.name)
        assertNull(playlist.tracks.single().playableId)
    }

    @Test
    fun `own csv export round-trips with ids`() {
        val rows = listOf(
            TransferRow(0, SourceTrack("Kukushka", listOf("Kino"), 400), MatchStatus.FOUND, candidate("Kukushka", "Kino", 400).copy(id = "dQw4w9WgXcQ")),
            TransferRow(1, SourceTrack("Song, with comma", listOf("A", "B"), 200)),
        )
        val csv = TransferExport.csv("x", rows)
        val back = TransferReaders.parseFile("x.csv", csv).tracks
        assertEquals(2, back.size)
        assertEquals("dQw4w9WgXcQ", back[0].playableId)
        assertEquals("Song, with comma", back[1].title)
        assertNull(back[1].playableId)
        assertEquals(200, back[1].durationSec)
    }

    @Test
    fun `variant words only count as whole words`() {
        val src = SourceTrack("Stayin Alive", listOf("Bee Gees"), 285)
        val clean = TransferMatcher.score(src, candidate("Stayin' Alive", "Bee Gees", 285))
        val live = TransferMatcher.score(src, candidate("Stayin' Alive (Live)", "Bee Gees", 285))
        assertTrue("plain title must not be penalised: $clean", clean >= 0.82f)
        assertTrue("live version must score lower: $live vs $clean", live < clean - 0.2f)

        val discover = SourceTrack("Discover", listOf("Artist"), 180)
        assertTrue(TransferMatcher.score(discover, candidate("Discover", "Artist", 180)) >= 0.82f)
    }

    @Test
    fun `a short title inside a longer one is not a near match`() {
        assertTrue(TransferMatcher.similarity("Love", "Love Story") < 0.8f)
        assertTrue(TransferMatcher.similarity("Bohemian Rhapsody", "Bohemian Rhapsody") == 1f)
    }

    @Test
    fun `cyrillic and latin spellings meet`() {
        assertTrue(TransferMatcher.similarity("Кино", "Kino") >= 0.9f)
    }
}
