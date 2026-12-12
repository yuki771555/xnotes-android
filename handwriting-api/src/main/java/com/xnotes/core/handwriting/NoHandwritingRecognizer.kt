package com.xnotes.core.handwriting

/**
 * The recognizer every build without an engine module uses: it reports
 * [RecognitionAvailability.ENGINE_ABSENT] for everything, so the feature's
 * entry points stay hidden and no code path has to special-case "no engine".
 * It never touches the network, the disk, or the strokes it is handed.
 *
 * Its answers are all immediate: every callback is invoked before the call
 * returns. The contract allows either (implementations may answer on any
 * thread, asynchronously), and the stub taking the immediate path keeps it
 * usable from tests and from code that asks once at startup, with nothing to
 * wait for and no thread to own.
 */
object NoHandwritingRecognizer : HandwritingRecognizer {
    override val enginePresent: Boolean = false

    override fun availability(languageTag: String, callback: (RecognitionAvailability) -> Unit) {
        callback(RecognitionAvailability.ENGINE_ABSENT)
    }

    override fun downloadModel(
        languageTag: String,
        allowMobileData: Boolean,
        callback: (ModelDownloadResult) -> Unit,
    ) {
        // Nothing to download, and the reason says so rather than blaming the network or the user.
        callback(ModelDownloadResult.Failed("no handwriting engine in this build"))
    }

    override fun recognize(request: RecognitionRequest, callback: (RecognitionOutcome) -> Unit) {
        // Empty ink is a success with no candidates in every implementation, engine or not (see the
        // contract on recognize()); anything with a point in it is unavailable here, since this
        // build has no engine to read it.
        if (request.strokes.all { it.points.isEmpty() }) {
            callback(RecognitionOutcome.Success(emptyList()))
        } else {
            callback(RecognitionOutcome.Unavailable(RecognitionAvailability.ENGINE_ABSENT))
        }
    }

    override fun close() = Unit
}
