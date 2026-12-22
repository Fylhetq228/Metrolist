package com.metrolist.music.geras.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartOfflineTest {
    @Test fun skipsUnsupportedAndDuplicateEntries() {
        val favorites = sequenceOf("a" to true, "sc:b" to false, "" to false, "c" to false, "c" to false)
        assertEquals(listOf("c"), offlineSelection(favorites))
    }

    @Test fun stopsAtTenInLibraryOrder() {
        val favorites = (20 downTo 1).asSequence().map { it.toString() to false }
        assertEquals((20 downTo 11).map(Int::toString), offlineSelection(favorites))
    }

    @Test fun emptyLibraryNeedsNoDownloads() {
        assertEquals(emptyList<String>(), offlineSelection(emptySequence()))
    }
}
