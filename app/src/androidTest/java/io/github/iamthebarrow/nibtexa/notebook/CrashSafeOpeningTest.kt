package io.github.iamthebarrow.nibtexa.notebook

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.iamthebarrow.nibtexa.MainActivity
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.model.CapturedStroke
import io.github.iamthebarrow.nibtexa.core.model.InkPoint
import io.github.iamthebarrow.nibtexa.core.model.Pen
import io.github.iamthebarrow.nibtexa.core.model.ToolType
import io.github.iamthebarrow.nibtexa.core.model.notebook.Booklet
import io.github.iamthebarrow.nibtexa.core.model.notebook.PageEditor
import io.github.iamthebarrow.nibtexa.core.model.notebook.RegionRole
import io.github.iamthebarrow.nibtexa.ink.InkSurfaceView
import io.github.iamthebarrow.nibtexa.storage.CrashGuard
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Opening after a crash (Phase 38). A crash would end the test run too, so each test leaves the note a crashed app leaves
 * ([CrashGuard.begin] without [CrashGuard.settle]) and starts the app.
 */
@RunWith(AndroidJUnit4::class)
class CrashSafeOpeningTest {
    private val services = TestServicesRule(startInLibrary = true)
    private val composeRule = createEmptyComposeRule()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(services).around(composeRule)

    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun close() {
        scenario?.close()
    }

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun <T> onActivity(read: (MainActivity) -> T): T {
        var result: Result<T>? = null
        scenario!!.onActivity { result = runCatching { read(it) } }
        return result!!.getOrThrow()
    }

    private fun state() = onActivity { ViewModelProvider(it)[NotebookViewModel::class.java].state.value }
    private fun surface() = onActivity { it.window.decorView.findViewWithTag<InkSurfaceView>(InkSurfaceView.TAG) }

    private fun waitFor(timeoutMs: Long = 10_000, condition: () -> Boolean) = composeRule.waitUntil(timeoutMs) {
        composeRule.waitForIdle()
        runCatching(condition).getOrDefault(false)
    }

    /** A booklet of three pages, with ink on the first. */
    private fun booklet(): Booklet = runBlocking {
        val repository = services.freshRepository()
        val b = repository.createBooklet("Signals")
        val editor = PageEditor(b.pages.single())
        editor.addStroke(CapturedStroke(ToolType.STYLUS, 0, listOf(InkPoint(10f, 10f, 0), InkPoint(90f, 90f, 8)), Pen.MATH))
        editor.createRegion(setOf(1), RegionRole.MATH)
        repository.savePage(b.id, 0, editor.page)
        repository.addPage(b.id, 1)
        repository.addPage(b.id, 2)
        repository.loadBooklet(b.id)!!
    }

    private fun startAfterCrash(what: CrashGuard.Opening?) {
        what?.let { services.crashGuard().begin(it) }
        services.install()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { state().libraryLoaded }
    }

    @Test
    fun aPageThatCrashedIsHeldAndTheOthersStillOpen() {
        val b = booklet()
        startAfterCrash(CrashGuard.Opening(b.id, b.pages[0].id, 1))
        waitFor { state().crashNotice != null }
        composeRule.onNodeWithText(string(R.string.crash_page_text, 1, "Signals")).assertIsDisplayed()
        assertNull(state().thumbnails[b.id])

        composeRule.onNodeWithText(string(R.string.crash_page_go)).performClick()
        waitFor { state().screen == Screen.BOOKLET }
        composeRule.onNodeWithTag(HELD_PAGE_TAG).assertIsDisplayed()
        assertNull(surface())

        // Another page works as ever, and is not held once it has settled.
        composeRule.runOnUiThread { onActivity { ViewModelProvider(it)[NotebookViewModel::class.java] } .goToPage(1) }
        waitFor { surface() != null }
        assertTrue(composeRule.onAllNodesWithTag(HELD_PAGE_TAG).fetchSemanticsNodes().isEmpty())
        Thread.sleep(6_000)
        assertNull(services.crashGuard().recover())

        // The page opens when asked for, with its ink.
        composeRule.runOnUiThread { onActivity { ViewModelProvider(it)[NotebookViewModel::class.java] }.goToPage(0) }
        waitFor { state().pageHeld }
        composeRule.onNodeWithText(string(R.string.held_page_open)).performClick()
        waitFor { surface() != null }
        assertEquals(1, state().page.ink.strokes.size)
        assertTrue(services.crashGuard().held.isEmpty())
        // Were it to crash now, it would be held again.
        assertEquals(b.pages[0].id, services.crashGuard().recover()?.pageId)
    }

    @Test
    fun aHeldPageMovesToItsOwnBooklet() {
        val b = booklet()
        startAfterCrash(CrashGuard.Opening(b.id, b.pages[0].id, 1))
        waitFor { state().crashNotice != null }
        composeRule.onNodeWithText(string(R.string.crash_page_go)).performClick()
        waitFor { state().pageHeld }
        composeRule.onNodeWithText(string(R.string.held_page_move)).performClick()
        waitFor { state().library.size == 2 }

        assertEquals(2, state().pageCount)
        waitFor { surface() != null }
        val stored = runBlocking { services.freshRepository().let { r -> r.library().map { r.loadBooklet(it.id)!! } } }
        assertEquals(b.pages.drop(1).map { it.id }, stored.single { it.id == b.id }.pages.map { it.id })
        val moved = stored.single { it.id != b.id }
        assertEquals(string(R.string.held_page_booklet, "Signals", 1), moved.title)
        assertEquals(b.pages[0], moved.pages.single())
        assertEquals(setOf(b.pages[0].id), services.crashGuard().held)
    }

    @Test
    fun aLibraryThatCrashedOpensWithoutPicturesUntilAskedFor() {
        val b = booklet()
        startAfterCrash(CrashGuard.Opening(null, null))
        composeRule.onNodeWithText(string(R.string.crash_library_text)).assertIsDisplayed()
        assertTrue(state().thumbnails.isEmpty())
        composeRule.onNodeWithText(string(R.string.crash_library_show)).performClick()
        waitFor { state().thumbnails[b.id] != null }
        assertTrue(!services.crashGuard().plainCovers)
    }

    @Test
    fun aBookletThatCannotBeReadLeavesTheLibraryWorking() {
        val bad = booklet()
        val good = runBlocking { services.freshRepository().createBooklet("Control") }
        services.database.openHelper.writableDatabase.execSQL("UPDATE region SET role = 'NONSENSE'")
        startAfterCrash(null)
        assertNull(state().crashNotice)
        assertNull(state().thumbnails[bad.id])
        assertNotNull(state().thumbnails[good.id])

        composeRule.onNode(hasContentDescription("Signals", substring = true) and hasContentDescription("page", substring = true)).performClick()
        waitFor { state().message == string(R.string.booklet_unreadable) }
        assertEquals(Screen.LIBRARY, state().screen)
    }
}
