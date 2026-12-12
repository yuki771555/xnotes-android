package com.xnotes.core.handwriting

import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingRecognitionTest {

    private fun stroke(vararg samples: Sample): Stroke =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), samples.toList())

    @Test fun theStubReportsNoEngineForEveryLanguage() {
        assertEquals(
            RecognitionAvailability.ENGINE_ABSENT,
            NoHandwritingRecognizer.availability("ja"),
        )
        assertEquals(
            RecognitionAvailability.ENGINE_ABSENT,
            NoHandwritingRecognizer.availability("en-US"),
        )
    }

    @Test fun theStubNeverDownloadsAModel() {
        var downloaded: Boolean? = null
        NoHandwritingRecognizer.downloadModel("ja") { downloaded = it }
        assertEquals(false, downloaded)
    }

    @Test fun theStubAnswersUnavailableWithoutReadingTheInk() {
        var outcome: RecognitionOutcome? = null
        NoHandwritingRecognizer.recognize(
            RecognitionRequest(strokes = listOf(InkStroke(listOf(InkPoint(1f, 2f, 0L))))),
        ) { outcome = it }
        assertEquals(
            RecognitionOutcome.Unavailable(RecognitionAvailability.ENGINE_ABSENT),
            outcome,
        )
    }

    @Test fun theDefaultFactoryIsTheStubSoNoBuildNeedsAnEngine() {
        assertSame(NoHandwritingRecognizer, HandwritingRecognition.create())
        assertFalse(HandwritingRecognition.isEnginePresent())
    }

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

    @Test fun anEmptyStrokeListConvertsToAnEmptyInk() {
        assertTrue(InkConversion.strokesToInk(emptyList()).isEmpty())
        assertEquals("ja", InkConversion.requestFor(emptyList()).languageTag)
    }
}
