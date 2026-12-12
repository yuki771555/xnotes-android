package com.xnotes.canvas

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomWindowTest {

    /** A 400x200 box at the bottom of a 1000x800 viewport, showing 200x100 of the page at 2x. */
    private fun window() = ZoomWindow().apply {
        visible = true
        magnification = 2.0
        boxWidthPx = 400.0
        boxHeightPx = 200.0
        viewport = Rect(0.0, 0.0, 1000.0, 800.0)
    }

    /** The same box, on a 1000x1000 page at its top-left, with lines starting at the page's edge. */
    private fun onPage() = window().apply {
        page = Rect(0.0, 0.0, 1000.0, 1000.0)
        pageIndex = 0
        lineStartX = 0.0
        lineHeightPx = 100.0
        initialized = true
    }

    @Test fun theTargetMapsExactlyOntoTheBox() {
        val zw = window()
        // At 2x, the target's 200x100 shows as the box's 400x200, corner for corner.
        assertEquals(Pt(300.0, 600.0), zw.contentToBox(Pt(0.0, 0.0)))     // target top-left -> box top-left
        assertEquals(Pt(700.0, 800.0), zw.contentToBox(Pt(200.0, 100.0))) // target bottom-right -> box bottom-right
        assertEquals(Pt(0.0, 0.0), zw.boxToContent(Pt(300.0, 600.0)))
        assertEquals(Pt(200.0, 100.0), zw.boxToContent(Pt(700.0, 800.0)))
    }

    @Test fun contentRoundTripsThroughTheBox() {
        val zw = window()
        zw.targetLeft = 40.0
        zw.targetTop = 25.0
        for (p in listOf(Pt(40.0, 25.0), Pt(123.5, 45.25), Pt(239.9, 124.9))) {
            val back = zw.boxToContent(zw.contentToBox(p))
            assertEquals(p.x, back.x, 1e-9)
            assertEquals(p.y, back.y, 1e-9)
        }
    }

    @Test fun theBoxRoundTripsThroughContent() {
        val zw = window()
        zw.targetLeft = 40.0
        zw.targetTop = 25.0
        for (v in listOf(Pt(300.0, 600.0), Pt(455.5, 700.25), Pt(699.0, 799.0))) {
            val back = zw.contentToBox(zw.boxToContent(v))
            assertEquals(v.x, back.x, 1e-9)
            assertEquals(v.y, back.y, 1e-9)
        }
    }

    @Test fun magnificationScalesContentIntoTheBox() {
        val zw = window()
        // A 10 content px step of the page shows as 20 box px...
        assertEquals(20.0, zw.contentToBox(Pt(10.0, 0.0)).x - zw.contentToBox(Pt(0.0, 0.0)).x, 1e-9)
        // ...so a 20 box px step under the pen is 10 content px of ink.
        assertEquals(10.0, zw.boxToContent(Pt(320.0, 600.0)).x - zw.boxToContent(Pt(300.0, 600.0)).x, 1e-9)
        // Tightening the magnification shows less of the page in the same box.
        zw.magnification = 4.0
        assertEquals(100.0, zw.targetW, 1e-9)
        assertEquals(50.0, zw.targetH, 1e-9)
        assertEquals(5.0, zw.boxToContent(Pt(320.0, 600.0)).x - zw.boxToContent(Pt(300.0, 600.0)).x, 1e-9)
    }

    @Test fun theBoxIsBottomCentredAndClearOfTheToolbar() {
        val zw = window()
        assertEquals(Rect(300.0, 600.0, 400.0, 200.0), zw.boxRect())
        zw.bottomInsetPx = 96.0 // a floating toolbar lives here
        assertEquals(Rect(300.0, 504.0, 400.0, 200.0), zw.boxRect())
    }

    @Test fun onlyTheBoxTakesThePen() {
        val zw = window()
        assertTrue(zw.boxContains(Pt(500.0, 700.0)))
        assertFalse(zw.boxContains(Pt(500.0, 590.0))) // above the box
        assertFalse(zw.boxContains(Pt(290.0, 700.0))) // left of it
    }

    @Test fun layoutSizesTheBoxAndTheTargetWithIt() {
        val zw = ZoomWindow().apply { visible = true }
        zw.layout(viewportW = 1000.0, viewportH = 800.0, bottomInsetPx = 0.0, density = 1.0)
        assertEquals(520.0, zw.boxWidthPx, 1e-9) // never wider than 520 dp
        assertEquals(132.0, zw.boxHeightPx, 1e-9)
        assertEquals(260.0, zw.targetW, 1e-9) // the box seen at 2x
        assertEquals(66.0, zw.targetH, 1e-9)
        assertEquals(zw.targetH * 0.75, zw.lineHeightPx, 1e-9) // a newline steps by most of the box
        // A denser screen holds the same dp box in more pixels, still inside the viewport.
        zw.layout(viewportW = 1000.0, viewportH = 800.0, bottomInsetPx = 0.0, density = 2.0)
        assertEquals(920.0, zw.boxWidthPx, 1e-9) // 92% of the viewport, under the 1040 dp cap
        assertEquals(264.0, zw.boxHeightPx, 1e-9)
    }

    @Test fun advanceWaitsUntilThePenReachesTheRightMargin() {
        val zw = onPage()
        // The margin is the last 12% of the box: nothing moves while the pen is inside it.
        assertEquals(ZoomAdvance.NONE, zw.advanceIfNeeded(100.0, 50.0))
        assertEquals(ZoomAdvance.NONE, zw.advanceIfNeeded(175.0, 50.0))
        assertEquals(0.0, zw.targetLeft, 1e-9)
        // Reaching it steps the box right by half its width, and leaves the line alone.
        assertEquals(ZoomAdvance.RIGHT, zw.advanceIfNeeded(190.0, 50.0))
        assertEquals(100.0, zw.targetLeft, 1e-9)
        assertEquals(0.0, zw.targetTop, 1e-9)
    }

    @Test fun oneAdvanceClearsItsOwnMargin() {
        val zw = onPage()
        zw.advanceIfNeeded(190.0, 50.0)
        // The step is wider than the margin, so the same pen position cannot trigger it twice.
        assertEquals(ZoomAdvance.NONE, zw.advanceIfNeeded(190.0, 50.0))
        assertEquals(100.0, zw.targetLeft, 1e-9)
    }

    @Test fun atThePagesRightEdgeTheWritingWrapsToANewLine() {
        val zw = onPage()
        zw.targetLeft = 800.0 // flush with the page's right edge: no room left to step into
        zw.targetTop = 200.0
        zw.lineStartX = 40.0
        assertEquals(ZoomAdvance.NEWLINE, zw.advanceIfNeeded(990.0, 250.0))
        assertEquals(40.0, zw.targetLeft, 1e-9) // back to where the lines start
        assertEquals(300.0, zw.targetTop, 1e-9) // one line height down
    }

    @Test fun aNewlineAtThePageBottomStaysPut() {
        val zw = onPage()
        zw.targetLeft = 800.0
        zw.targetTop = 900.0 // flush with the page's bottom
        assertEquals(ZoomAdvance.NONE, zw.advanceIfNeeded(990.0, 950.0))
        assertEquals(800.0, zw.targetLeft, 1e-9)
        assertEquals(900.0, zw.targetTop, 1e-9)
    }

    @Test fun anAdvanceNeverLeavesThePage() {
        val zw = onPage()
        zw.targetLeft = 750.0 // room for only part of the 100 step before the page's right edge
        // 940 is inside the target (750..950) and past its advance margin, so it does move the box.
        assertEquals(ZoomAdvance.RIGHT, zw.advanceIfNeeded(940.0, 50.0))
        assertEquals(800.0, zw.targetLeft, 1e-9) // stopped at the page's right edge, not 750 + the 100 step
    }

    @Test fun onlyAStrokeWrittenInTheBoxStepsIt() {
        val zw = onPage()
        // Ink drawn straight on the page, however near the target's right edge: the box stays put.
        assertEquals(ZoomAdvance.NONE, zw.advanceFor(boxed = false, strokePage = 0, x = 990.0, y = 50.0))
        assertEquals(0.0, zw.targetLeft, 1e-9)
        // A boxed stroke on some other page is somewhere else entirely: no step either.
        assertEquals(ZoomAdvance.NONE, zw.advanceFor(boxed = true, strokePage = 3, x = 990.0, y = 50.0))
        assertEquals(0.0, zw.targetLeft, 1e-9)
        // Written through the box on the page it points at, it steps as any boxed stroke does.
        assertEquals(ZoomAdvance.RIGHT, zw.advanceFor(boxed = true, strokePage = 0, x = 190.0, y = 50.0))
        assertEquals(100.0, zw.targetLeft, 1e-9)
    }

    @Test fun theBoxMagnifiesWhateverTheViewShows() {
        val zw = ZoomWindow().apply { visible = true }
        // Zoomed in, the box keeps magnifying by the same factor rather than flattening into the
        // page: at 4x the view it shows content at 8 device px, not at the view's 4.
        zw.layout(viewportW = 1000.0, viewportH = 800.0, bottomInsetPx = 0.0, density = 1.0, zoom = 4.0)
        assertEquals(8.0, zw.magnification, 1e-9)
        assertEquals(2.0, zw.magnification / 4.0, 1e-9) // always twice the view
        assertEquals(65.0, zw.targetW, 1e-9) // 520 box px seen at 8x
        assertEquals(16.5, zw.targetH, 1e-9)
        // A view at 2x — fit width on a dense screen — is magnified too, not matched.
        zw.layout(viewportW = 1000.0, viewportH = 800.0, bottomInsetPx = 0.0, density = 1.0, zoom = 2.0)
        assertEquals(4.0, zw.magnification, 1e-9)
        assertEquals(130.0, zw.targetW, 1e-9)
        // Zoomed right out, the floor keeps the box writable instead of shrinking with the view.
        zw.layout(viewportW = 1000.0, viewportH = 800.0, bottomInsetPx = 0.0, density = 1.0, zoom = 0.25)
        assertEquals(ZoomWindow.MAGNIFICATION, zw.magnification, 1e-9)
        assertEquals(2.0, ZoomWindow.magnificationFor(0.25), 1e-9)
        assertEquals(6.0, ZoomWindow.magnificationFor(3.0), 1e-9)
    }

    @Test fun clampingPullsTheTargetOnToThePage() {
        val zw = onPage()
        zw.targetTop = 5000.0
        zw.clampToPage()
        assertEquals(900.0, zw.targetTop, 1e-9) // page bottom less the target's height
        zw.targetLeft = -50.0
        zw.clampToPage()
        assertEquals(0.0, zw.targetLeft, 1e-9)
        zw.targetLeft = 5000.0
        zw.clampToPage()
        assertEquals(800.0, zw.targetLeft, 1e-9) // page right less the target's width
    }

    @Test fun layoutKeepsTheTargetOnItsPageAfterAResize() {
        val zw = onPage()
        zw.targetLeft = 800.0
        zw.targetTop = 900.0
        zw.layout(viewportW = 600.0, viewportH = 500.0, bottomInsetPx = 0.0, density = 2.0)
        // The box grew on the denser screen, so its target grew and no longer fits flush: pulled in.
        assertEquals(724.0, zw.targetLeft, 1e-9) // 1000 less the target's 276
        assertEquals(900.0, zw.targetTop, 1e-9) // still fits at the bottom
    }

    @Test fun placeDefaultStartsWhereThePageShows() {
        val zw = window()
        zw.placeDefault(visible = Rect(120.0, 240.0, 600.0, 400.0), pageBounds = Rect(0.0, 0.0, 1000.0, 1000.0), index = 2)
        assertEquals(120.0, zw.targetLeft, 1e-9)
        assertEquals(240.0, zw.targetTop, 1e-9)
        assertEquals(120.0, zw.lineStartX, 1e-9) // lines stack from where the box started
        assertEquals(2, zw.pageIndex) // the page it was placed on, so later strokes know where they are
        assertTrue(zw.initialized)
    }

    @Test fun placeDefaultOnAPageEdgePullsTheTargetIn() {
        val zw = window()
        zw.placeDefault(visible = Rect(950.0, 980.0, 600.0, 400.0), pageBounds = Rect(0.0, 0.0, 1000.0, 1000.0))
        assertEquals(800.0, zw.targetLeft, 1e-9) // the page's right edge less the target's width
        assertEquals(900.0, zw.targetTop, 1e-9) // the page's bottom less the target's height
    }

    @Test fun aHiddenBoxNeverMoves() {
        val zw = onPage().apply { visible = false }
        assertEquals(ZoomAdvance.NONE, zw.advanceIfNeeded(999.0, 50.0))
        assertEquals(0.0, zw.targetLeft, 1e-9)
        assertEquals(0.0, zw.targetTop, 1e-9)
    }

    @Test fun aPageSizedPenLeavesTheSameInkInTheBoxAsOnThePage() {
        val cfg = ToolConfig(baseWidth = 4.0, scale = true)
        // Straight on the page: the width is a page width, so no surface divides it.
        val direct = PenSurface.configFor(cfg, InkPalette.DEFAULT, surfaceScale = 3.0)
        // Through the box: magnified with the page, so the ink on the page is the same width — not
        // half of it, as dividing by the box's magnification as well would leave.
        val boxed = PenSurface.configFor(cfg, InkPalette.DEFAULT, surfaceScale = 6.0)
        assertEquals(4.0, direct.baseWidth, 1e-9)
        assertEquals(4.0, boxed.baseWidth, 1e-9)
    }

    @Test fun aScreenSizedPenKeepsItsSizeOnWhicheverSurfaceItIsWrittenOn() {
        val cfg = ToolConfig(baseWidth = 4.0, scale = false, dashLength = 10.0, dashGap = 8.0)
        // A screen-sized pen is divided by the surface's own scale, so its on-screen width — the ink
        // as the hand sees it — is the same at any zoom, in the box as on the page.
        for (surface in listOf(1.0, 2.0, 4.0, 8.0)) {
            val c = PenSurface.configFor(cfg, InkPalette.DEFAULT, surfaceScale = surface)
            assertTrue(c.scale) // baked in as a page-sized stroke, so it is ordinary ink afterwards
            assertEquals(4.0, c.baseWidth * surface, 1e-9)
            assertEquals(10.0, c.dashLength * surface, 1e-9)
            assertEquals(8.0, c.dashGap * surface, 1e-9)
        }
        // The box is its own surface, at twice the view: the ink it leaves on the page is thinner by
        // exactly that, and never by the view's zoom and the box's magnification both.
        assertEquals(2.0, PenSurface.configFor(cfg, InkPalette.DEFAULT, surfaceScale = 2.0).baseWidth, 1e-9)
        assertEquals(1.0, PenSurface.configFor(cfg, InkPalette.DEFAULT, surfaceScale = 4.0).baseWidth, 1e-9)
    }

    @Test fun onlyAPointInsideTheTargetStepsIt() {
        val zw = onPage()
        // Past the margin, but beyond the target's right edge: the stroke ran out of the box, so it
        // is not this writing and the box stays put.
        assertEquals(ZoomAdvance.NONE, zw.advanceIfNeeded(260.0, 50.0))
        assertEquals(0.0, zw.targetLeft, 1e-9)
        // The target's own right edge is still its writing, so it does step.
        assertEquals(ZoomAdvance.RIGHT, zw.advanceIfNeeded(200.0, 50.0))
        assertEquals(100.0, zw.targetLeft, 1e-9)
    }

    @Test fun inkOnAnotherLineNeverStepsTheBox() {
        val zw = onPage()
        // Right where this line would advance, but one line above the target and one below it: that
        // is other writing on the page, not the box's, so the box stays where it is.
        assertEquals(ZoomAdvance.NONE, zw.advanceIfNeeded(190.0, -40.0))
        assertEquals(ZoomAdvance.NONE, zw.advanceIfNeeded(190.0, 140.0))
        assertEquals(0.0, zw.targetLeft, 1e-9)
        assertEquals(0.0, zw.targetTop, 1e-9)
        // The same x on the target's own line does step it.
        assertEquals(ZoomAdvance.RIGHT, zw.advanceIfNeeded(190.0, 50.0))
    }

    @Test fun aStrokeThatRanOutOfTheBoxNeverStepsIt() {
        val zw = onPage()
        // A boxed stroke whose end is off to the right of the box, or above it, is not writing the
        // box shows: it never steps it, whatever page it is on.
        assertEquals(ZoomAdvance.NONE, zw.advanceFor(boxed = true, strokePage = 0, x = 240.0, y = 50.0))
        assertEquals(ZoomAdvance.NONE, zw.advanceFor(boxed = true, strokePage = 0, x = 190.0, y = -5.0))
        assertEquals(0.0, zw.targetLeft, 1e-9)
        // Inside the target it steps, so the guard is the bounds and not a blanket refusal.
        assertEquals(ZoomAdvance.RIGHT, zw.advanceFor(boxed = true, strokePage = 0, x = 190.0, y = 50.0))
    }

    @Test fun onlyTheBoxMapsAPressThroughIt() {
        val zw = onPage()
        // Inside the box the press is the box's: it maps onto the target, magnified...
        assertEquals(Pt(0.0, 0.0), zw.boxedPoint(Pt(300.0, 600.0)))
        assertEquals(zw.boxToContent(Pt(500.0, 700.0)), zw.boxedPoint(Pt(500.0, 700.0)))
        // ...and outside it the press belongs to the paper it landed on, so no tool may take it for
        // the box's and act on the page the box hides.
        assertNull(zw.boxedPoint(Pt(500.0, 500.0)))
        assertNull(zw.boxedPoint(Pt(100.0, 700.0)))
        // A box put away, or one not yet placed on a page, owns no press at all.
        zw.visible = false
        assertNull(zw.boxedPoint(Pt(500.0, 700.0)))
        zw.visible = true
        zw.pageIndex = -1
        assertNull(zw.boxedPoint(Pt(500.0, 700.0)))
    }
}
