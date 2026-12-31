package io.github.iamthebarrow.nibtexa.notebook

import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.MotionEvent.TOOL_TYPE_STYLUS
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.iamthebarrow.nibtexa.MainActivity
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.model.notebook.RecognitionStatus
import io.github.iamthebarrow.nibtexa.core.model.notebook.RegionRole
import io.github.iamthebarrow.nibtexa.ink.InkSurfaceView
import io.github.iamthebarrow.nibtexa.ink.TestMotionEvents
import io.github.iamthebarrow.nibtexa.recognition.ModelDownloader
import io.github.iamthebarrow.nibtexa.recognition.ModelNotInstalledException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/** Math written with no model to read it (Phase 46): the download is offered once, and what was written is read when it is here. */
@RunWith(AndroidJUnit4::class)
class MathModelOfferTest {
    private val services = TestServicesRule(autoRegions = true).apply { model.installed = false }
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(services).around(composeRule)

    private fun string(id: Int) = composeRule.activity.getString(id)
    private fun viewModel() = ViewModelProvider(composeRule.activity)[NotebookViewModel::class.java]
    private fun state() = viewModel().state.value

    private fun waitFor(timeoutMs: Long = 15_000, condition: () -> Boolean) = composeRule.waitUntil(timeoutMs) {
        composeRule.waitForIdle()
        runCatching(condition).getOrDefault(false)
    }

    private fun shot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(400)
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(composeRule.activity.getExternalFilesDir("screenshots"), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun inject(events: List<MotionEvent>) = composeRule.runOnUiThread {
        val view = composeRule.activity.window.decorView.findViewWithTag<InkSurfaceView>(InkSurfaceView.TAG)
        events.forEach { view.dispatchTouchEvent(it); it.recycle() }
    }

    /** Writes a cross with the Math pen, its top left corner at [y]; the app groups and reads it by itself. */
    private fun writeMath(y: Float) {
        val before = state().page.regions.size
        inject(TestMotionEvents().line(TOOL_TYPE_STYLUS, 200f to y, 280f to y + 80f))
        inject(TestMotionEvents().line(TOOL_TYPE_STYLUS, 280f to y, 200f to y + 80f))
        waitFor { state().page.regions.size > before }
    }

    private fun math() = state().page.regions.filter { it.role == RegionRole.MATH }
    private fun inDialog(text: Int) = composeRule.onNode(hasText(string(text)) and hasAnyAncestor(isDialog()))

    private fun start() {
        services.script = { _, _ -> if (services.model.installed) "x^2+1" else throw ModelNotInstalledException(File("/models"), listOf("vocab.json")) }
        waitFor { state().loaded && !state().modelInstalled }
        composeRule.runOnUiThread { viewModel().setTool(Tool.MATH_PEN) }
        composeRule.waitForIdle()
    }

    @Test
    fun whatWasWrittenBeforeAndDuringTheDownloadIsReadAfterIt() {
        start()
        writeMath(200f)
        waitFor { state().offerModel }
        composeRule.onNodeWithTag(MODEL_OFFER_TAG).assertIsDisplayed()
        // The card says it, so no message does too.
        assertEquals(null, state().message)
        shot("model-offer")

        composeRule.onNode(hasText(string(R.string.model_download_go)) and hasAnyAncestor(hasTestTag(MODEL_OFFER_TAG))).performClick()
        composeRule.onNodeWithText(ModelDownloader.SOURCE, substring = true).assertIsDisplayed()
        inDialog(R.string.model_download_go).performClick()
        composeRule.waitForIdle()
        if (state().askModelMobile) inDialog(R.string.model_download_go).performClick()
        waitFor { state().modelDownload == 40 }
        composeRule.onNodeWithTag(MODEL_OFFER_TAG).assertDoesNotExist()

        writeMath(700f)
        Thread.sleep(1_000)
        assertEquals(2, math().size)
        assertEquals("waits instead of failing", RecognitionStatus.NOT_REQUESTED, math().last().status)

        services.model.finish = ModelDownloader.Result.Done(1)
        waitFor { math().all { it.status == RecognitionStatus.RECOGNIZED } }
        assertTrue(math().all { it.recognizedLatex == "x^2+1" })
    }

    @Test
    fun notNowIsAskedOnlyOnce() {
        start()
        writeMath(200f)
        waitFor { state().offerModel }
        composeRule.onNodeWithText(string(R.string.not_now)).performClick()
        composeRule.onNodeWithTag(MODEL_OFFER_TAG).assertDoesNotExist()

        composeRule.runOnUiThread { viewModel().convert(math().single().id) }
        waitFor { state().message == string(R.string.model_not_loaded) }
        assertEquals(false, state().offerModel)
        assertEquals(0, services.model.downloads)
    }
}
