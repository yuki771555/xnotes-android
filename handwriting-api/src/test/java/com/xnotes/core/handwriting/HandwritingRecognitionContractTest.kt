package com.xnotes.core.handwriting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The contract, the factory and the stub, tested where they now live: `:handwriting-api`, which
 * has no Android on its compile classpath at all. If this file compiles and runs, the contract is
 * usable without an app and without an engine, which is the isolation Issue #17 asks for. Stroke
 * conversion stays in `:app` (`InkConversionTest`), since it knows the app's `Stroke` model.
 */
class HandwritingRecognitionContractTest {

    @Test fun theDefaultFactoryIsTheStubSoNoBuildNeedsAnEngine() {
        assertSame(NoHandwritingRecognizer, HandwritingRecognition.create())
        assertFalse(HandwritingRecognition.isEnginePresent())
    }

    @Test fun theStubReportsEngineAbsentForEveryLanguage() {
        assertEquals(
            RecognitionAvailability.ENGINE_ABSENT,
            availabilityOf(NoHandwritingRecognizer, "ja"),
        )
        assertEquals(
            RecognitionAvailability.ENGINE_ABSENT,
            availabilityOf(NoHandwritingRecognizer, "en-US"),
        )
    }

    @Test fun theStubNeverDownloadsAModel() {
        var result: ModelDownloadResult? = null
        NoHandwritingRecognizer.downloadModel("ja") { result = it }
        val failed = result as? ModelDownloadResult.Failed
        assertTrue("the stub answered $result instead of Failed", failed != null)
        assertTrue(failed!!.reason.isNotEmpty())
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

    @Test fun inkWithNoPointsIsASuccessWithNoCandidates() {
        // No strokes at all.
        var outcome: RecognitionOutcome? = null
        NoHandwritingRecognizer.recognize(RecognitionRequest(strokes = emptyList())) { outcome = it }
        assertEquals(RecognitionOutcome.Success(emptyList()), outcome)

        // Strokes that carry no points: just as empty as no strokes, and not an engine's problem.
        outcome = null
        NoHandwritingRecognizer.recognize(
            RecognitionRequest(strokes = listOf(InkStroke(emptyList()))),
        ) { outcome = it }
        assertEquals(RecognitionOutcome.Success(emptyList()), outcome)
    }

    @Test fun everyStubCallbackIsInvokedExactlyOnce() {
        var availabilityCalls = 0
        NoHandwritingRecognizer.availability("ja") { availabilityCalls++ }
        var downloadCalls = 0
        NoHandwritingRecognizer.downloadModel("ja") { downloadCalls++ }
        var recognizeCalls = 0
        NoHandwritingRecognizer.recognize(
            RecognitionRequest(strokes = listOf(InkStroke(listOf(InkPoint(1f, 2f))))),
        ) { recognizeCalls++ }
        assertEquals(1, availabilityCalls)
        assertEquals(1, downloadCalls)
        assertEquals(1, recognizeCalls)
    }

    @Test fun isEnginePresentClosesTheRecognizerItCreated() {
        val fake = FakeRecognizer(present = { true })
        withFactory(fake) {
            assertTrue(HandwritingRecognition.isEnginePresent())
            assertEquals(1, fake.closes)
        }
    }

    @Test fun isEnginePresentClosesTheRecognizerItCreatedWhenThereIsNoEngine() {
        val fake = FakeRecognizer(present = { false })
        withFactory(fake) {
            assertFalse(HandwritingRecognition.isEnginePresent())
            assertEquals(1, fake.closes)
        }
    }

    @Test fun isEnginePresentClosesTheRecognizerItCreatedWhenTheCheckThrows() {
        // The close has to survive the failure: a probe that throws must not leave an engine open.
        // enginePresent is what isEnginePresent() reads now that availability() is asynchronous.
        val fake = FakeRecognizer(present = { throw IllegalStateException("engine state unavailable") })
        withFactory(fake) {
            try {
                HandwritingRecognition.isEnginePresent()
                fail("the engine's failure should reach the caller")
            } catch (expected: IllegalStateException) {
                assertEquals("engine state unavailable", expected.message)
            }
            assertEquals(1, fake.closes)
        }
    }

    @Test fun aSwappedFactoryIsUsedByCreateAndByIsEnginePresent() {
        val original = HandwritingRecognition.factory
        val fake = FakeRecognizer(present = { true })
        try {
            HandwritingRecognition.factory = { fake }
            assertSame(fake, HandwritingRecognition.create())
            assertTrue(HandwritingRecognition.isEnginePresent())
            // create() hands the recognizer over unclosed; only the isEnginePresent() probe above
            // closes anything, and it closes exactly its own.
            assertEquals(1, fake.closes)
        } finally {
            HandwritingRecognition.factory = original
        }
    }

    @Test fun useClosesTheRecognizerTheCallerOwns() {
        val fake = FakeRecognizer(present = { true })
        fake.use { assertTrue(it.enginePresent) }
        assertEquals(1, fake.closes)
    }

    private fun availabilityOf(
        recognizer: HandwritingRecognizer,
        languageTag: String,
    ): RecognitionAvailability? {
        var answer: RecognitionAvailability? = null
        recognizer.availability(languageTag) { answer = it }
        return answer
    }

    /** Runs [block] with [fake] as the registered factory, restoring the previous one whatever happens. */
    private fun withFactory(fake: HandwritingRecognizer, block: () -> Unit) {
        val original = HandwritingRecognition.factory
        try {
            HandwritingRecognition.factory = { fake }
            block()
        } finally {
            HandwritingRecognition.factory = original
        }
    }

    /**
     * A recognizer that records only what these tests ask about: how often it was closed, and what
     * its `present` lambda answers for [HandwritingRecognizer.enginePresent]. Everything else
     * answers as an engine in its ready state would, so a test can tell the real call path from a
     * default.
     */
    private class FakeRecognizer(
        private val present: () -> Boolean,
    ) : HandwritingRecognizer {
        var closes = 0
            private set

        override val enginePresent: Boolean get() = present()

        override fun availability(languageTag: String, callback: (RecognitionAvailability) -> Unit) {
            callback(RecognitionAvailability.READY)
        }

        override fun downloadModel(
            languageTag: String,
            allowMobileData: Boolean,
            callback: (ModelDownloadResult) -> Unit,
        ) {
            callback(ModelDownloadResult.Downloaded)
        }

        override fun recognize(request: RecognitionRequest, callback: (RecognitionOutcome) -> Unit) {
            callback(RecognitionOutcome.Success(emptyList()))
        }

        override fun close() {
            closes++
        }
    }
}
