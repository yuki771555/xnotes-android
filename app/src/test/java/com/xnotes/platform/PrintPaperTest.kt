package com.xnotes.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which paper a PDF page's size is printed on. */
class PrintPaperTest {

    private fun mmPt(mm: Double): Float = (mm / 25.4 * 72).toFloat()

    private fun inPt(inches: Double): Float = (inches * 72).toFloat()

    @Test
    fun thePointsAreTheSizesTheirStandardsGive() {
        assertEquals(mmPt(297.0), PrintPaper.A3.shortPt, 0.01f)
        assertEquals(mmPt(420.0), PrintPaper.A3.longPt, 0.01f)
        assertEquals(mmPt(210.0), PrintPaper.A4.shortPt, 0.01f)
        assertEquals(mmPt(297.0), PrintPaper.A4.longPt, 0.01f)
        assertEquals(mmPt(148.0), PrintPaper.A5.shortPt, 0.01f)
        assertEquals(mmPt(210.0), PrintPaper.A5.longPt, 0.01f)
        assertEquals(inPt(8.5), PrintPaper.LETTER.shortPt, 0.01f)
        assertEquals(inPt(11.0), PrintPaper.LETTER.longPt, 0.01f)
        assertEquals(inPt(8.5), PrintPaper.LEGAL.shortPt, 0.01f)
        assertEquals(inPt(14.0), PrintPaper.LEGAL.longPt, 0.01f)
    }

    @Test
    fun eachPaperMatchesItsOwnSize() {
        assertEquals(PrintPaper.A3, PrintPaper.of(841.89f, 1190.55f))
        assertEquals(PrintPaper.A4, PrintPaper.of(595.28f, 841.89f))
        assertEquals(PrintPaper.A5, PrintPaper.of(419.53f, 595.28f))
        assertEquals(PrintPaper.LETTER, PrintPaper.of(612f, 792f))
        assertEquals(PrintPaper.LEGAL, PrintPaper.of(612f, 1008f))
    }

    @Test
    fun aPaperMatchesWhicheverWayRoundItsPageIsTurned() {
        assertEquals(PrintPaper.A3, PrintPaper.of(1190.55f, 841.89f))
        assertEquals(PrintPaper.A4, PrintPaper.of(841.89f, 595.28f))
        assertEquals(PrintPaper.A5, PrintPaper.of(595.28f, 419.53f))
        assertEquals(PrintPaper.LETTER, PrintPaper.of(792f, 612f))
        assertEquals(PrintPaper.LEGAL, PrintPaper.of(1008f, 612f))
    }

    @Test
    fun aPageWrittenInWholePointsIsStillItsPaper() {
        // What a PDF writer makes of A4's 595.28x841.89 pt: 595x842, and A3's 842x1191.
        assertEquals(PrintPaper.A4, PrintPaper.of(595f, 842f))
        assertEquals(PrintPaper.A5, PrintPaper.of(420f, 595f))
        assertEquals(PrintPaper.A3, PrintPaper.of(842f, 1191f))
        assertEquals(PrintPaper.A4, PrintPaper.of(842f, 595f))
    }

    @Test
    fun sidesBorrowedFromTwoPapersMatchNeither() {
        // Letter's width under A4's height: no standard paper is that shape.
        assertNull(PrintPaper.of(612f, 841.89f))
        assertNull(PrintPaper.of(841.89f, 612f))
    }

    @Test
    fun aSizeFarEnoughOffMatchesNothing() {
        assertNull(PrintPaper.of(600f, 850f))
        assertNull(PrintPaper.of(400f, 900f))
    }

    @Test
    fun theToleranceIsTheWholeAllowanceAndCanBeWidened() {
        // Within three points of A4 on both sides: still A4.
        assertEquals(PrintPaper.A4, PrintPaper.of(597f, 844f))
        // Past it: no paper, unless the caller allows more.
        assertNull(PrintPaper.of(599f, 845f))
        assertEquals(PrintPaper.A4, PrintPaper.of(599f, 845f, tolerancePt = 4f))
    }

    @Test
    fun aSizeNoPaperHasMatchesNothing() {
        assertNull(PrintPaper.of(0f, 0f))
        assertNull(PrintPaper.of(-595f, 842f))
        assertNull(PrintPaper.of(Float.NaN, 842f))
        assertNull(PrintPaper.of(595f, Float.POSITIVE_INFINITY))
        assertNull(PrintPaper.of(595f, 842f, tolerancePt = -1f))
    }
}
