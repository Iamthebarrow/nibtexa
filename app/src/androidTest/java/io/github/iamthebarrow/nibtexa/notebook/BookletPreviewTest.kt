package io.github.iamthebarrow.nibtexa.notebook

import android.app.UiAutomation
import android.graphics.Bitmap
import android.provider.Settings
import android.view.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.iamthebarrow.nibtexa.MainActivity
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.model.CapturedStroke
import io.github.iamthebarrow.nibtexa.core.model.InkPoint
import io.github.iamthebarrow.nibtexa.core.model.Pen
import io.github.iamthebarrow.nibtexa.core.model.ToolType
import io.github.iamthebarrow.nibtexa.core.model.notebook.Page
import io.github.iamthebarrow.nibtexa.core.model.notebook.PageEditor
import io.github.iamthebarrow.nibtexa.storage.CrashGuard
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/** Press and hold a booklet in the library (Phase 40): its pages as a slide show, with its options. Screenshots are kept. */
@RunWith(AndroidJUnit4::class)
class BookletPreviewTest {
    private val services = TestServicesRule(startInLibrary = true)
    private val composeRule = createEmptyComposeRule()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(services).around(composeRule)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private var scenario: ActivityScenario<MainActivity>? = null
    private var rotated = false

    @After
    fun close() {
        scenario?.close()
        if (rotated) instrumentation.uiAutomation.run { setRotation(UiAutomation.ROTATION_FREEZE_0); setRotation(UiAutomation.ROTATION_UNFREEZE) }
    }

    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun <T> onViewModel(use: (NotebookViewModel) -> T): T {
        var result: Result<T>? = null
        scenario!!.onActivity { result = runCatching { use(ViewModelProvider(it)[NotebookViewModel::class.java]) } }
        return result!!.getOrThrow()
    }

    private fun state() = onViewModel { it.state.value }

    private fun waitFor(timeoutMs: Long = 15_000, condition: () -> Boolean) = composeRule.waitUntil(timeoutMs) {
        composeRule.waitForIdle()
        runCatching(condition).getOrDefault(false)
    }

    private fun screenshot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(700)
        val shot = instrumentation.uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir("screenshots"), name).outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Three pages: typed words and maths, ink, and nothing. */
    private fun signals(): Pair<String, List<String>> = runBlocking {
        val repository = services.freshRepository()
        val typed = io.github.iamthebarrow.nibtexa.core.export.LatexImporter.import("\\section{Transforms}\nThe output is \$y(t)\$ for any input.\n\\[H(s)=\\frac{1}{s+1}\\]\n") { "typed" }.pages.first()
        val created = repository.importBooklet("Signals", null, listOf(typed, Page("two"), Page("three")), cover = 2)
        val editor = PageEditor(created.pages[1])
        editor.addStroke(CapturedStroke(ToolType.STYLUS, 0, (0..40).map { InkPoint(150f + it * 20f, 400f + 150f * kotlin.math.sin(it / 4f), it * 8L) }, Pen.DRAWING))
        repository.savePage(created.id, 1, editor.page)
        repository.createBooklet("Single")
        created.id to created.pages.map { it.id }
    }

    private fun start() {
        services.install()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { state().libraryLoaded }
    }

    private fun hold(title: String) {
        composeRule.onNode(hasContentDescription("$title,", substring = true)).performTouchInput { longClick() }
        composeRule.onNodeWithTag(BOOKLET_PREVIEW_TAG).assertIsDisplayed()
        waitFor { state().peek?.slide != null }
    }

    /** Pages turned by hand only, so that a test isn't in a race with the slide show. */
    private fun stopSlideShow() {
        composeRule.onNodeWithContentDescription(string(R.string.preview_pause)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.preview_play)).assertIsDisplayed()
    }

    private fun animationsOn() = assumeTrue("Animations are off on this device", Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f)

    @Test
    fun thePagesGoRoundByThemselvesUntilOneIsSwiped() {
        animationsOn()
        signals()
        start()
        hold("Signals")
        val seen = mutableListOf(0)
        waitFor(30_000) {
            state().peek!!.slide!!.index.let { if (it != seen.last()) seen += it }
            seen.size >= 4
        }
        assertEquals(listOf(0, 1, 2, 0), seen.take(4))

        val before = state().peek!!.index
        composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).performTouchInput { swipeLeft() }
        composeRule.onNodeWithContentDescription(string(R.string.preview_play)).assertIsDisplayed()
        val after = state().peek!!.index
        assertEquals((before + 1) % 3, after)
        Thread.sleep(3_000)
        assertEquals(after, state().peek!!.index)
        composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).performTouchInput { swipeRight() }
        waitFor { state().peek!!.slide!!.index == before }
    }

    @Test
    fun optionsAreBesideThePageWhenWideAndBelowItWhenTall() {
        signals()
        start()
        hold("Signals")
        runCatching { stopSlideShow() }
        onViewModel { it.turnPeek(-it.state.value.peek!!.index) }
        waitFor { state().peek!!.slide!!.index == 0 }
        Thread.sleep(2_500) // the maths is typeset
        fun beside(): Boolean {
            val page = composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).getUnclippedBoundsInRoot()
            val rename = composeRule.onNodeWithText(string(R.string.rename_booklet)).getUnclippedBoundsInRoot()
            composeRule.onNodeWithText(string(R.string.delete)).assertIsDisplayed()
            assertTrue("$rename overlaps $page", rename.left >= page.right || rename.top >= page.bottom)
            return rename.left >= page.right
        }
        fun wide() = context.resources.configuration.let { it.screenWidthDp > it.screenHeightDp }
        val first = wide()
        assertEquals(first, beside())
        screenshot(if (first) "preview-wide.png" else "preview-tall.png")

        rotated = true
        val turned = if (instrumentation.uiAutomation.run { setRotation(UiAutomation.ROTATION_FREEZE_90) }) !first else return
        waitFor { onActivityConfig() == turned }
        // The preview is still there, on the same page.
        waitFor { composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).assertIsDisplayed(); true }
        assertEquals(0, state().peek!!.index)
        assertEquals(turned, beside())
        screenshot(if (turned) "preview-wide.png" else "preview-tall.png")
    }

    private fun onActivityConfig(): Boolean {
        var wide = false
        scenario!!.onActivity { a -> wide = a.resources.configuration.let { it.screenWidthDp > it.screenHeightDp } }
        return wide
    }

    @Test
    fun aTapOpensTheBookletAtThatPageAndOpenAsUsual() {
        val (id, pages) = signals()
        start()
        hold("Signals")
        runCatching { stopSlideShow() }
        onViewModel { it.turnPeek(1 - it.state.value.peek!!.index) }
        waitFor { state().peek!!.slide!!.pageId == pages[1] }
        composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).performClick()
        waitFor { state().screen == Screen.BOOKLET }
        assertEquals(id, state().bookletId)
        assertEquals(1, state().pageIndex)
        assertNull(state().peek)
        onViewModel { it.closeBooklet() }
        waitFor { state().screen == Screen.LIBRARY }

        // One page: nothing to play, and Back only closes the preview.
        hold("Single")
        composeRule.onNodeWithText(string(R.string.page_position, 1, 1)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.preview_pause)).assertDoesNotExist()
        Espresso.pressBack()
        waitFor { state().peek == null }
        assertEquals(Screen.LIBRARY, state().screen)
        hold("Single")
        composeRule.onNodeWithText(string(R.string.preview_open)).performClick()
        waitFor { state().screen == Screen.BOOKLET && state().bookletTitle == "Single" }
    }

    @Test
    fun aHeldOrUnreadablePageIsNotDrawnAndEachPageHasItsCrashNote() {
        val (id, pages) = signals()
        services.crashGuard().begin(CrashGuard.Opening(id, pages[1], 2))
        services.crashGuard().recover()
        services.database.openHelper.writableDatabase.execSQL("INSERT INTO stroke (pageId, id, tool, pen, startTimeMillis, points, kind) VALUES ('${pages[2]}', 1, 'STYLUS', 'MATH', 0, 'not ink', 'GEL')")
        start()
        hold("Signals")
        runCatching { stopSlideShow() }
        fun turnTo(index: Int) {
            onViewModel { it.turnPeek(index - it.state.value.peek!!.index) }
            waitFor { state().peek!!.slide!!.index == index }
        }
        turnTo(1)
        composeRule.onNodeWithText(string(R.string.preview_held)).assertIsDisplayed()
        assertNull(services.crashGuard().recover())
        turnTo(2)
        composeRule.onNodeWithText(string(R.string.preview_unreadable)).assertIsDisplayed()
        turnTo(0)
        assertEquals(CrashGuard.Opening(id, pages[0], 1), services.crashGuard().recover())
        turnTo(1)
        turnTo(0)
        onViewModel { it.dismissPeek() }
        assertNull(services.crashGuard().recover())
    }

    /** Android may close the app at any time behind others, which must not look like a crash of the page showing. */
    @Test
    fun theSlideShowStopsWhileTheAppIsBehindOthers() {
        animationsOn()
        signals()
        start()
        hold("Signals")
        scenario!!.moveToState(Lifecycle.State.CREATED)
        val index = state().peek!!.index
        Thread.sleep(5_500)
        assertEquals(index, state().peek!!.index)
        assertNull(services.crashGuard().recover())
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        waitFor { state().peek!!.index != index }
    }

    /** Opens the Trash with "Signals" in it, deleted from a folder. */
    private fun trashed(id: String): String {
        val folder = runBlocking {
            services.freshRepository().run {
                val folder = createFolder("Autumn", 1)
                moveToFolder(id, folder)
                moveToTrash(id)
                folder
            }
        }
        start()
        onViewModel { it.openTrash() }
        waitFor { state().trashCovers.containsKey(id) }
        return folder
    }

    /** Phase 45: the same for a booklet in the Trash, which can be looked at but not opened. */
    @Test
    fun aDeletedBookletIsPreviewedWithRestoreAndDeleteBesideOrBelow() {
        val (id, _) = signals()
        val folder = trashed(id)
        screenshot("trash-covers.png")
        hold("Signals")
        runCatching { stopSlideShow() }
        composeRule.onNodeWithText(string(R.string.preview_open)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.rename_booklet)).assertDoesNotExist()
        onViewModel { it.turnPeek(-it.state.value.peek!!.index) }
        waitFor { state().peek!!.slide!!.index == 0 }
        Thread.sleep(2_500) // the maths is typeset

        // A tap on the page only starts or stops the slide show.
        composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.preview_pause)).assertIsDisplayed()
        composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.preview_play)).assertIsDisplayed()
        assertEquals(Screen.TRASH, state().screen)

        fun beside(): Boolean {
            val page = composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).getUnclippedBoundsInRoot()
            return listOf(R.string.trash_restore, R.string.trash_delete_for_good).map {
                composeRule.onNodeWithText(string(it)).assertIsDisplayed()
                val option = composeRule.onNodeWithText(string(it)).getUnclippedBoundsInRoot()
                assertTrue("$option overlaps $page", option.left >= page.right || option.top >= page.bottom)
                option.left >= page.right
            }.distinct().single()
        }
        val first = onActivityConfig()
        assertEquals(first, beside())
        screenshot(if (first) "trash-preview-wide.png" else "trash-preview-tall.png")
        rotated = true
        if (instrumentation.uiAutomation.run { setRotation(UiAutomation.ROTATION_FREEZE_90) }) {
            waitFor { onActivityConfig() == !first }
            waitFor { composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).assertIsDisplayed(); true }
            assertEquals(!first, beside())
            screenshot(if (!first) "trash-preview-wide.png" else "trash-preview-tall.png")
        }

        // Back closes only the preview. Restoring puts the booklet in its folder again.
        Espresso.pressBack()
        waitFor { state().peek == null }
        assertEquals(Screen.TRASH, state().screen)
        hold("Signals")
        composeRule.onNodeWithText(string(R.string.trash_restore)).performClick()
        waitFor { state().trash.isEmpty() && state().library.any { it.id == id } }
        assertNull(state().peek)
        assertEquals(folder, state().library.single { it.id == id }.folderId)
        onViewModel { it.closeTrash() }
        assertTrue(state().trashCovers.isEmpty())
    }

    @Test
    fun aHeldPageInTheTrashIsNotDrawnAndASinglePageStaysOnATap() {
        val (id, pages) = signals()
        services.crashGuard().begin(CrashGuard.Opening(id, pages[0], 1))
        services.crashGuard().recover()
        val single = runBlocking { services.freshRepository().run { library().single { it.title == "Single" }.id.also { moveToTrash(it); moveToTrash(id) } } }
        start()
        onViewModel { it.openTrash() }
        waitFor { state().trashCovers.keys == setOf(single) }
        hold("Signals")
        runCatching { stopSlideShow() }
        onViewModel { it.turnPeek(-it.state.value.peek!!.index) }
        waitFor { state().peek!!.slide!!.index == 0 }
        composeRule.onNodeWithText(string(R.string.preview_held_trash)).assertIsDisplayed()
        Espresso.pressBack()
        waitFor { state().peek == null }

        hold("Single")
        composeRule.onNodeWithTag(BOOKLET_PREVIEW_PAGE_TAG).performClick()
        Thread.sleep(300)
        composeRule.onNodeWithTag(BOOKLET_PREVIEW_TAG).assertIsDisplayed()
        assertEquals(Screen.TRASH, state().screen)
    }

    @Test
    fun theHeaderButtonsAreAllOnTheScreen() {
        signals()
        start()
        val width = composeRule.onNodeWithTag(LIBRARY_TAG).getUnclippedBoundsInRoot().right
        val more = composeRule.onNodeWithContentDescription(string(R.string.more))
        more.assertIsDisplayed()
        assertTrue(more.getUnclippedBoundsInRoot().right <= width)
        val new = composeRule.onNode(androidx.compose.ui.test.hasText(string(R.string.new_booklet_button)).or(hasContentDescription(string(R.string.new_booklet_button))))
        new.assertIsDisplayed()
        assertTrue(new.getUnclippedBoundsInRoot().let { it.right <= width && it.right - it.left >= androidx.compose.ui.unit.Dp(48f) })
        screenshot("header.png")
    }
}
