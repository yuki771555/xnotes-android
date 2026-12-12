package com.xnotes.core.handwriting

/**
 * The contract the rest of the app sees for handwriting recognition (Issue #17):
 * strokes in, candidate texts out, and nothing about any recognition engine.
 *
 * This file, [NoHandwritingRecognizer] and the DTOs beside them live in the
 * `:handwriting-api` module, which is deliberately pure Kotlin: no Android
 * types and no engine types cross this line, and the module does not depend on
 * `:app`. Dependency arrows therefore only ever point *into* it — `:app` and,
 * later, `:handwriting-mlkit` (ML Kit Digital Ink) both depend on
 * `:handwriting-api`, and the engine module never depends on `:app`. That is
 * what lets the core, the search index and the file format be built, tested and
 * shipped (the F-Droid `foss` flavour) with no engine present at all, and lets
 * the engine land in its own module without dragging the app along. A real
 * engine is only ever reached through [HandwritingRecognition]; see
 * docs/handwriting-recognition.md for the isolation design and the decision
 * record behind it.
 *
 * Callers must treat [HandwritingRecognizer.availability] as the feature's
 * on/off switch: when it is [RecognitionAvailability.ENGINE_ABSENT] the
 * feature's entry points are not shown at all (no greyed-out buttons), and
 * when it is [RecognitionAvailability.MODEL_NOT_DOWNLOADED] the only entry
 * point shown is the explicit, user-initiated model download. Because that
 * answer can require an asynchronous model query, [HandwritingRecognizer]
 * splits it in two: [HandwritingRecognizer.enginePresent] is the cheap local
 * "does this build carry an engine at all" flag, and
 * [HandwritingRecognizer.availability] is the full, possibly remote, answer.
 */

/** One sampled point of a stroke, in the same units as the stroke itself. */
data class InkPoint(
    val x: Float,
    val y: Float,
    /**
     * Milliseconds since the first point of the first stroke, when the source
     * knows it; null when it does not (engines accept missing timestamps, at
     * some cost to accuracy). XNotes samples carry a per-stroke relative time,
     * which the app's `InkConversion` rebases onto the whole ink.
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

/** What one [HandwritingRecognizer.downloadModel] call ended with. */
sealed interface ModelDownloadResult {
    /** The model for the requested language is on the device and can be used. */
    data object Downloaded : ModelDownloadResult

    /**
     * The download did not happen or did not finish ([reason]: no engine in this
     * build, no network, the user cancelled, Play services refused, …). For logs
     * and diagnostics, not for display as-is.
     */
    data class Failed(val reason: String) : ModelDownloadResult
}

/**
 * A handwriting recognition engine, hidden behind this one interface.
 * Implementations are asynchronous wherever an engine has to be — recognition
 * and model downloads run off the caller's thread and answer on [callback], on
 * an unspecified thread — and synchronous only where the contract promises it
 * can be, which today is [enginePresent] alone.
 *
 * An implementation may serve many calls, but [close] ends it, and it must not
 * be used after that. The caller that got it from
 * [HandwritingRecognition.create] owns it and must close it; the recognizer
 * never closes itself.
 */
interface HandwritingRecognizer : AutoCloseable {
    /**
     * True when this build carries an engine at all, whatever its model state.
     *
     * Cheap and local by contract: no model query, no disk or network access, no
     * blocking, so it is safe to read on any thread — on the main thread, at
     * startup, from a `remember` — before any other member. A model query is not
     * cheap and is often asynchronous (ML Kit's `RemoteModelManager` returns a
     * `Task`, and blocking on one on the main thread throws), which is why "is it
     * ready" lives in the asynchronous [availability] instead of here.
     */
    val enginePresent: Boolean

    /**
     * Ask the engine whether recognition can run for [languageTag] right now.
     *
     * Asynchronous because the answer can be: whether a model is on the device is
     * an engine query, and some engines only answer it off the caller's thread.
     * [callback] is invoked exactly once, on an unspecified thread, with
     * [RecognitionAvailability.ENGINE_ABSENT] when [enginePresent] is false. Never
     * blocks the caller.
     */
    fun availability(languageTag: String = "ja", callback: (RecognitionAvailability) -> Unit)

    /**
     * Ask the engine to download its model for [languageTag] (about 20 MB for
     * ML Kit). Only ever called from an explicit user action, never
     * automatically and never before that action.
     *
     * [allowMobileData] is false by default: a ~20 MB download is Wi-Fi-only
     * unless the user has explicitly agreed to spend mobile data on it, which
     * keeps an explicit opt-in from turning into a surprise on a metered
     * connection. The answer arrives on [callback] exactly once, on an
     * unspecified thread: [ModelDownloadResult.Downloaded] once the model is on
     * the device and usable, [ModelDownloadResult.Failed] with a diagnostic
     * [ModelDownloadResult.Failed.reason] otherwise.
     */
    fun downloadModel(
        languageTag: String = "ja",
        allowMobileData: Boolean = false,
        callback: (ModelDownloadResult) -> Unit,
    )

    /**
     * Recognise [request]; the outcome arrives on [callback] exactly once.
     *
     * Ink with no points at all — no strokes, or only strokes whose points are
     * empty — is never sent to an engine: an engine asked to read nothing tends
     * to answer with an error, or with a cancel, rather than with silence. The
     * callback receives [RecognitionOutcome.Success] with no candidates instead,
     * so the "there was nothing to read" path is one the caller already handles.
     */
    fun recognize(request: RecognitionRequest, callback: (RecognitionOutcome) -> Unit)

    /**
     * Release engine resources and cancel anything still in flight.
     *
     * Once `close()` returns, no pending [recognize], [downloadModel] or
     * [availability] callback is delivered: in-flight work is cancelled
     * best-effort, so a callback the engine had already started on another
     * thread may still race its way out and arrive. Nothing else may be called
     * afterwards; the recognizer must not be used after `close()`. Closing twice
     * is harmless.
     *
     * It is an override of [AutoCloseable.close] so callers can hand ownership to
     * `.use { }` and cannot forget it.
     */
    override fun close()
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

    /**
     * True when this build carries an engine at all, whatever its model state.
     *
     * This is the cheap, synchronous question ("should the feature's entry points
     * exist?"), not "can it run right now" — that is
     * [HandwritingRecognizer.availability], which may need to query the device. It
     * reads [HandwritingRecognizer.enginePresent] on a recognizer from [create]
     * and closes it again before returning, on both paths and when the read
     * throws, so a probe cannot leak an engine instance.
     */
    fun isEnginePresent(): Boolean {
        val recognizer = create()
        return try {
            recognizer.enginePresent
        } finally {
            recognizer.close()
        }
    }
}
