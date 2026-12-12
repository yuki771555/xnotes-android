package com.xnotes.platform

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Which stock paper a PDF page is closest to, so a print job can open on the
 * size the note was laid out for instead of the printer's default. Pure
 * geometry (points, 1/72 inch) with no Android types, so it is unit-testable;
 * [NotePrinter] maps the result onto PrintAttributes media sizes.
 */
object PrintPaper {

    enum class Paper(val widthPt: Float, val heightPt: Float) {
        A3(297f / 25.4f * 72f, 420f / 25.4f * 72f),
        A4(210f / 25.4f * 72f, 297f / 25.4f * 72f),
        A5(148f / 25.4f * 72f, 210f / 25.4f * 72f),
        LETTER(8.5f * 72f, 11f * 72f),
        LEGAL(8.5f * 72f, 14f * 72f),
    }

    /** How far a page's sides may drift from a stock size and still count as it. */
    private const val TOLERANCE = 0.06f

    /**
     * The stock paper matching a page of [widthPt] x [heightPt] points, in
     * either orientation, or null when nothing is close (the caller then
     * builds a custom size from the page itself).
     */
    fun match(widthPt: Float, heightPt: Float): Paper? {
        if (widthPt <= 0f || heightPt <= 0f) return null
        val w = min(widthPt, heightPt)
        val h = max(widthPt, heightPt)
        return Paper.entries.minByOrNull { p ->
            val pw = min(p.widthPt, p.heightPt)
            val ph = max(p.widthPt, p.heightPt)
            max(abs(w - pw) / pw, abs(h - ph) / ph)
        }?.takeIf { p ->
            val pw = min(p.widthPt, p.heightPt)
            val ph = max(p.widthPt, p.heightPt)
            max(abs(w - pw) / pw, abs(h - ph) / ph) <= TOLERANCE
        }
    }

    /** True when the page is wider than it is tall. */
    fun isLandscape(widthPt: Float, heightPt: Float): Boolean = widthPt > heightPt
}
