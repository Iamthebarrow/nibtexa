package io.github.iamthebarrow.nibtexa.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate

class AutoBackupsTest {
    private class Memory(names: List<String> = emptyList()) : BackupFolder {
        val files = names.associateWithTo(sortedMapOf()) { "old" }

        override fun names() = files.keys.toList()

        override fun create(name: String): OutputStream = object : ByteArrayOutputStream() {
            override fun close() {
                files[name] = toString()
            }
        }.also { files[name] = "" }

        override fun delete(name: String) {
            files.remove(name)
        }
    }

    private val today = LocalDate.of(2026, 10, 31)
    private fun name(day: String) = "${AutoBackups.PREFIX}$day.nibtexa.zip"

    @Test
    fun itWritesTodaysAndKeepsTheThreeNewest() {
        val folder = Memory(listOf(name("2026-10-20"), name("2026-10-25"), name("2026-10-30"), "my own file.zip"))
        val written = AutoBackups.run(folder, today) { it.write("new".toByteArray()) }
        assertEquals(name("2026-10-31"), written)
        assertEquals("new", folder.files[written])
        assertEquals(setOf(name("2026-10-25"), name("2026-10-30"), name("2026-10-31"), "my own file.zip"), folder.files.keys)
    }

    @Test
    fun aSecondOneInADayReplacesTheFirst() {
        val folder = Memory(listOf(name("2026-10-31")))
        AutoBackups.run(folder, today) { it.write("again".toByteArray()) }
        assertEquals("again", folder.files[name("2026-10-31")])
        assertEquals(1, folder.files.size)
    }

    @Test
    fun aFailedBackupLeavesNoPartFileAndTheOlderOnes() {
        val folder = Memory(listOf(name("2026-10-30")))
        assertThrows(IOException::class.java) { AutoBackups.run(folder, today) { throw IOException("disk full") } }
        assertEquals(setOf(name("2026-10-30")), folder.files.keys)
    }

    @Test
    fun aPartialOneNeverPushesOutTheCompleteOnes() {
        val folder = Memory(listOf(name("2026-10-20"), name("2026-10-21"), name("2026-10-22")))
        val complete = folder.files.keys.toSet()
        (23..30).forEach { day -> AutoBackups.run(folder, LocalDate.of(2026, 10, day), complete = false) { it.write("part".toByteArray()) } }
        val partial = listOf("28", "29", "30").map { name("2026-10-$it-partial") }
        assertEquals(complete + partial, folder.files.keys)

        // Complete ones again: the partial ones go in their turn, and three are left.
        (0L..2L).forEach { later -> AutoBackups.run(folder, today.plusDays(later)) { it.write("new".toByteArray()) } }
        assertEquals(setOf(name("2026-10-31"), name("2026-11-01"), name("2026-11-02")), folder.files.keys)
    }

    @Test
    fun aPartialOneLeavesTheSameDaysCompleteOne() {
        val folder = Memory(listOf(name("2026-10-31")))
        AutoBackups.run(folder, today, complete = false) { it.write("part".toByteArray()) }
        assertEquals("old", folder.files[name("2026-10-31")])
        assertEquals("part", folder.files[name("2026-10-31-partial")])
    }

    @Test
    fun itIsDueOnceADay() {
        val hour = 60L * 60 * 1000
        assertTrue(AutoBackups.isDue(1000 * hour, 0))
        assertTrue(AutoBackups.isDue(1000 * hour, 976 * hour))
        assertFalse(AutoBackups.isDue(1000 * hour, 990 * hour))
    }
}
