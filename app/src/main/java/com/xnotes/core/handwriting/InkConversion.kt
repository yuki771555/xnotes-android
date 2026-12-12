package com.xnotes.core.handwriting

import com.xnotes.core.model.Stroke

/**
 * Turns XNotes strokes into the engine-neutral [InkStroke] form.
 *
 * The mapping is one-to-one on samples: a stroke's samples become one
 * [InkStroke]'s points, in drawing order, with positions as drawn. Times are
 * the one wrinkle: a [Stroke] sample's `t` is milliseconds since that
 * stroke's own first sample, while engines read one timeline for the whole
 * ink, so the strokes are laid end to end — each stroke starts where the
 * previous one ended. The gaps between strokes are therefore understated,
 * which engines tolerate (they segment on geometry first); what must not
 * happen is time going backwards inside a stroke, and the per-stroke clamp
 * below keeps even a hand-built stroke monotonic.
 *
 * A stroke with no samples is dropped rather than converted: it would reach the
 * engine as an empty stroke, which none can read and some reject, and it
 * contributes no timeline of its own either way.
 */
object InkConversion {
    fun strokesToInk(strokes: List<Stroke>): List<InkStroke> {
        var base = 0L
        return strokes.filter { it.sampleCount > 0 }.map { stroke ->
            var last = 0L
            val points = ArrayList<InkPoint>(stroke.sampleCount)
            for (i in 0 until stroke.sampleCount) {
                val t = maxOf(last, stroke.tAt(i).toLong())
                last = t
                points += InkPoint(
                    x = stroke.xAt(i).toFloat(),
                    y = stroke.yAt(i).toFloat(),
                    tMillis = base + t,
                )
            }
            base += last
            InkStroke(points)
        }
    }

    /**
     * A recognition request for [strokes] as one piece of writing. The writing area is passed
     * through as given: engines treat one line's box as a hint and read more accurately with one
     * than without, and a null simply says the caller does not know it.
     */
    fun requestFor(
        strokes: List<Stroke>,
        languageTag: String = "ja",
        preContext: String? = null,
        writingAreaWidth: Float? = null,
        writingAreaHeight: Float? = null,
    ): RecognitionRequest = RecognitionRequest(
        strokes = strokesToInk(strokes),
        languageTag = languageTag,
        preContext = preContext,
        writingAreaWidth = writingAreaWidth,
        writingAreaHeight = writingAreaHeight,
    )
}
