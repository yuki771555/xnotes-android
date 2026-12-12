package com.xnotes.platform

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What a rendered PDF tells the print framework about it. */
class PdfPrintingTest {

    private fun pdf(pages: Int, box: PDRectangle, rotation: Int = 0): File {
        val file = File.createTempFile("print", ".pdf").apply { deleteOnExit() }
        PDDocument().use { doc ->
            repeat(pages) { doc.addPage(PDPage(box).apply { this.rotation = rotation }) }
            doc.save(file)
        }
        return file
    }

    @Test
    fun aNotePdfReportsItsPagesAndPaper() {
        val sheet = PdfPrinting.sheet(pdf(3, PDRectangle(595.28f, 841.89f)))!!

        assertEquals(3, sheet.pageCount)
        assertEquals(PrintPaper.A4, sheet.paper)
        assertFalse(sheet.landscape)
    }

    @Test
    fun aWidePageTurnsItsPaperOnItsSide() {
        val sheet = PdfPrinting.sheet(pdf(1, PDRectangle(841.89f, 595.28f)))!!

        assertEquals(PrintPaper.A4, sheet.paper)
        assertTrue(sheet.landscape)
    }

    @Test
    fun aTurnedPageIsMeasuredAsItIsShown() {
        // A landscape box with /Rotate 90 shows, and so prints, as a portrait A4.
        val sheet = PdfPrinting.sheet(pdf(1, PDRectangle(841.89f, 595.28f), rotation = 90))!!

        assertEquals(PrintPaper.A4, sheet.paper)
        assertFalse(sheet.landscape)
        assertEquals(595.28f, sheet.widthPt, 0.1f)
        assertEquals(841.89f, sheet.heightPt, 0.1f)
    }

    @Test
    fun aPageTurnedThreeQuartersIsMeasuredAsItIsShown() {
        // /Rotate 270 is a quarter turn like 90, the other way round: a portrait page shown and so
        // printed landscape.
        val sheet = PdfPrinting.sheet(pdf(1, PDRectangle(595.28f, 841.89f), rotation = 270))!!

        assertEquals(PrintPaper.A4, sheet.paper)
        assertTrue(sheet.landscape)
        assertEquals(841.89f, sheet.widthPt, 0.1f)
        assertEquals(595.28f, sheet.heightPt, 0.1f)
    }

    @Test
    fun aPdfWithNoPagesHasNoSheet() {
        // Nothing to lay out or print: the dialog must not open on a page count it cannot show.
        assertNull(PdfPrinting.sheet(pdf(0, PDRectangle(595.28f, 841.89f))))
    }

    @Test
    fun aPageNoStandardNamesHasNoPaper() {
        val sheet = PdfPrinting.sheet(pdf(1, PDRectangle(700f, 900f)))!!

        assertEquals(1, sheet.pageCount)
        assertNull(sheet.paper)
    }

    @Test
    fun aCroppedPageIsMeasuredInsideItsCropBox() {
        // An imported PDF can crop a page smaller than its media box; the cropped part is what is
        // shown, and so what prints. Here an A5 crop of an A4 page prints on A5.
        val file = File.createTempFile("print", ".pdf").apply { deleteOnExit() }
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle(595.28f, 841.89f)).apply { cropBox = PDRectangle(419.53f, 595.28f) })
            doc.save(file)
        }

        val sheet = PdfPrinting.sheet(file)!!

        assertEquals(PrintPaper.A5, sheet.paper)
        assertEquals(419.53f, sheet.widthPt, 0.1f)
        assertEquals(595.28f, sheet.heightPt, 0.1f)
    }

    @Test
    fun aFileThatIsNotAPdfHasNoSheet() {
        val file = File.createTempFile("print", ".pdf").apply { deleteOnExit() }
        file.writeText("not a pdf")

        assertNull(PdfPrinting.sheet(file))
    }
}
