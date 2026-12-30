package io.github.iamthebarrow.nibtexa.storage

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Remembers what was being opened when the app closed (Phase 38), so that a page that crashes the app is not drawn again until the user
 * asks. [begin] notes a page, or the library's page pictures, before it is shown, and [settle] removes the note once it has been on screen
 * for a moment. A note still there at the next start means the app died in between.
 *
 * The notes are small files rather than preferences: written without waiting for the disk, they still outlive the process, and cost
 * nothing noticeable on every page turn. They describe this device's app, not the user's notes, so backups leave them out.
 *
 * @property crashed whether the app's last end, at or after the given time, may have been a crash (see [closedByCrash]).
 */
class CrashGuard(private val folder: File, private val now: () -> Long = System::currentTimeMillis, private val crashed: (since: Long) -> Boolean = { true }) {

    /** What was being opened: page [pageId], number [pageNumber] of booklet [bookletId], or with nulls the library. */
    data class Opening(val bookletId: String?, val pageId: String?, val pageNumber: Int = 0)

    private val opening = File(folder, "opening")
    private val heldFile = File(folder, "held-pages")
    private val plainFile = File(folder, "plain-covers")

    /** Pages that aren't drawn until the user asks. */
    var held: Set<String> = read(heldFile)?.toSet().orEmpty()
        private set

    /** The library shows its booklets without their page pictures. */
    var plainCovers: Boolean = plainFile.exists()
        private set

    fun begin(what: Opening) = write(opening, listOf(now().toString(), what.bookletId.orEmpty(), what.pageId.orEmpty(), what.pageNumber.toString()))

    fun settle() {
        opening.delete()
    }

    /**
     * At the app's start: what the last run was opening when it crashed, which is held back from now on. Null if it closed in any other
     * way. The note is used up.
     */
    fun recover(): Opening? {
        val lines = read(opening) ?: return null
        opening.delete()
        val since = lines.firstOrNull()?.toLongOrNull() ?: return null
        if (lines.size != 4 || !crashed(since)) return null
        val what = Opening(lines[1].ifEmpty { null }, lines[2].ifEmpty { null }, lines[3].toIntOrNull() ?: 0)
        if (what.pageId != null) hold(what.pageId) else showCovers(false)
        return what
    }

    private fun hold(pageId: String) {
        held = held + pageId
        write(heldFile, held.toList())
    }

    /** The user asked for the page after all. */
    fun release(pageId: String) {
        held = held - pageId
        if (held.isEmpty()) heldFile.delete() else write(heldFile, held.toList())
    }

    fun showCovers(show: Boolean) {
        plainCovers = !show
        if (show) plainFile.delete() else write(plainFile, emptyList())
    }

    private fun read(file: File): List<String>? = try {
        if (file.isFile) file.readText().split('\n').let { if (it == listOf("")) emptyList() else it } else null
    } catch (e: IOException) {
        Log.w(TAG, "Could not read $file", e)
        null
    }

    /** Guarding must never be what stops a page from opening, so a failure is only logged. */
    private fun write(file: File, lines: List<String>) {
        try {
            folder.mkdirs()
            file.writeText(lines.joinToString("\n"))
        } catch (e: IOException) {
            Log.w(TAG, "Could not write $file", e)
        }
    }

    companion object {
        private const val TAG = "CrashGuard"

        /** Where the notes are kept. */
        const val DIR = "crash-guard"

        /**
         * Android's own record of how the app last ended (Android 11 and up): a force stop, an update or a changed permission is not a
         * crash. Without a record from [since] on, it may have been one.
         */
        fun closedByCrash(context: Context, since: Long): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
            return try {
                val exits = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, EXITS)
                val last = exits.firstOrNull { it.processName == context.packageName && it.timestamp >= since }
                last == null || mayBeCrash(last.reason)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not read how the app last ended", e)
                true
            }
        }

        /** Running out of memory often shows only as a signal, so everything that isn't known to be harmless counts. */
        fun mayBeCrash(reason: Int): Boolean = reason !in HARMLESS

        private const val EXITS = 5
        private val HARMLESS = setOf(
            ApplicationExitInfo.REASON_PERMISSION_CHANGE, ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED,
            ApplicationExitInfo.REASON_DEPENDENCY_DIED, ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE, ApplicationExitInfo.REASON_PACKAGE_UPDATED,
        )
    }
}
