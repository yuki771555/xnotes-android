package com.xnotes.platform

import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

/**
 * What the print framework is told about a finished PDF: how many pages it has, and the size of
 * its first page in points, turned the way that page is shown. A print job is laid out for one
 * paper, so the first page names it; the spooler scales any page of another size onto it.
 */
class PrintSheet(val pageCount: Int, val widthPt: Float, val heightPt: Float) {

    /** The standard paper the first page is set for, or null when it is a size no standard names. */
    val paper: PrintPaper? = PrintPaper.of(widthPt, heightPt)

    /** Whether the first page is wider than tall, which turns the paper on its side. */
    val landscape: Boolean = widthPt > heightPt
}

/** Reads a rendered PDF the way the print framework needs it, with no Android types involved. */
object PdfPrinting {

    /** [file] as a [PrintSheet], or null when it is not a PDF that can be read. */
    fun sheet(file: File): PrintSheet? = runCatching {
        PDDocument.load(file).use { doc ->
            val page = doc.getPage(0)
            // The page as it is shown: an imported PDF may crop a page smaller than its media box,
            // and PdfBox hands back the media box when a page has no /CropBox of its own.
            val box = page.cropBox
            // An imported PDF page keeps its /Rotate: a page turned on its side is shown, and so
            // printed, wider than its box says.
            val quarter = (page.rotation / 90).mod(4)
            val width = if (quarter % 2 == 0) box.width else box.height
            val height = if (quarter % 2 == 0) box.height else box.width
            PrintSheet(doc.numberOfPages, width, height)
        }
    }.getOrNull()
}
