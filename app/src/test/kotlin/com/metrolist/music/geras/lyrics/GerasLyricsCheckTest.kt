package com.metrolist.music.geras.lyrics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerasLyricsCheckTest {
    private val synced = (0 until 20).joinToString("\n") { i -> "[0${i / 6}:${(i * 10 % 60).toString().padStart(2, '0')}.00] line $i" }

    @Test
    fun `synced lyrics that fit the track pass`() {
        assertTrue(GerasLyricsCheck.plausible(synced, "LrcLib", 200))
    }

    @Test
    fun `synced lyrics longer than the track are rejected`() {
        assertFalse(GerasLyricsCheck.plausible(synced, "LrcLib", 60))
    }

    @Test
    fun `plain lyrics from a title search are not trusted`() {
        assertFalse(GerasLyricsCheck.plausible("just some words\nmore words", "SomeProvider", 200))
        assertTrue(GerasLyricsCheck.plausible("just some words\nmore words", "YouTube Music", 200))
    }
}
