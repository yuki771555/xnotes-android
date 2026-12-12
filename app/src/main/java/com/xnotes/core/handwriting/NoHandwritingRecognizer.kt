package com.xnotes.core.handwriting

/**
 * The recognizer every build without an engine module uses: it reports
 * [RecognitionAvailability.ENGINE_ABSENT] for everything, so the feature's
 * entry points stay hidden and no code path has to special-case "no engine".
 * It never touches the network, the disk, or the strokes it is handed.
 */
object NoHandwritingRecognizer : HandwritingRecognizer {
    override fun availability(languageTag: String): RecognitionAvailability =
        RecognitionAvailability.ENGINE_ABSENT

    override fun downloadModel(languageTag: String, callback: (Boolean) -> Unit) {
        callback(false)
    }

    override fun recognize(request: RecognitionRequest, callback: (RecognitionOutcome) -> Unit) {
        callback(RecognitionOutcome.Unavailable(RecognitionAvailability.ENGINE_ABSENT))
    }

    override fun close() = Unit
}
