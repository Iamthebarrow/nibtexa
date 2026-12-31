package io.github.iamthebarrow.nibtexa.notebook

import android.app.Activity
import android.app.Instrumentation.ActivityMonitor
import android.app.Instrumentation.ActivityResult
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.iamthebarrow.nibtexa.MainActivity
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.export.BackupCard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/** The reminders about backups (Phase 47): when they show in the library, and what each button does. */
@RunWith(AndroidJUnit4::class)
class BackupReminderTest {
    private val services = TestServicesRule(startInLibrary = true)
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(services).around(composeRule)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun string(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)
    private fun viewModel() = ViewModelProvider(composeRule.activity)[NotebookViewModel::class.java]
    private fun state() = viewModel().state.value
    private fun prefs() = composeRule.activity.getSharedPreferences("notebook", Context.MODE_PRIVATE)
    private fun card() = composeRule.onNodeWithTag(BACKUP_CARD_TAG)

    private fun waitFor(condition: () -> Boolean) = composeRule.waitUntil(20_000) {
        composeRule.waitForIdle()
        runCatching(condition).getOrDefault(false)
    }

    private fun shot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(400)
        val image = instrumentation.uiAutomation.takeScreenshot()
        File(composeRule.activity.getExternalFilesDir("screenshots"), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** What opening the app does, which the tests' services leave out. */
    private fun remind() {
        runBlocking { viewModel().remindAboutBackups() }
        composeRule.waitForIdle()
    }

    /** Adds a booklet and goes back to the library. */
    private fun addBooklet() {
        composeRule.runOnUiThread { viewModel().createBooklet("Signals") }
        waitFor { state().screen == Screen.BOOKLET && state().loaded }
        composeRule.runOnUiThread { viewModel().closeBooklet() }
        waitFor { state().screen == Screen.LIBRARY && state().library.isNotEmpty() }
    }

    private fun backupsOnTablet() = prefs().edit()
        .putString("auto_backup_folder", "content://com.android.externalstorage.documents/tree/primary%3ADocuments")
        .putLong("last_auto_backup", System.currentTimeMillis()).commit()

    /** Answers the system's picker with [uri], or as cancelled, during [action]. Returns how often it was asked. */
    private fun answering(filter: IntentFilter, uri: Uri?, action: () -> Unit): Int {
        val result = ActivityResult(if (uri == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, uri?.let { Intent().setData(it) })
        val monitor = ActivityMonitor(filter, result, true)
        instrumentation.addMonitor(monitor)
        try {
            action()
            composeRule.waitForIdle()
            return monitor.hits
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    private val savePicker get() = IntentFilter(Intent.ACTION_CREATE_DOCUMENT).apply {
        addDataType("application/zip")
        addCategory(Intent.CATEGORY_OPENABLE)
    }

    @Test
    fun turningBackupsOnIsOfferedOverTheLibraryOnly() {
        remind()
        assertNull("nothing to back up", state().backupCard)

        addBooklet()
        remind()
        assertEquals(BackupCard.TURN_ON, state().backupCard)
        card().assertIsDisplayed()
        shot("backup-card-on")

        composeRule.runOnUiThread { viewModel().openBooklet(state().library.first().id) }
        waitFor { state().screen == Screen.BOOKLET && state().loaded }
        card().assertDoesNotExist()
        composeRule.runOnUiThread { viewModel().closeBooklet() }
        waitFor { state().screen == Screen.LIBRARY }
        card().assertIsDisplayed()

        // Going back from the folder picker leaves it.
        val asked = answering(IntentFilter(Intent.ACTION_OPEN_DOCUMENT_TREE), null) { composeRule.onNodeWithText(string(R.string.backup_card_on_go)).performClick() }
        assertEquals(1, asked)
        card().assertIsDisplayed()

        composeRule.onNodeWithText(string(R.string.not_now)).performClick()
        card().assertDoesNotExist()
        remind()
        assertNull(state().backupCard)
        prefs().edit().putLong("backup_reminded", System.currentTimeMillis() - 15L * 24 * 60 * 60 * 1000).commit()
        remind()
        card().assertIsDisplayed()
    }

    @Test
    fun aCopyElsewhereEndsTheReminderAndOneOnTheTabletSaysSo() {
        addBooklet()
        backupsOnTablet()
        remind()
        assertEquals(BackupCard.COPY, state().backupCard)
        shot("backup-card-copy")

        val file = File(composeRule.activity.cacheDir, "copy-test.nibtexa.zip").apply { delete() }
        try {
            assertEquals(1, answering(savePicker, Uri.fromFile(file)) { composeRule.onNodeWithText(string(R.string.backup_card_copy_go)).performClick() })
            waitFor { !state().exporting && state().backupCard == null }
            assertTrue(file.length() > 0)
            assertEquals(0L, state().lastBackupCopy)
            assertTrue(state().message.orEmpty(), state().message.orEmpty().endsWith(string(R.string.backup_copy_on_tablet, "").trim()))
            remind()
            assertNull("asked again only in a month", state().backupCard)

            prefs().edit().remove("backup_copy_reminded").commit()
            remind()
            NotebookViewModel.isOnTablet = { it.scheme != "file" }
            assertEquals(1, answering(savePicker, Uri.fromFile(file)) { composeRule.onNodeWithText(string(R.string.backup_card_copy_go)).performClick() })
            waitFor { !state().exporting && state().lastBackupCopy > 0L }
            card().assertDoesNotExist()
            assertEquals(state().lastBackupCopy, prefs().getLong("last_backup_copy", 0L))
        } finally {
            file.delete()
        }
    }

    @Test
    fun dontRemindMeIsTurnedBackOnInSettings() {
        addBooklet()
        remind()
        composeRule.onNodeWithText(string(R.string.backup_card_never)).performClick()
        card().assertDoesNotExist()
        remind()
        assertNull(state().backupCard)

        composeRule.onNodeWithContentDescription(string(R.string.more)).performClick()
        composeRule.onNodeWithText(string(R.string.settings)).performClick()
        composeRule.onNodeWithText(string(R.string.backup_reminders)).performScrollTo()
        composeRule.onNodeWithText(string(R.string.backup_copy_none)).assertExists()
        shot("backup-settings")
        composeRule.onNodeWithText(string(R.string.backup_reminders)).performClick()
        waitFor { state().backupReminders }
        remind()
        assertEquals(BackupCard.TURN_ON, state().backupCard)
    }
}
