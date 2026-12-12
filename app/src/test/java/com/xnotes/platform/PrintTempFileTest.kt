package com.xnotes.platform

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** When the PDF a note was exported to for a print job may be dropped. */
class PrintTempFileTest {

    private fun exported(): File =
        File.createTempFile("print", ".pdf").apply { deleteOnExit(); writeText("pdf bytes") }

    @Test
    fun theFileGoesWhenTheSessionEndsWithNoCopyReadingIt() {
        val file = exported()

        PrintTempFile(file).release()

        assertFalse(file.exists())
    }

    @Test
    fun aCopyStillRunningKeepsTheFileUntilItEnds() {
        val file = exported()
        val temp = PrintTempFile(file)

        assertTrue(temp.beginWrite())
        temp.release() // the job is cancelled while the spooler is mid-file
        assertTrue(file.exists()) // deleting it now would break the copy

        temp.endWrite()
        assertFalse(file.exists())
    }

    @Test
    fun theFileGoesWhenTheLastOfTwoCopiesEnds() {
        val file = exported()
        val temp = PrintTempFile(file)

        assertTrue(temp.beginWrite())
        assertTrue(temp.beginWrite())
        temp.release()
        temp.endWrite()
        assertTrue(file.exists())

        temp.endWrite()
        assertFalse(file.exists())
    }

    @Test
    fun aWriteDoesNotBeginOnceTheSessionIsOver() {
        val file = exported()
        val temp = PrintTempFile(file)
        temp.release()

        assertFalse(temp.beginWrite())
        assertFalse(file.exists())
    }

    @Test
    fun aCopyThatNeverBeganDropsNothing() {
        val file = exported()
        val temp = PrintTempFile(file)

        temp.endWrite()

        assertTrue(file.exists())
    }

    @Test
    fun aSessionThatEndsTwiceIsHarmless() {
        val file = exported()
        val temp = PrintTempFile(file)

        temp.release()
        temp.release()

        assertFalse(file.exists())
        assertFalse(temp.beginWrite())
    }
}
