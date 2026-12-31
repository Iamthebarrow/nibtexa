package io.github.iamthebarrow.nibtexa.export

import android.net.Uri
import android.provider.DocumentsContract

/** What the library reminds about (Phase 47): no automatic backups, or backups that would be lost with the tablet. */
enum class BackupCard { TURN_ON, COPY }

/** When a reminder about backups is due (Phase 47). Times are in milliseconds, and 0 is never. */
object BackupReminders {
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000
    const val TURN_ON_MILLIS = 14 * DAY_MILLIS
    const val COPY_MILLIS = 30 * DAY_MILLIS

    /** What is known about the backups when the app opens. */
    data class Facts(
        /** When the newest change to a booklet was made; null with no booklets. */
        val lastChange: Long?,
        /** Automatic backups are on. */
        val automatic: Boolean,
        /** Their folder is on the tablet itself. */
        val folderOnTablet: Boolean = false,
        val lastAutomatic: Long = 0L,
        /** The last backup saved by hand, anywhere. */
        val lastSaved: Long = 0L,
        /** The last backup of the whole library saved off the tablet by hand. */
        val lastCopy: Long = 0L,
        /** When each card was last put off. */
        val turnOnPutOff: Long = 0L,
        val copyPutOff: Long = 0L,
    )

    fun due(now: Long, facts: Facts): BackupCard? = when {
        facts.lastChange == null -> null
        !facts.automatic -> BackupCard.TURN_ON.takeIf { now - maxOf(facts.lastSaved, facts.turnOnPutOff) >= TURN_ON_MILLIS }
        !facts.folderOnTablet || facts.lastAutomatic == 0L || facts.lastChange <= facts.lastCopy -> null
        else -> BackupCard.COPY.takeIf { now - maxOf(facts.lastCopy, facts.copyPutOff) >= COPY_MILLIS }
    }

    /** Whether [uri], from the system's file or folder picker, is on the tablet itself. */
    fun isOnTablet(uri: Uri): Boolean {
        if (uri.scheme == "file") return true
        val id = runCatching { if (DocumentsContract.isTreeUri(uri)) DocumentsContract.getTreeDocumentId(uri) else DocumentsContract.getDocumentId(uri) }.getOrNull()
        return isOnTablet(uri.authority, id)
    }

    /** By who provides it. A memory card or USB drive can be taken out, so it isn't the tablet; nor is a cloud app. */
    internal fun isOnTablet(authority: String?, documentId: String?): Boolean = when (authority) {
        STORAGE -> documentId == null || documentId.substringBefore(':') in OWN_STORAGE
        DOWNLOADS, MEDIA -> true
        else -> false
    }

    private const val STORAGE = "com.android.externalstorage.documents"
    private const val DOWNLOADS = "com.android.providers.downloads.documents"
    private const val MEDIA = "com.android.providers.media.documents"
    private val OWN_STORAGE = setOf("primary", "home")
}
