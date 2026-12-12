package com.xnotes.platform

import java.io.File

/**
 * The PDF a note was exported to for one print session, and the moment it may be dropped: the
 * framework has finished with the job ([release]) and no copy is still reading it ([endWrite]),
 * whichever of the two comes last. Cancelling a print usually arrives while the spooler is still
 * mid-file, and deleting the file under an open stream leaves a job that never finishes — so both
 * halves are counted rather than assumed to arrive in order.
 */
class PrintTempFile(val file: File) {

    private val lock = Any()
    private var copying = 0
    private var released = false

    /**
     * Starts one copy of [file] out of it, or answers false when the session is already over and
     * the file is gone: the copy must not begin.
     */
    fun beginWrite(): Boolean = synchronized(lock) {
        if (released) return@synchronized false
        copying++
        true
    }

    /** Ends a copy begun by [beginWrite], dropping [file] if the session has finished in the meantime. */
    fun endWrite() {
        synchronized(lock) {
            if (copying == 0) return
            copying--
            if (copying == 0 && released) file.delete()
        }
    }

    /** The framework is done with the job; [file] goes as soon as no copy is still reading it. */
    fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            if (copying == 0) file.delete()
        }
    }
}
