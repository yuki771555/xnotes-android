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
 * page count and paper describe it, and the bytes are copied to the spooler as they are, so what
 * prints is what "Export to PDF" writes — no renderer of its own.
 *
 * The file is the activity's temp export, so this adapter owns it from the first layout on: [onFinish]
 * drops it once no copy is still reading it.
 */
class PdfPrintDocumentAdapter(
    file: File,
    private val sheet: PrintSheet,
    private val stem: String,
) : PrintDocumentAdapter() {

    private val temp = PrintTempFile(file)

    /**
     * Whether a full copy has reached the spooler. Android's spooler hands every layout pass
     * non-null attributes — a bare, empty set on the first one — so "changed" cannot be read off
     * them: what counts is whether this document has been written yet. A copy cancelled mid-file
     * leaves the flag false, so the layout that follows asks for the bytes again.
     */
    @Volatile
    private var written = false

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
        val info = PrintDocumentInfo.Builder("$stem.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(sheet.pageCount)
            .build()
        // The exported PDF is the same bytes on every pass, so only a pass after one that was not
        // written says the document changed and has to be written; a paper picked in the print
        // dialog re-lays out those same pages, which the spooler scales onto the paper it was given.
        callback.onLayoutFinished(info, !written)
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
        // The copy counts as begun before the thread exists, so a session that finishes in between
        // waits for a copy that is about to start instead of unlinking the file under it.
        if (!temp.beginWrite()) {
            // The session ended before the copy started, and the file went with it.
            callback.onWriteFailed(null)
            return
        }
        try {
            Thread({
                try {
                    if (copyTo(destination, cancellationSignal)) {
                        written = true
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } else {
                        callback.onWriteCancelled()
                    }
                } catch (e: Exception) {
                    if (cancellationSignal.isCanceled) callback.onWriteCancelled() else callback.onWriteFailed(e.message)
                } finally {
                    temp.endWrite()
                }
            }, "xnotes-print").start()
        } catch (e: Exception) {
            // No thread will report this copy's end.
            temp.endWrite()
            callback.onWriteFailed(e.message)
        }
    }

    /** The job is printed, cancelled or failed: the temp PDF has done its work. */
    override fun onFinish() {
        temp.release()
    }

    /** The temp PDF's bytes into [destination], or false when the job was cancelled before they all went. */
    private fun copyTo(destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal): Boolean {
        FileInputStream(temp.file).use { input ->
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

    companion object {
        /**
         * The attributes the print job opens on: [sheet]'s paper the way its pages are turned, in
         * colour, with no margin added — the page's own margins are part of the PDF. No resolution
         * is named either: the file is not re-rendered at any dpi, so the print service's own stands.
         */
        fun defaultAttributes(sheet: PrintSheet): PrintAttributes = PrintAttributes.Builder().apply {
            mediaSizeOf(sheet)?.let { setMediaSize(it) }
            setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        }.build()

        /** [sheet]'s paper turned the way its pages are, or null for a size no standard names. */
        private fun mediaSizeOf(sheet: PrintSheet): PrintAttributes.MediaSize? {
            val portrait = when (sheet.paper) {
                PrintPaper.A3 -> PrintAttributes.MediaSize.ISO_A3
                PrintPaper.A4 -> PrintAttributes.MediaSize.ISO_A4
                PrintPaper.A5 -> PrintAttributes.MediaSize.ISO_A5
                PrintPaper.LETTER -> PrintAttributes.MediaSize.NA_LETTER
                PrintPaper.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
                null -> return null
            }
            return if (sheet.landscape) portrait.asLandscape() else portrait
        }
    }
}
