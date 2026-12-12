package com.xnotes.canvas

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import kotlin.math.max
import kotlin.math.min

/** What a committed stroke made the zoom window do. */
enum class ZoomAdvance {
    /** The pen is still inside the box: nothing moved. */
    NONE,

    /** The box stepped right, to keep the pen out of its right margin. */
    RIGHT,

    /** The page's right edge was reached: the box wrapped to the next line. */
    NEWLINE,
}

/**
 * The magnified writing box (GoodNotes' zoom window): a box pinned to the bottom of the screen that
 * shows a *target rect* of the page drawn [magnification] times larger, so a line of handwriting
 * stays comfortable to write whether the note is zoomed in or out.
 *
 * The box lives in **viewport pixels** and the target in **content pixels**, and the target maps
 * exactly onto the box — its top-left to the box's, its bottom-right to the box's — so a point in
 * the box is a point in content space and back again. [magnification] is device px per content px,
 * and [layout] keeps it in step with the view's own zoom ([magnificationFor]), so the box always
 * magnifies what the view shows by the same amount. The box follows the pen: writing into the
 * margin near the target's right edge shifts the target right, and at the page's right edge it wraps
 * to a new line, a line height down. The target never leaves [page].
 *
 * Pure Kotlin (no Android, no rendering), so the geometry is unit-tested on the JVM, like [Ruler].
 */
class ZoomWindow {
    /** Whether the box is on. */
    var visible = false

    /** Device px per content px the target is drawn at in the box; [layout] keeps it in step with the view's zoom. */
    var magnification = MAGNIFICATION

    // The box's own footprint on screen, in viewport px.
    var boxWidthPx = 0.0
    var boxHeightPx = 0.0

    /** Viewport px kept clear under the box, so it sits above the toolbar rather than beneath it. */
    var bottomInsetPx = 0.0

    /** The viewport the box was last laid out in, in viewport px: the box is centred across it. */
    var viewport = Rect(0.0, 0.0, 0.0, 0.0)

    /** Top-left of the target rect in content space; its size follows the box and [magnification]. */
    var targetLeft = 0.0
    var targetTop = 0.0

    /** The page the target sits on, in content space: the target never leaves these bounds. */
    var page = Rect(0.0, 0.0, 0.0, 0.0)

    /** Index of [page] among the canvas's pages, or −1 while the box has not been placed on one. */
    var pageIndex = -1

    /** Content x each new line starts at: where the box was placed, so lines line up down the page. */
    var lineStartX = 0.0

    /** Content px a newline steps down; 0 falls back to the box's own content height. */
    var lineHeightPx = 0.0

    /** Share of the target's width at its right edge the pen may run into before the box steps on. */
    var advanceMarginFraction = ADVANCE_MARGIN_FRACTION

    /** Share of the target's width each advance shifts the box right. */
    var advanceStepFraction = ADVANCE_STEP_FRACTION

    /** False until the box has been placed on a page. */
    var initialized = false

    /** The target's width in content px: the box's width seen at [magnification]. */
    val targetW: Double get() = if (magnification > 0.0) boxWidthPx / magnification else 0.0

    /** The target's height in content px: the box's height seen at [magnification]. */
    val targetH: Double get() = if (magnification > 0.0) boxHeightPx / magnification else 0.0

    /** The content rect the box magnifies. */
    val target: Rect get() = Rect(targetLeft, targetTop, targetW, targetH)

    /** The box's rect on screen: centred across the viewport, clear of [bottomInsetPx]. */
    fun boxRect(): Rect =
        Rect((viewport.w - boxWidthPx) / 2.0, viewport.h - boxHeightPx - bottomInsetPx, boxWidthPx, boxHeightPx)

    /**
     * Lay the box out in the viewport as it stands: its width and height (and so the target's), the
     * space kept under it, the line a newline steps by, and the magnification for a view showing the
     * page at [zoom] device px per content px. Re-clamps the target to its page, since a resize, a
     * rotation or a zoom change must not leave it hanging off the edge.
     */
    fun layout(viewportW: Double, viewportH: Double, bottomInsetPx: Double, density: Double, zoom: Double = 1.0) {
        if (viewportW <= 0.0 || viewportH <= 0.0) return
        viewport = Rect(0.0, 0.0, viewportW, viewportH)
        this.bottomInsetPx = bottomInsetPx
        magnification = magnificationFor(zoom)
        boxWidthPx = min(viewportW * WIDTH_FRACTION, MAX_WIDTH_DP * density)
        boxHeightPx = min(BOX_HEIGHT_DP * density, viewportH * MAX_HEIGHT_FRACTION)
        lineHeightPx = targetH * LINE_FRACTION
        if (initialized) clampToPage()
    }

    /** Whether viewport point [v] is inside the box: a press there writes into the target, magnified. */
    fun boxContains(v: Pt): Boolean = boxRect().contains(v)

    /** Where viewport point [p], inside the box, sits in content space — the target magnified. */
    fun boxToContent(p: Pt): Pt {
        val b = boxRect()
        return Pt(targetLeft + (p.x - b.left) / magnification, targetTop + (p.y - b.top) / magnification)
    }

    /** Where content point [p] shows inside the box. */
    fun contentToBox(p: Pt): Pt {
        val b = boxRect()
        return Pt(b.left + (p.x - targetLeft) * magnification, b.top + (p.y - targetTop) * magnification)
    }

    /**
     * Where viewport point [p] writes *through* the box: the content point of the page the box
     * points at, magnified under [p] — or null when [p] is outside the box (or the box is not on a
     * page), so the point belongs to the paper the box covers.
     *
     * Every tool that takes the pen must route through this rather than
     * [CanvasState.viewportToContent] while the box is up: the ink the box shows is the only ink
     * such a tool may touch, and the page hidden behind the box is never reachable through it.
     */
    fun boxedPoint(p: Pt): Pt? =
        if (visible && pageIndex >= 0 && boxContains(p)) boxToContent(p) else null

    /**
     * Place a sensible target the first time the box is shown on [pageBounds] ([index] naming that
     * page): at the corner of it that is showing, so the box magnifies what the eye is already on.
     */
    fun placeDefault(visible: Rect, pageBounds: Rect, index: Int = -1) {
        page = pageBounds
        pageIndex = index
        targetLeft = fit(visible.left, pageBounds.left, pageBounds.right - targetW)
        targetTop = fit(visible.top, pageBounds.top, pageBounds.bottom - targetH)
        lineStartX = targetLeft
        initialized = true
        clampToPage()
    }

    /** Drop the page the target was placed on: a page deleted, or the box about to be placed again. */
    fun forgetPage() {
        page = Rect(0.0, 0.0, 0.0, 0.0)
        pageIndex = -1
        initialized = false
    }

    /** Keep the target inside [page]; a target larger than the page centres on it. */
    fun clampToPage() {
        if (page.w <= 0.0 || page.h <= 0.0) return
        targetLeft = fit(targetLeft, page.left, page.right - targetW)
        targetTop = fit(targetTop, page.top, page.bottom - targetH)
    }

    /**
     * The step a committed stroke earns the box: only one written *through* the box ([boxed]) on the
     * page the box is pointing at ([strokePage]) moves it. Ink drawn straight on the page never does,
     * however near the target's right edge it lands.
     */
    fun advanceFor(boxed: Boolean, strokePage: Int, x: Double, y: Double): ZoomAdvance =
        if (boxed && strokePage == pageIndex) advanceIfNeeded(x, y) else ZoomAdvance.NONE

    /**
     * Follow the writing: the point ([x], [y]) is the content point of the latest committed stroke's
     * end. Past the advance margin near the target's right edge the box shifts right; at the page's
     * right edge it wraps to the next line. Nothing moves while the pen stays inside, so a stroke
     * written in the middle of the box never shifts what is under the hand.
     *
     * Only a point actually inside the target counts: a line that ran on past the target's right
     * edge, or ink on another line or another page, is not this writing, so it never steps the box.
     */
    fun advanceIfNeeded(x: Double, y: Double): ZoomAdvance {
        if (!visible || targetW <= 0.0 || targetH <= 0.0) return ZoomAdvance.NONE
        if (y < targetTop || y > targetTop + targetH) return ZoomAdvance.NONE
        val margin = targetW * advanceMarginFraction
        if (x < targetLeft + targetW - margin) return ZoomAdvance.NONE
        if (x > targetLeft + targetW + EDGE_EPS) return ZoomAdvance.NONE
        val step = max(targetW * advanceStepFraction, 1.0)
        if (!bounded()) {
            targetLeft += step
            return ZoomAdvance.RIGHT
        }
        val maxLeft = page.right - targetW
        // Flush against the page: there is no room right for the box, so the writing wraps instead.
        if (targetLeft >= maxLeft - EDGE_EPS) return newline()
        targetLeft = min(targetLeft + step, maxLeft)
        return ZoomAdvance.RIGHT
    }

    /** Wrap to the next line: back to where lines start, a line height down, never off the page. */
    private fun newline(): ZoomAdvance {
        val step = if (lineHeightPx > 0.0) lineHeightPx else targetH
        val top = if (bounded()) min(targetTop + step, page.bottom - targetH) else targetTop + step
        // No room left below: the box stays put rather than opening off the page.
        if (top <= targetTop + EDGE_EPS) return ZoomAdvance.NONE
        targetTop = top
        targetLeft = if (bounded()) fit(lineStartX, page.left, page.right - targetW) else lineStartX
        return ZoomAdvance.NEWLINE
    }

    private fun bounded(): Boolean = page.w > 0.0 && page.h > 0.0

    /** [v] pulled into [lo]..[hi]; a range that has closed up (a target bigger than its page) centres instead. */
    private fun fit(v: Double, lo: Double, hi: Double): Double =
        if (lo > hi) (lo + hi) / 2.0 else v.coerceIn(lo, hi)

    companion object {
        /**
         * The least the box magnifies the page, in device px per content px: writing stays a
         * comfortable size even with the note itself zoomed far out.
         */
        const val MAGNIFICATION = 2.0

        /** How much larger than the view the box shows the page, so a line in it stays comfortable. */
        private const val MAGNIFICATION_FACTOR = 2.0

        /**
         * The magnification the box wants over a view showing the page at [zoom] device px per
         * content px: [MAGNIFICATION_FACTOR] times the view's own scale, so the box always magnifies
         * by the same amount — zooming the view in never flattens the box into the page it is meant
         * to enlarge, whatever the display density — down to a floor of [MAGNIFICATION] for a note
         * zoomed right out.
         */
        fun magnificationFor(zoom: Double): Double =
            if (!zoom.isFinite() || zoom <= 0.0) MAGNIFICATION else max(MAGNIFICATION, zoom * MAGNIFICATION_FACTOR)

        /** Share of the viewport the box spans, and the widest it may get (dp), so it stays a box. */
        private const val WIDTH_FRACTION = 0.92
        private const val MAX_WIDTH_DP = 520.0

        /** The box's height (dp), capped at this share of a short viewport so room is left above it. */
        private const val BOX_HEIGHT_DP = 132.0
        private const val MAX_HEIGHT_FRACTION = 0.34

        /** Share of the box's content height a newline steps down, so consecutive lines just overlap. */
        private const val LINE_FRACTION = 0.75

        /** Share of the target's width, at its right edge, that arms an advance. */
        private const val ADVANCE_MARGIN_FRACTION = 0.12

        /** Share of the target's width the box shifts by; wider than the margin, so one step always clears it. */
        private const val ADVANCE_STEP_FRACTION = 0.5

        /** Content px treated as being at the page's edge, so a flush target counts as flush. */
        private const val EDGE_EPS = 1e-6
    }
}
