package com.xnotes.platform

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Printing a note that has already been rendered to a PDF file (#34): the
 * existing export pipeline does the drawing, this adapter only hands the
 * finished PDF to Android's print framework, which owns the printer picker,
 * the preview and the spooling. The page count and the first page's size are
 * read with PdfBox (already a dependency) so the job opens on the note's own
 * paper size where it matches a stock size.
 */
object NotePrinter {

    /** Show the system print UI for the rendered PDF [file] under the job name [jobName]. */
    fun print(context: Context, file: File, jobName: String) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        manager.print(jobName, PdfFilePrintAdapter(file, jobName), defaultAttributesFor(file))
    }

    private fun mediaSizeFor(widthPt: Float, heightPt: Float): PrintAttributes.MediaSize {
        val landscape = PrintPaper.isLandscape(widthPt, heightPt)
        val stock = when (PrintPaper.match(widthPt, heightPt)) {
            PrintPaper.Paper.A3 -> PrintAttributes.MediaSize.ISO_A3
            PrintPaper.Paper.A4 -> PrintAttributes.MediaSize.ISO_A4
            PrintPaper.Paper.A5 -> PrintAttributes.MediaSize.ISO_A5
            PrintPaper.Paper.LETTER -> PrintAttributes.MediaSize.NA_LETTER
            PrintPaper.Paper.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
            null -> null
        }
        if (stock != null) return if (landscape) stock.asLandscape() else stock.asPortrait()
        // No stock size fits: hand the framework the page's own size in mils.
        val wMils = (widthPt / 72f * 1000f).toInt().coerceAtLeast(1)
        val hMils = (heightPt / 72f * 1000f).toInt().coerceAtLeast(1)
        return PrintAttributes.MediaSize("xnotes-page", "xnotes page", wMils, hMils)
    }

    private class PdfFilePrintAdapter(
        private val file: File,
        private val jobName: String,
    ) : PrintDocumentAdapter() {

        @Volatile private var pageCount: Int = PrintDocumentInfo.PAGE_COUNT_UNKNOWN
        @Volatile private var firstPage: Pair<Float, Float>? = null

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            // Read the document once; onWrite reuses what is learned here.
            if (pageCount == PrintDocumentInfo.PAGE_COUNT_UNKNOWN) {
                runCatching {
                    PDDocument.load(file).use { doc ->
                        pageCount = doc.numberOfPages
                        doc.getPage(0)?.mediaBox?.let { firstPage = it.width to it.height }
                    }
                }
            }
            if (pageCount <= 0) {
                callback.onLayoutFailed("Could not read the rendered PDF.")
                return
            }
            val info = PrintDocumentInfo.Builder(jobName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(pageCount)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            try {
                FileInputStream(file).use { input ->
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (cancellationSignal?.isCanceled == true) {
                                callback.onWriteCancelled()
                                return
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
                // The bytes are the whole PDF whatever range was asked for;
                // the framework slices the pages it prints.
                val all = if (pageCount > 0) arrayOf(PageRange(0, pageCount - 1)) else pages ?: arrayOf(PageRange.ALL_PAGES)
                callback.onWriteFinished(all)
            } catch (e: Exception) {
                callback.onWriteFailed(e.message ?: "Could not write the print job.")
            }
        }
    }

    /** The media size a rendered PDF's first page asks for; kept internal for the adapter's defaults. */
    internal fun defaultAttributesFor(file: File): PrintAttributes? = runCatching {
        PDDocument.load(file).use { doc ->
            val box = doc.getPage(0)?.mediaBox ?: return@use null
            PrintAttributes.Builder()
                .setMediaSize(mediaSizeFor(box.width, box.height))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
        }
    }.getOrNull()
}
