package com.xnotes.platform

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Hands the PDF a note exported to [file] over to Android's print framework untouched: [sheet]'s
 * page count and paper go into the layout, and the bytes are copied to the spooler as they are, so
 * what prints is what "Export to PDF" writes — no renderer of its own.
 */
class PdfPrintDocumentAdapter(private val file: File, private val sheet: PrintSheet) : PrintDocumentAdapter() {

    /** [sheet]'s paper turned the way its pages are, or null for a size no standard names. */
    private val mediaSize: PrintAttributes.MediaSize? = sheet.paper?.let { paper ->
        val portrait = when (paper) {
            PrintPaper.A3 -> PrintAttributes.MediaSize.ISO_A3
            PrintPaper.A4 -> PrintAttributes.MediaSize.ISO_A4
            PrintPaper.A5 -> PrintAttributes.MediaSize.ISO_A5
            PrintPaper.LETTER -> PrintAttributes.MediaSize.NA_LETTER
            PrintPaper.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
        }
        if (sheet.landscape) portrait.asLandscape() else portrait
    }

    private fun attributes(): PrintAttributes = PrintAttributes.Builder().apply {
        mediaSize?.let { setMediaSize(it) }
        setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
        // The page's own margins are part of the PDF, so nothing is added round it.
        setMinMargins(PrintAttributes.Margins.NO_MARGINS)
        setColorMode(PrintAttributes.COLOR_MODE_COLOR)
    }.build()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal,
        callback: PrintDocumentAdapter.LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(file.name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(sheet.pageCount)
            .build()
        // The document's own paper is the job's default; once the framework passes attributes back
        // (a paper picked in the print dialog) that choice stands and the pages are scaled onto it.
        val layout = if (oldAttributes == null) attributes() else newAttributes
        callback.onLayoutFinished(info, layout != newAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: PrintDocumentAdapter.WriteResultCallback,
    ) {
        // The framework calls this on the main thread and a note's PDF runs to megabytes, so the
        // copy runs on a thread of its own and the result is reported from there. Every page is
        // written — the file is the whole document and the spooler takes the pages it asked for.
        Thread({
            try {
                if (copyTo(destination, cancellationSignal)) callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                else callback.onWriteCancelled()
            } catch (e: Exception) {
                if (cancellationSignal.isCanceled) callback.onWriteCancelled() else callback.onWriteFailed(e.message)
            }
        }, "xnotes-print").start()
    }

    /** [file]'s bytes into [destination], or false when the job was cancelled before they all went. */
    private fun copyTo(destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal): Boolean {
        FileInputStream(file).use { input ->
            FileOutputStream(destination.fileDescriptor).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (cancellationSignal.isCanceled) return false
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                }
                output.flush()
            }
        }
        return !cancellationSignal.isCanceled
    }
}
