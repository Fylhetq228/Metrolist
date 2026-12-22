package com.metrolist.music.geras.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeSegmentsTest {
    @Test fun youtubePositionsUseTheSecondLevelLabel() {
        assertEquals(listOf(1, 108, 111, 114), YouTubeSegments.offsets("music.youtube.com", 100, 160))
        assertEquals(listOf(1, 106, 109, 112), YouTubeSegments.offsets("WWW.YOUTUBE.COM", 100, 160))
    }

    @Test fun mediaUsesItsOwnProfile() {
        assertEquals(listOf(1, 107), YouTubeSegments.offsets("rr1.googlevideo.com", 99, 150))
        assertEquals(111, YouTubeSegments.mediaCut("rr1.googlevideo.com", 99, 150))
        assertEquals(106, YouTubeSegments.mediaCut("m.youtube.com", 100, 113))
        assertEquals(null, YouTubeSegments.mediaCut("m.youtube.com", 100, 112))
        assertEquals(null, YouTubeSegments.mediaCut("unrelated.org", 100, 150))
        assertEquals(null, YouTubeSegments.mediaCut("m.youtube.com", -1, 150))
    }

    @Test fun unrelatedDomainsAndMissingNamesPassThrough() {
        assertFalse(YouTubeSegments.supports("notyoutube.com"))
        assertFalse(YouTubeSegments.supports("youtube.com.example.org"))
        assertTrue(YouTubeSegments.offsets("www.youtube.com", -1, 512).isEmpty())
        assertTrue(YouTubeSegments.offsets("www.youtube.com", 501, 512).isEmpty())
    }
}
