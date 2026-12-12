package com.xnotes.platform

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The papers Android's print framework can name, in PostScript points (1/72 inch), each listed
 * shorter side first the way its standard does: A3 297x420 mm, A4 210x297 mm, A5 148x210 mm,
 * Letter 8.5x11 in, Legal 8.5x14 in.
 *
 * A page's size is read off the PDF a note exported to, so a page whose box was grown for margins
 * or for a room hung off its edge no longer matches one of these; [of] then answers null and the
 * print job keeps the print service's own paper rather than being forced onto the nearest name.
 */
enum class PrintPaper(val shortPt: Float, val longPt: Float) {
    A3(841.89f, 1190.55f),
    A4(595.28f, 841.89f),
    A5(419.53f, 595.28f),
    LETTER(612f, 792f),
    LEGAL(612f, 1008f);

    companion object {
        /**
         * How far, in points, a page's sides may sit from a paper's and still be that paper. A PDF
         * writes whole points, so A4's 595.28x841.89 arrives as 595x842. Both sides have to match,
         * and three points is well inside the closest pair: A4 and Letter stand 16.72 pt apart on
         * the short side and 49.89 pt on the long one, while Letter and Legal, which share a short
         * side exactly, sit 216 pt apart on the long one.
         */
        const val MATCH_PT = 3f

        /**
         * The paper a [widthPt] by [heightPt] page is set for, whichever way round it is turned, or
         * null when its sides match no paper above within [tolerancePt].
         */
        fun of(widthPt: Float, heightPt: Float, tolerancePt: Float = MATCH_PT): PrintPaper? {
            if (!widthPt.isFinite() || !heightPt.isFinite() || widthPt <= 0f || heightPt <= 0f) return null
            val short = min(widthPt, heightPt)
            val long = max(widthPt, heightPt)
            return PrintPaper.entries.firstOrNull { abs(it.shortPt - short) <= tolerancePt && abs(it.longPt - long) <= tolerancePt }
        }
    }
}
