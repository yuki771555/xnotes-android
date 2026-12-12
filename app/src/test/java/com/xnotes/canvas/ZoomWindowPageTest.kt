package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.model.Document
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which page the zoom window opens on (see [CanvasState.layoutZoomWindow] and
 * [CanvasState.placeZoomWindowOnPageInView]): the one the eye is on — not page 0, and not whichever
 * page the box's last target happened to sit on before the note was scrolled.
 */
class ZoomWindowPageTest {

    /** Four 800x600 pages in a 1000x700 viewport: the page scrolled to fills most of the view. */
    private fun state(pages: Int = 4, paginated: Boolean = false): CanvasState =
        CanvasState(
            Document.blankPixels(count = pages, width = 800.0, height = 600.0),
            FakeSurfaceFactory(),
            Palette.DEFAULT,
        ).apply {
            viewportW = 1000
            viewportH = 700
            if (paginated) {
                viewingMode = ViewingMode.SINGLE
                verticalScroll = false
            }
            relayout()
        }

    @Test fun theBoxOpensOnThePageTheViewShows() {
        val st = state()
        st.goToPage(1)
        st.zoomWindow.visible = true
        st.layoutZoomWindow() // showing the box lays it out, which places it on the page in view
        assertEquals(1, st.zoomWindow.pageIndex)
        assertEquals(st.pageRects[1], st.zoomWindow.page)
        // And the target sits on that page, not clamped on to page 0's corner.
        assertTrue(st.pageRects[1].contains(st.zoomWindow.target.topLeft))
        assertTrue(st.pageRects[1].contains(st.zoomWindow.target.center))
    }

    @Test fun reopeningAfterAScrollOpensOnTheNewPage() {
        val st = state()
        st.zoomWindow.visible = true
        st.layoutZoomWindow()
        assertEquals(0, st.zoomWindow.pageIndex)
        st.zoomWindow.visible = false
        st.goToPage(2) // the note is scrolled to another page while the box is off
        st.zoomWindow.visible = true
        st.placeZoomWindowOnPageInView() // each showing re-places it where the eye is
        assertEquals(2, st.zoomWindow.pageIndex)
        assertEquals(st.pageRects[2], st.zoomWindow.page)
    }

    @Test fun aPaginatedNoteOpensItOnThePageOfItsRow() {
        val st = state(paginated = true)
        st.goToPage(2)
        st.zoomWindow.visible = true
        st.layoutZoomWindow()
        assertEquals(2, st.zoomWindow.pageIndex)
        assertEquals(st.pageRects[2], st.zoomWindow.page)
    }

    @Test fun theBoxFollowsItsPageWhenTheLayoutMovesIt() {
        val st = state()
        st.goToPage(1)
        st.zoomWindow.visible = true
        st.layoutZoomWindow()
        val was = st.zoomWindow.page
        // A rotation (a page inserted or deleted, or another viewing mode, does the same) lays the
        // pages out again: the target must follow its page rather than hang off the old rect.
        st.rotationDeg = 90
        st.relayout()
        st.layoutZoomWindow()
        assertNotEquals(was, st.zoomWindow.page)
        assertEquals(st.pageRects[1], st.zoomWindow.page)
        assertTrue(st.zoomWindow.page.contains(st.zoomWindow.target.topLeft))
    }

    @Test fun aPressInTheBoxMapsOnToItsPageAndNowhereElse() {
        val st = state()
        st.goToPage(1)
        st.zoomWindow.visible = true
        st.layoutZoomWindow()
        val zw = st.zoomWindow
        val at = zw.boxRect().center
        // The press belongs to the box: it maps onto the target, which is on the page the box
        // points at, magnified...
        val mapped = zw.boxedPoint(at)
        assertNotNull(mapped)
        val target = mapped!!
        assertEquals(zw.pageIndex, st.pageIndexAtContent(target))
        assertTrue(zw.target.contains(target))
        // ...while the same press read as page coordinates lands outside the target: that is the
        // ink a tool mapping through the viewport would have addressed, on the page the box covers.
        val raw = st.viewportToContent(at)
        assertNotEquals(raw, target)
        assertFalse(zw.target.contains(raw))
    }

    @Test fun aBoxTheCanvasMayNotShowIsPutAwayAndStaysOff() {
        val st = state()
        st.zoomWindow.visible = true
        st.layoutZoomWindow()
        assertEquals(0, st.zoomWindow.pageIndex)
        // The pane switches to an infinite canvas: the box is put away with the page it pointed at,
        // and nothing can lay one out again while the canvas holds the pane.
        st.zoomWindowAllowed = false
        assertFalse(st.zoomWindow.visible)
        assertEquals(-1, st.zoomWindow.pageIndex)
        st.zoomWindow.visible = true
        st.layoutZoomWindow()
        assertEquals(-1, st.zoomWindow.pageIndex) // not placed, so no target is drawn
        assertFalse(st.zoomWindow.initialized)
        // Back on the paged note the box works again, placed fresh on the page in view.
        st.zoomWindowAllowed = true
        st.zoomWindow.visible = true
        st.layoutZoomWindow()
        assertEquals(0, st.zoomWindow.pageIndex)
        assertEquals(st.pageRects[0], st.zoomWindow.page)
    }
}
