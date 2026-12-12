package com.xnotes.core.handwriting

/**
 * The contract the rest of the app sees for handwriting recognition (Issue #17):
 * strokes in, candidate texts out, and nothing about any recognition engine.
 *
 * This package is deliberately pure Kotlin: no Android types and no engine
 * types cross this line, so the core, the search index and the file format can
 * be built, tested and shipped (the F-Droid `foss` flavour) with no engine
 * present at all. A real engine lives in its own Gradle module
 * (`:handwriting-mlkit`, ML Kit Digital Ink) and is only ever reached through
 * [HandwritingRecognition]; see docs/handwriting-recognition.md for the
 * isolation design and the decision record behind it.
 *
 * Callers must treat [HandwritingRecognizer.availability] as the feature's
 * on/off switch: when it is [RecognitionAvailability.ENGINE_ABSENT] the
 * feature's entry points are not shown at all (no greyed-out buttons), and
 * when it is [RecognitionAvailability.MODEL_NOT_DOWNLOADED] the only entry
 * point shown is the explicit, user-initiated model download.
 */

/** One sampled point of a stroke, in the same units as the stroke itself. */
data class InkPoint(
    val x: Float,
    val y: Float,
    /**
     * Milliseconds since the first point of the first stroke, when the source
     * knows it; null when it does not (engines accept missing timestamps, at
     * some cost to accuracy). XNotes samples carry a per-stroke relative time,
     * which [InkConversion] rebases onto the whole ink.
     */
    val tMillis: Long? = null,
)

/** One pen-down to pen-up stroke: its points in the order they were drawn. */
data class InkStroke(val points: List<InkPoint>)

/**
 * A request to recognise [strokes] as one piece of writing (a word, a line, or
 * a selected run of strokes). Engines assume the strokes are in natural
 * writing order; strokes rewritten later should be recognised separately and
 * merged by the caller.
 */
data class RecognitionRequest(
    val strokes: List<InkStroke>,
    /** BCP-47 tag of the writing's language; Japanese is "ja". */
    val languageTag: String = "ja",
    /** The text immediately before [strokes], up to 20 characters, if known. */
    val preContext: String? = null,
    /** Width of one line's writing area, in stroke units, if known. */
    val writingAreaWidth: Float? = null,
    /** Height of one line's writing area, in stroke units, if known. */
    val writingAreaHeight: Float? = null,
)

/** One possible reading of the ink, best first as returned by the engine. */
data class RecognitionCandidate(
    val text: String,
    /** Engine confidence in [0, 1] when the engine reports one; text engines often do not. */
    val score: Float? = null,
)

/** Whether recognition can run right now, and if not, why not. */
enum class RecognitionAvailability {
    /** An engine is installed and its model for the language is on the device. */
    READY,

    /** An engine is installed, but its language model has not been downloaded yet. */
    MODEL_NOT_DOWNLOADED,

    /** No engine is installed in this build (the stub, F-Droid builds, Play-services-free devices). */
    ENGINE_ABSENT,
}

/** What one [HandwritingRecognizer.recognize] call came back with. */
sealed interface RecognitionOutcome {
    /** The engine read the ink; [candidates] are best-first and may be empty. */
    data class Success(val candidates: List<RecognitionCandidate>) : RecognitionOutcome

    /** Recognition cannot run; [availability] says why, so the UI can react without parsing text. */
    data class Unavailable(val availability: RecognitionAvailability) : RecognitionOutcome

    /** The engine ran and failed; [reason] is for logs and diagnostics, not for display as-is. */
    data class Failure(val reason: String) : RecognitionOutcome
}

/**
 * A handwriting recognition engine, hidden behind this one interface.
 * Implementations are asynchronous (engines run off the caller's thread and
 * model downloads take time), so results arrive on [callback], on an
 * unspecified thread.
 */
interface HandwritingRecognizer {
    /** Whether recognition can run for [languageTag] right now. Cheap and local; safe on any thread. */
    fun availability(languageTag: String = "ja"): RecognitionAvailability

    /**
     * Ask the engine to download its model for [languageTag] (about 20 MB for
     * ML Kit). Only ever called from an explicit user action; [callback]
     * receives true once the model is on the device.
     */
    fun downloadModel(languageTag: String = "ja", callback: (Boolean) -> Unit)

    /** Recognise [request]; the outcome arrives on [callback] exactly once. */
    fun recognize(request: RecognitionRequest, callback: (RecognitionOutcome) -> Unit)

    /** Release engine resources. The recognizer must not be used afterwards. */
    fun close()
}

/**
 * The one door the app uses to reach a recognizer. Defaults to
 * [NoHandwritingRecognizer]; a build that carries an engine module registers
 * its factory here at startup (the engine module is found by reflection, so a
 * build without it links nothing of it). Tests may swap the factory and must
 * restore it.
 */
object HandwritingRecognition {
    @Volatile
    var factory: () -> HandwritingRecognizer = { NoHandwritingRecognizer }

    /** A new recognizer from the registered factory. The caller owns it and must [HandwritingRecognizer.close] it. */
    fun create(): HandwritingRecognizer = factory()

    /** True when this build carries an engine at all, whatever its model state. */
    fun isEnginePresent(): Boolean = create().availability() != RecognitionAvailability.ENGINE_ABSENT
}
