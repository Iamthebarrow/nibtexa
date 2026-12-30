package io.github.iamthebarrow.nibtexa.storage

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CrashGuardTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** What a new process sees. */
    private fun guard(crashed: (Long) -> Boolean = { true }) = CrashGuard(File(temp.root, "guard"), now = { 500L }, crashed = crashed)

    private val page = CrashGuard.Opening("b-1", "p-1", 3)

    @Test
    fun aPageLeftOpeningIsHeldUntilReleased() {
        guard().begin(page)

        val next = guard()
        assertEquals(page, next.recover())
        assertEquals(setOf("p-1"), next.held)
        assertFalse(next.plainCovers)

        // Said once, but held for every start after that.
        assertNull(guard().recover())
        assertEquals(setOf("p-1"), guard().held)
        guard().release("p-1")
        assertTrue(guard().held.isEmpty())
    }

    @Test
    fun aSettledPageIsNotHeld() {
        guard().apply { begin(page); settle() }
        assertNull(guard().recover())
        assertTrue(guard().held.isEmpty())
    }

    @Test
    fun onlyTheLatestOpeningCounts() {
        guard().apply { begin(page); begin(CrashGuard.Opening("b-1", "p-2", 4)) }
        assertEquals("p-2", guard().recover()?.pageId)
        assertEquals(setOf("p-2"), guard().held)
    }

    @Test
    fun severalPagesCanBeHeld() {
        guard().begin(page)
        guard().recover()
        guard().begin(CrashGuard.Opening("b-2", "p-2", 1))
        guard().recover()
        assertEquals(setOf("p-1", "p-2"), guard().held)
        guard().release("p-1")
        assertEquals(setOf("p-2"), guard().held)
    }

    @Test
    fun theLibraryLosesItsPicturesUntilAskedFor() {
        guard().begin(CrashGuard.Opening(null, null))
        assertEquals(CrashGuard.Opening(null, null), guard().recover())
        assertTrue(guard().plainCovers)
        assertTrue(guard().held.isEmpty())
        guard().showCovers(true)
        assertFalse(guard().plainCovers)
    }

    @Test
    fun anotherKindOfEndIsNotACrash() {
        var asked = 0L
        guard().begin(page)
        assertNull(guard { since -> asked = since; false }.recover())
        assertEquals(500L, asked)
        assertTrue(guard().held.isEmpty())
        assertNull(guard().recover()) // used up
    }

    @Test
    fun aDamagedNoteIsIgnored() {
        File(temp.root, "guard").mkdirs()
        for (text in listOf("", "nonsense", "12\nb-1")) {
            File(temp.root, "guard/opening").writeText(text)
            assertNull(guard().recover())
        }
        assertTrue(guard().held.isEmpty())
        assertFalse(guard().plainCovers)
    }

    @Test
    fun forceStopsAndUpdatesAreHarmless() {
        listOf(ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED, ApplicationExitInfo.REASON_PACKAGE_UPDATED)
            .forEach { assertFalse("$it", CrashGuard.mayBeCrash(it)) }
        listOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_SIGNALED)
            .forEach { assertTrue("$it", CrashGuard.mayBeCrash(it)) }
    }
}
