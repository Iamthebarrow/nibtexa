package io.github.iamthebarrow.nibtexa.notebook

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.iamthebarrow.nibtexa.MainActivity
import io.github.iamthebarrow.nibtexa.R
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
import java.io.File

/** The library as a folder tree (Phase 39). Screenshots are kept. */
@RunWith(AndroidJUnit4::class)
class LibraryTreeTest {
    private val services = TestServicesRule(startInLibrary = true)
    private val composeRule = createEmptyComposeRule()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(services).around(composeRule)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun close() {
        scenario?.close()
    }

    private fun string(id: Int, vararg args: Any) = instrumentation.targetContext.getString(id, *args)

    private fun <T> onViewModel(use: (NotebookViewModel) -> T): T {
        var result: Result<T>? = null
        scenario!!.onActivity { result = runCatching { use(ViewModelProvider(it)[NotebookViewModel::class.java]) } }
        return result!!.getOrThrow()
    }

    private fun state() = onViewModel { it.state.value }

    private fun waitFor(timeoutMs: Long = 10_000, condition: () -> Boolean) = composeRule.waitUntil(timeoutMs) {
        composeRule.waitForIdle()
        runCatching(condition).getOrDefault(false)
    }

    private fun screenshot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(500)
        val shot = instrumentation.uiAutomation.takeScreenshot()
        File(instrumentation.targetContext.getExternalFilesDir("screenshots"), name).outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Two folders, one of them empty, with two booklets in the other and two in none. Returns the full folder's id. */
    private fun library(): String = runBlocking {
        val repository = services.freshRepository()
        val term = repository.createFolder("Term 1", 2)
        repository.createFolder("Old", 4)
        repository.createBooklet("Lecture 10", cover = 1, folderId = term)
        repository.createBooklet("Lecture 2", cover = 3, folderId = term)
        repository.createBooklet("signals", cover = 0)
        repository.createBooklet("Algebra", cover = 5)
        term
    }

    private fun start() {
        scenario?.close()
        services.install()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { state().libraryLoaded }
    }

    private fun showTree() {
        composeRule.onNodeWithContentDescription(string(R.string.view_tree)).performClick()
        waitFor { state().libraryTree }
        composeRule.onNodeWithTag(TREE_TAG).assertIsDisplayed()
    }

    private fun top(text: String) = composeRule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun foldersUnfoldInPlaceByNameAndTheChoiceIsRemembered() {
        val term = library()
        start()
        composeRule.onNodeWithTag(LIBRARY_TAG).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.view_cards)).assertIsSelected()
        showTree()
        composeRule.onNodeWithTag(LIBRARY_TAG).assertDoesNotExist()
        composeRule.onNodeWithText("Lecture 2").assertDoesNotExist()
        assertTrue(top("Old") < top("Term 1") && top("Term 1") < top("Algebra") && top("Algebra") < top("signals"))

        composeRule.onNodeWithTag(folderTag(term)).performClick()
        waitFor { term in state().openBranches }
        composeRule.onNodeWithText("Lecture 2").assertIsDisplayed()
        assertTrue(top("Term 1") < top("Lecture 2") && top("Lecture 2") < top("Lecture 10") && top("Lecture 10") < top("Algebra"))
        assertEquals(string(R.string.tree_folder_open), composeRule.onNodeWithTag(folderTag(term)).fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        composeRule.onNodeWithTag(folderTag(state().folders.first { it.name == "Old" }.id)).performClick()
        composeRule.onNodeWithText(string(R.string.tree_folder_empty)).assertIsDisplayed()
        screenshot("library-tree.png")

        // A new start opens it the same way.
        start()
        composeRule.onNodeWithTag(TREE_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Lecture 2").assertIsDisplayed()

        composeRule.onNodeWithTag(folderTag(term)).performClick()
        waitFor { term !in state().openBranches }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Lecture 2")).fetchSemanticsNodes().isEmpty() }
        composeRule.onNodeWithContentDescription(string(R.string.view_cards)).performClick()
        waitFor { !state().libraryTree }
        composeRule.onNodeWithTag(LIBRARY_TAG).assertIsDisplayed()
        start()
        composeRule.onNodeWithTag(LIBRARY_TAG).assertIsDisplayed()
    }

    @Test
    fun rowsOpenAndHaveTheSameMenusAsTheCards() {
        val term = library()
        start()
        showTree()
        // Into a folder.
        composeRule.onNodeWithText("Algebra").performTouchInput { longClick() }
        composeRule.onNodeWithText(string(R.string.folder_move)).performClick()
        composeRule.onNode(hasText("Term 1") and hasAnyAncestor(hasTestTag(FOLDER_MOVE_TAG))).performClick()
        waitFor { state().library.first { it.title == "Algebra" }.folderId == term }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Algebra")).fetchSemanticsNodes().isEmpty() }

        // The folder's own menu.
        composeRule.onNodeWithTag(folderTag(term)).performTouchInput { longClick() }
        composeRule.onNodeWithText(string(R.string.folder_edit)).performClick()
        composeRule.onNodeWithTag(FOLDER_NAME_TAG).performTextClearance()
        composeRule.onNodeWithTag(FOLDER_NAME_TAG).performTextInput("Autumn")
        composeRule.onNodeWithText(string(R.string.ok)).performClick()
        waitFor { state().folders.any { it.name == "Autumn" } }

        composeRule.onNodeWithTag(folderTag(term)).performClick()
        waitFor { term in state().openBranches }
        composeRule.onNodeWithText("Algebra").performClick()
        waitFor { state().screen == Screen.BOOKLET && state().bookletTitle == "Algebra" }
        scenario!!.onActivity { ViewModelProvider(it)[NotebookViewModel::class.java].closeBooklet() }
        waitFor { state().screen == Screen.LIBRARY }
        composeRule.onNodeWithTag(TREE_TAG).assertIsDisplayed()
    }

    @Test
    fun aFolderBeingLookedAtIsUnfoldedAndSearchStillShowsCards() {
        val term = library()
        start()
        composeRule.onNodeWithTag(folderTag(term)).performClick()
        waitFor { state().openFolder == term }
        showTree()
        assertNull(state().openFolder)
        composeRule.onNodeWithText("Lecture 10").assertIsDisplayed()

        onViewModel { it.setSearch("lecture") }
        waitFor { state().searchResults?.size == 2 }
        composeRule.onNodeWithTag(LIBRARY_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(TREE_TAG).assertDoesNotExist()
        onViewModel { it.setSearch("") }
        waitFor { state().searchResults == null }
        composeRule.onNodeWithTag(TREE_TAG).assertIsDisplayed()
    }

    /** The tree draws no pages, so only going from it to cards, or to search results, leaves a crash note (Phase 38). */
    @Test
    fun onlyCardsLeaveACrashNote() {
        library()
        start()
        showTree()
        start()
        assertNull(services.crashGuard().recover())
        onViewModel { it.setSearch("lecture") }
        waitFor { state().searchResults != null }
        assertNotNull(services.crashGuard().recover())
        onViewModel { it.setSearch("") }
        waitFor { state().searchResults == null }
        onViewModel { it.settled(); it.setLibraryTree(false) }
        assertNotNull(services.crashGuard().recover())
    }
}
