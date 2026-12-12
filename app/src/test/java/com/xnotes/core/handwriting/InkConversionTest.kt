package com.xnotes.core.handwriting

import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stroke → ink conversion, which stays in `:app` because it is the one part of this package that
 * knows the app's [Stroke] model. The contract, the factory and the stub are tested in
 * `:handwriting-api`, where nothing Android exists to lean on.
 */
class InkConversionTest {

    private fun stroke(vararg samples: Sample): Stroke =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), samples.toList())

    @Test fun conversionKeepsEverySampleInOrder() {
        val ink = InkConversion.strokesToInk(
            listOf(
                stroke(Sample(1.0, 2.0, 1.0, t = 0.0), Sample(3.0, 4.0, 1.0, t = 16.0)),
                stroke(Sample(5.0, 6.0, 1.0, t = 0.0)),
            ),
        )
        assertEquals(2, ink.size)
        assertEquals(listOf(InkPoint(1f, 2f, 0L), InkPoint(3f, 4f, 16L)), ink[0].points)
        assertEquals(listOf(InkPoint(5f, 6f, 16L)), ink[1].points)
    }

    @Test fun conversionNeverLetsTimeRunBackwardsInsideAStroke() {
        val ink = InkConversion.strokesToInk(
            listOf(stroke(Sample(0.0, 0.0, 1.0, t = 30.0), Sample(1.0, 1.0, 1.0, t = 10.0))),
        )
        val times = ink[0].points.map { it.tMillis }
        assertTrue(times.zipWithNext().all { (a, b) -> a!! <= b!! })
    }

    @Test fun aStrokeWithNoSamplesIsDroppedAndLeavesTheTimelineAlone() {
        // Empty strokes can appear in a hand-built selection; an engine cannot read one, and some
        // reject the whole request over it, so they are dropped before conversion.
        val ink = InkConversion.strokesToInk(
            listOf(
                stroke(),
                stroke(Sample(1.0, 2.0, 1.0, t = 0.0), Sample(3.0, 4.0, 1.0, t = 8.0)),
                stroke(),
                stroke(Sample(5.0, 6.0, 1.0, t = 0.0)),
            ),
        )
        assertEquals(2, ink.size)
        assertEquals(listOf(InkPoint(1f, 2f, 0L), InkPoint(3f, 4f, 8L)), ink[0].points)
        assertEquals(listOf(InkPoint(5f, 6f, 8L)), ink[1].points)
    }

    @Test fun theWritingAreaIsCarriedIntoTheRequest() {
        val request = InkConversion.requestFor(
            strokes = listOf(stroke(Sample(1.0, 2.0, 1.0, t = 0.0))),
            preContext = "今日は",
            writingAreaWidth = 480f,
            writingAreaHeight = 160f,
        )
        assertEquals(480f, request.writingAreaWidth!!, 0f)
        assertEquals(160f, request.writingAreaHeight!!, 0f)
        assertEquals("今日は", request.preContext)
    }

    @Test fun anEmptyStrokeListConvertsToAnEmptyInk() {
        assertTrue(InkConversion.strokesToInk(emptyList()).isEmpty())
        assertEquals("ja", InkConversion.requestFor(emptyList()).languageTag)
        // The optional hints stay null when the caller has nothing to say about them.
        assertNull(InkConversion.requestFor(emptyList()).writingAreaWidth)
        assertNull(InkConversion.requestFor(emptyList()).writingAreaHeight)
    }
}
