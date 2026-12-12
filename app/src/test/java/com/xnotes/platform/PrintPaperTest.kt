package com.xnotes.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintPaperTest {

    @Test
    fun a4PortraitMatches() {
        assertEquals(PrintPaper.Paper.A4, PrintPaper.match(595f, 842f))
    }

    @Test
    fun a4LandscapeMatchesToo() {
        assertEquals(PrintPaper.Paper.A4, PrintPaper.match(842f, 595f))
        assertTrue(PrintPaper.isLandscape(842f, 595f))
        assertFalse(PrintPaper.isLandscape(595f, 842f))
    }

    @Test
    fun letterIsNotConfusedWithA4() {
        assertEquals(PrintPaper.Paper.LETTER, PrintPaper.match(612f, 792f))
    }

    @Test
    fun a5AndA3Match() {
        assertEquals(PrintPaper.Paper.A5, PrintPaper.match(420f, 595f))
        assertEquals(PrintPaper.Paper.A3, PrintPaper.match(842f, 1191f))
    }

    @Test
    fun oddSizesMatchNothing() {
        assertNull(PrintPaper.match(500f, 500f))
        assertNull(PrintPaper.match(300f, 900f))
    }

    @Test
    fun degenerateSizesMatchNothing() {
        assertNull(PrintPaper.match(0f, 842f))
        assertNull(PrintPaper.match(-10f, 100f))
    }

    @Test
    fun slightDriftStillMatches() {
        // A page a couple of points off A4 (rounding in an export) still counts.
        assertEquals(PrintPaper.Paper.A4, PrintPaper.match(598f, 845f))
    }
}
