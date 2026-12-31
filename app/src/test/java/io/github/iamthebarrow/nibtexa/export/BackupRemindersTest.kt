package io.github.iamthebarrow.nibtexa.export

import io.github.iamthebarrow.nibtexa.export.BackupReminders.Facts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRemindersTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 20_000 * day
    private fun ago(days: Int) = now - days * day
    private fun due(facts: Facts) = BackupReminders.due(now, facts)

    @Test
    fun withNoBookletsThereIsNothingToRemindAbout() {
        assertNull(due(Facts(lastChange = null, automatic = false)))
        assertNull(due(Facts(lastChange = null, automatic = true, folderOnTablet = true, lastAutomatic = ago(1))))
    }

    @Test
    fun turningBackupsOnIsAskedAgainAfterTwoWeeks() {
        val off = Facts(lastChange = ago(1), automatic = false)
        assertEquals(BackupCard.TURN_ON, due(off))
        assertNull(due(off.copy(turnOnPutOff = ago(13))))
        assertEquals(BackupCard.TURN_ON, due(off.copy(turnOnPutOff = ago(14))))
        assertNull("one was just saved by hand", due(off.copy(lastSaved = ago(3), turnOnPutOff = ago(40))))
    }

    @Test
    fun aCopyIsAskedForOnlyWhenBackupsAreOnTheTabletAndNotesChanged() {
        val here = Facts(lastChange = ago(1), automatic = true, folderOnTablet = true, lastAutomatic = ago(0))
        assertEquals(BackupCard.COPY, due(here))
        assertNull("the folder is elsewhere", due(here.copy(folderOnTablet = false)))
        assertNull("no backup has been made", due(here.copy(lastAutomatic = 0L)))
        assertNull(due(here.copy(copyPutOff = ago(29))))
        assertEquals(BackupCard.COPY, due(here.copy(copyPutOff = ago(30))))
        assertNull(due(here.copy(lastCopy = ago(29))))
        assertEquals(BackupCard.COPY, due(here.copy(lastCopy = ago(30))))
        assertNull("nothing changed since the copy", due(here.copy(lastChange = ago(50), lastCopy = ago(45))))
        assertEquals("the other card's Not now is its own", BackupCard.COPY, due(here.copy(turnOnPutOff = ago(1))))
    }

    @Test
    fun whatIsOnTheTabletIsToldByWhoProvidesIt() {
        val storage = "com.android.externalstorage.documents"
        assertTrue(BackupReminders.isOnTablet(storage, "primary:Documents/Notes"))
        assertTrue(BackupReminders.isOnTablet(storage, "home:"))
        assertTrue(BackupReminders.isOnTablet("com.android.providers.downloads.documents", "msf:42"))
        assertFalse("a memory card or USB drive", BackupReminders.isOnTablet(storage, "1A2B-3C4D:Notes"))
        assertFalse(BackupReminders.isOnTablet("com.google.android.apps.docs.storage", "acc=1;doc=2"))
    }
}
