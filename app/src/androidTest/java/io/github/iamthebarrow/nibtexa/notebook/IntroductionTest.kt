package io.github.iamthebarrow.nibtexa.notebook

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.iamthebarrow.nibtexa.MainActivity
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.export.GraphPlot
import io.github.iamthebarrow.nibtexa.core.model.notebook.PageFit
import io.github.iamthebarrow.nibtexa.core.model.notebook.PageMargin
import io.github.iamthebarrow.nibtexa.core.model.notebook.Paper
import io.github.iamthebarrow.nibtexa.core.model.notebook.RegionRole
import io.github.iamthebarrow.nibtexa.core.model.notebook.Sheet
import io.github.iamthebarrow.nibtexa.core.model.notebook.writingArea
import io.github.iamthebarrow.nibtexa.ink.TYPED_TEXT_HEIGHT
import io.github.iamthebarrow.nibtexa.recognition.ModelDownloader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/** The first-run introduction, the sample booklet and the tips (Phase 42). */
@RunWith(AndroidJUnit4::class)
class IntroductionTest {
    private val services = TestServicesRule(startInLibrary = true, introduce = true)
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(services).around(composeRule)

    private fun viewModel() = ViewModelProvider(composeRule.activity)[NotebookViewModel::class.java]
    private fun state() = viewModel().state.value
    private fun string(id: Int) = composeRule.activity.getString(id)
    private fun prefs() = composeRule.activity.getSharedPreferences("notebook", Context.MODE_PRIVATE)

    private fun waitFor(timeoutMs: Long = 15_000, condition: () -> Boolean) = composeRule.waitUntil(timeoutMs) {
        composeRule.waitForIdle()
        runCatching(condition).getOrDefault(false)
    }

    private fun shot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(400)
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(composeRule.activity.getExternalFilesDir("screenshots"), "intro-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Waits, moving the test's own clock on too: typesetting an equation includes a delay, which that clock times. */
    private fun settle(ms: Long) = repeat((ms / 250).toInt()) {
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.waitForIdle()
        Thread.sleep(250)
    }

    private fun tap(text: Int) = composeRule.onNodeWithText(string(text)).performClick()
    private fun tipShown() = composeRule.onAllNodesWithTag(TIP_TAG).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aNewUserIsShownRoundAndGetsTheSampleBooklet() {
        waitFor { state().introduction == Introduction.SHOWN }
        composeRule.onNodeWithTag(INTRODUCTION_TAG).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.intro_write_title)).assertIsDisplayed()
        Thread.sleep(3_000) // the ink writes itself
        shot("1-write")
        tap(R.string.intro_next)
        composeRule.onNodeWithText(string(R.string.intro_check_title)).assertIsDisplayed()
        Thread.sleep(1_200)
        shot("2-check")
        tap(R.string.intro_next)
        composeRule.onNodeWithText(string(R.string.intro_export_title)).assertIsDisplayed()
        shot("3-export")
        tap(R.string.intro_next)
        // The math model is here already, so there is nothing to ask.
        composeRule.onNodeWithText(string(R.string.intro_model_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.model_download_installed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.model_download_go)).assertDoesNotExist()
        tap(R.string.intro_next)
        composeRule.onNodeWithTag(SET_UP_TAG).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.author_name_menu)).performScrollTo().assertIsDisplayed()
        shot("4-setup")
        // Nothing left to skip, so the last page has only its own button.
        composeRule.onNodeWithText(string(R.string.intro_skip)).assertDoesNotExist()

        tap(R.string.intro_start)
        waitFor { state().introduction == Introduction.NONE && state().library.size == 1 }
        assertEquals(string(R.string.sample_title), state().library.single().title)
        assertTrue(prefs().getBoolean("introduced", false))
        // Backups were on that page, so the reminder about them waits.
        assertTrue(prefs().getLong("backup_reminded", 0L) > 0L)

        // One tip in the library, gone once its advice is taken.
        waitFor { tipShown() }
        composeRule.onNodeWithText(string(R.string.tip_hold_title)).assertIsDisplayed()
        shot("5-library")
        composeRule.onNode(hasContentDescription(string(R.string.sample_title), substring = true) and hasContentDescription("page", substring = true)).performTouchInput { longClick() }
        waitFor { state().peek != null }
        assertFalse(Tip.HOLD in state().tips)
        composeRule.runOnUiThread { viewModel().dismissPeek() }

        // Another in the booklet, gone once a pen is chosen, and not back after that.
        val id = state().library.single().id
        composeRule.runOnUiThread { viewModel().openBooklet(id) }
        waitFor { state().screen == Screen.BOOKLET && state().loaded && tipShown() }
        composeRule.onNodeWithText(string(R.string.tip_pens_title)).assertIsDisplayed()
        settle(6_000) // the equations are drawn
        shot("6-sample")
        composeRule.runOnUiThread { viewModel().setTool(Tool.TEXT_PEN) }
        waitFor { !tipShown() }
        assertEquals(setOf(Tip.RESULT.name), prefs().getStringSet("tips_left", null))
        composeRule.runOnUiThread { viewModel().goToPage(1) }
        settle(1_500)
        shot("7-sample-2")
    }

    @Test
    fun skippingStillAddsTheSampleBooklet() {
        waitFor { state().introduction == Introduction.SHOWN }
        tap(R.string.intro_skip)
        waitFor { state().introduction == Introduction.NONE && state().library.size == 1 }
        assertTrue(prefs().getBoolean("introduced", false))
        assertEquals(Tip.entries.toSet(), state().tips)
        composeRule.onNodeWithText(string(R.string.tip_done)).performClick()
        waitFor { !tipShown() }
    }

    @Test
    fun theHandwritingLanguageAndTheSampleAreOnlyFetchedIfWanted() {
        services.pack.downloaded = false
        restart()
        waitFor { state().introduction == Introduction.SHOWN && state().handwritingReady == false }
        assertEquals("nothing is downloaded before it is asked about", 0, services.pack.downloads)
        repeat(4) { tap(R.string.intro_next); composeRule.waitForIdle() }
        composeRule.onNodeWithText(string(R.string.handwriting_ready_title)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.intro_sample)).performScrollTo().performClick()
        tap(R.string.intro_start)
        waitFor { state().introduction == Introduction.NONE }
        Thread.sleep(500)
        assertEquals(0, services.pack.downloads)
        assertFalse(prefs().getBoolean("handwriting_wanted", true))
        assertTrue(state().library.isEmpty())
    }

    @Test
    fun theHandwritingLanguageIsFetchedAtTheEnd() {
        services.pack.downloaded = false
        restart()
        waitFor { state().introduction == Introduction.SHOWN && state().handwritingReady == false }
        tap(R.string.intro_skip)
        // On mobile data it asks first, as it always did.
        waitFor { services.pack.downloads == 1 || state().askMobileDownload }
    }

    /** The introduction from the start, on a device without the math model. */
    private fun withoutModel() {
        services.model.installed = false
        restart()
        waitFor { state().introduction == Introduction.SHOWN && !state().modelInstalled }
    }

    private fun toModelPage() {
        repeat(3) { tap(R.string.intro_next); composeRule.waitForIdle() }
        composeRule.onNodeWithText(string(R.string.intro_model_title)).assertIsDisplayed()
    }

    @Test
    fun theMathModelDownloadsWhileTheUserLooksAround() {
        withoutModel()
        toModelPage()
        Thread.sleep(1_200)
        shot("model-1-offer")
        tap(R.string.model_download_go)
        // Where it comes from is shown before anything is fetched.
        composeRule.onNodeWithText(ModelDownloader.SOURCE, substring = true).assertIsDisplayed()
        assertEquals(0, services.model.downloads)
        shot("model-2-terms")
        composeRule.onNode(hasText(string(R.string.model_download_go)) and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()
        if (state().askModelMobile) composeRule.onNode(hasText(string(R.string.model_download_go)) and hasAnyAncestor(isDialog())).performClick()
        waitFor { state().modelDownload == 40 }
        assertTrue(prefs().getBoolean("model_wanted", false))
        composeRule.onNodeWithText(string(R.string.intro_model_going)).assertIsDisplayed()
        shot("model-3-going")
        tap(R.string.intro_next)
        composeRule.onNodeWithTag(SET_UP_TAG).assertIsDisplayed()
        tap(R.string.intro_start)

        // The library is there to use, with how far it has come.
        waitFor { state().introduction == Introduction.NONE && state().library.size == 1 }
        composeRule.onNodeWithTag(MODEL_PROGRESS_TAG).assertIsDisplayed()
        shot("model-4-library")
        services.model.finish = ModelDownloader.Result.Done(1)
        waitFor { state().modelInstalled && state().modelDownload == null }
        composeRule.onNodeWithTag(MODEL_PROGRESS_TAG).assertDoesNotExist()
        assertEquals(string(R.string.model_download_done), state().message)
        assertFalse(prefs().contains("model_wanted"))
        assertEquals(1, services.model.downloads)
    }

    @Test
    fun aDownloadGoesOnWhenTheAppOpensAgainUnlessItWasStopped() {
        withoutModel()
        tap(R.string.intro_skip)
        waitFor { state().introduction == Introduction.NONE }
        composeRule.runOnUiThread { viewModel().downloadModel(allowMobileData = true) }
        waitFor { state().modelDownload == 40 }

        fun open() {
            restart()
            waitFor { state().modelDownload == 40 || state().askModelMobile }
            if (state().askModelMobile) composeRule.runOnUiThread { viewModel().downloadModel(allowMobileData = true) }
            waitFor { state().modelDownload == 40 }
        }
        open()
        assertEquals(2, services.model.downloads)

        // The connection is lost: it says so, and still goes on next time.
        services.model.fail = true
        waitFor { state().modelDownload == null }
        assertEquals(string(R.string.model_download_failed), state().message)
        services.model.fail = false
        open()
        assertEquals(3, services.model.downloads)

        // Stopped by the user, it stays stopped.
        tap(R.string.model_stop)
        waitFor { state().modelDownload == null }
        restart()
        waitFor { state().libraryLoaded }
        Thread.sleep(700)
        assertNull(state().modelDownload)
        assertEquals(3, services.model.downloads)
    }

    @Test
    fun notNowGoesOnAndSkippingAsksNothing() {
        withoutModel()
        toModelPage()
        tap(R.string.not_now)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SET_UP_TAG).assertIsDisplayed()
        tap(R.string.intro_start)
        waitFor { state().introduction == Introduction.NONE }
        assertEquals(0, services.model.downloads)
        assertFalse(state().offerModel)
        composeRule.onNodeWithTag(MODEL_PROGRESS_TAG).assertDoesNotExist()
    }

    @Test
    fun someoneWithNotesIsNotShownIt() {
        waitFor { state().introduction == Introduction.SHOWN }
        runBlocking { services.freshRepository().createBooklet("Mine") }
        prefs().edit().remove("introduced").commit()
        restart()
        waitFor { state().libraryLoaded && state().introduction == Introduction.NONE }
        assertTrue(state().tips.isEmpty())
        assertFalse(tipShown())
        // It isn't asked about again, even if every booklet goes.
        assertTrue(prefs().getBoolean("introduced", false))

        // Settings shows it again, and closing it changes nothing.
        composeRule.onNodeWithContentDescription(string(R.string.more)).performClick()
        tap(R.string.settings)
        composeRule.onNodeWithText(string(R.string.intro_again)).performScrollTo().performClick()
        waitFor { state().introduction == Introduction.SHOWN }
        composeRule.onNodeWithTag(INTRODUCTION_TAG).assertIsDisplayed()
        tap(R.string.intro_skip)
        waitFor { state().introduction == Introduction.NONE }
        Thread.sleep(500)
        assertEquals(listOf("Mine"), state().library.map { it.title })
        assertTrue(state().tips.isEmpty())
    }

    @Test
    fun theSampleBookletIsWholeAndFitsItsPage() {
        waitFor { state().introduction == Introduction.SHOWN }
        val pages = sampleBooklet { string(it) }
        val area = Sheet().writingArea(Paper.BLANK, PageMargin.NORMAL)
        for (page in pages) {
            assertFalse(page.id, PageFit.typedSpills(page, area, TYPED_TEXT_HEIGHT))
            val placed = page.regions.sortedBy { it.bounds.top }
            // Nothing is on top of anything else, at the height its words really take, nor are the boxes drawn round them.
            placed.zipWithNext { a, b ->
                val height = if (a.role == RegionRole.TEXT || a.role == RegionRole.HEADING) TYPED_TEXT_HEIGHT.height(a, a.bounds.right - a.bounds.left) else a.bounds.bottom - a.bounds.top
                assertTrue("${a.id} runs into ${b.id}", a.bounds.top + height + 2 * OUTLINE <= b.bounds.top)
            }
            assertEquals(page.regions.map { it.id }, placed.map { it.id })
        }
        val graph = pages[0].regions.firstNotNullOf { it.graph }
        assertNotNull(GraphPlot.fitted(graph))
        assertNull(pages[0].regions.firstOrNull { it.needsConfirmation && it.confirmedValue.isNullOrBlank() })
    }

    private companion object {
        /** A little more than a region's box is drawn beyond it, on each side. */
        const val OUTLINE = 8f
    }

    /** The app opened again, reading what is on disk. */
    private fun restart() {
        services.install()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { composeRule.activity.viewModelStore.clear() }
        composeRule.activityRule.scenario.recreate()
    }
}
