package io.github.iamthebarrow.nibtexa.github

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.iamthebarrow.nibtexa.NibTeXaApplication
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.sync.github.FakeGitHub
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubConfig
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubTokens
import io.github.iamthebarrow.nibtexa.core.sync.github.SaveFormat
import io.github.iamthebarrow.nibtexa.core.sync.github.SavePlace
import io.github.iamthebarrow.nibtexa.notebook.TestServicesRule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/** Saving to GitHub from the screen, against [FakeGitHub] inside the test. The real sign-in is never read or changed. */
@RunWith(AndroidJUnit4::class)
class GitHubScreenTest {
    private val services = TestServicesRule()
    private val composeRule = createEmptyComposeRule()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(services).around(composeRule)

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as NibTeXaApplication
    private val scratch = File(app.cacheDir, "github-test-${System.nanoTime()}")
    private val github = FakeGitHub()
    private lateinit var bookletId: String
    private lateinit var own: GitHubServices
    private var forgot = 0
    private var scenario: ActivityScenario<GitHubActivity>? = null

    @Before
    fun setUp() {
        scratch.mkdirs()
        use(github.config)
        bookletId = runBlocking { app.services.repository.loadOrCreate().id }
    }

    @After
    fun tearDown() {
        scenario?.close()
        TokenStore(File(scratch, "token.bin"), KEY).clear()
        app.replaceGitHub(null)
        github.close()
        scratch.deleteRecursively()
    }

    private fun use(config: GitHubConfig) {
        own = GitHubServices(config, SealedTokenBox(TokenStore(File(scratch, "token.bin"), KEY)), PlaceStore(File(scratch, "places.json")), forgetOldSync = { forgot++ })
        app.replaceGitHub(own)
    }

    private fun launch() {
        scenario?.close()
        scenario = ActivityScenario.launch(GitHubActivity.intent(app, bookletId))
    }

    private fun state(): GitHubUiState {
        lateinit var state: GitHubUiState
        scenario!!.onActivity { state = ViewModelProvider(it)[GitHubViewModel::class.java].state.value }
        return state
    }

    private fun waitFor(condition: (GitHubUiState) -> Boolean) {
        composeRule.waitUntil(20_000) { condition(state()) }
        composeRule.waitForIdle()
    }

    private fun string(id: Int, vararg args: Any) = app.getString(id, *args)
    private fun click(id: Int) = composeRule.onNodeWithText(string(id)).performClick()

    /** Kept in the app's external files, to look at. */
    private fun shot(name: String) {
        composeRule.waitForIdle()
        val dir = File(app.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(dir, "github-$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun signedIn() {
        val code = own.signIn.start()
        own.session.signedIn((own.signIn.check(code) as io.github.iamthebarrow.nibtexa.core.sync.github.GitHubSignIn.Answer.Done).tokens.copy(login = "tester"))
    }

    private fun repo(vararg files: Pair<String, String>) = github.add(FakeGitHub.FakeRepo("ada/notes"), files.toMap())

    private fun placed(vararg formats: SaveFormat): SavePlace = SavePlace("ada/notes", "main", "Maths", "Limits", formats.toSet()).also { own.places.save(bookletId, it) }

    @Test
    fun signsInChoosesAPlaceAndSaves() {
        val repo = repo("readme.md" to "hello", "Maths/old.tex" to "x")
        github.signInErrors += "authorization_pending"
        launch()
        waitFor { it.step == GitHubStep.SIGN_IN }
        shot("1-sign-in")
        click(R.string.github_sign_in)
        waitFor { it.step == GitHubStep.CODE }
        composeRule.onNodeWithText("ABCD-1234").assertIsDisplayed()
        shot("2-code")

        waitFor { it.step == GitHubStep.REPOSITORIES && it.repositories != null && it.busy == null }
        assertEquals("the old Git sign-in is forgotten", 1, forgot)
        assertEquals("tester", state().login)
        shot("3-repositories")
        composeRule.onNodeWithText("notes").performClick()
        waitFor { it.browsing?.entries != null && it.busy == null }
        composeRule.onNodeWithText("readme.md").assertIsDisplayed()
        shot("4-folder")
        composeRule.onNodeWithText("Maths").performClick()
        waitFor { it.browsing?.folder == "Maths" && it.browsing.entries != null && it.busy == null }
        click(R.string.github_new_folder)
        composeRule.onNodeWithTag(GITHUB_FOLDER_TAG).performTextReplacement("Week 1")
        click(R.string.ok)
        waitFor { it.browsing?.folder == "Maths/Week 1" && it.browsing.entries != null && it.busy == null }
        click(R.string.github_use_folder)

        composeRule.onNodeWithTag(GITHUB_NAME_TAG).performTextReplacement("Limits")
        click(R.string.github_latex)
        click(R.string.github_markdown)
        click(R.string.github_save)
        waitFor { it.savedUrl != null && it.busy == null }
        composeRule.onNodeWithText(string(R.string.github_saved)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.github_view)).assertIsDisplayed()
        shot("5-saved")
        val files = github.files(repo)
        assertEquals("%PDF", files.getValue("Maths/Week 1/Limits.pdf").decodeToString(0, 4))
        assertTrue(files.keys.toString(), "Maths/Week 1/Limits/main.tex" in files && "Maths/Week 1/Limits.md" in files)
        assertEquals("hello", github.text(repo, "readme.md"))
        assertEquals("x", github.text(repo, "Maths/old.tex"))
        assertEquals(2, github.log(repo).size)
    }

    @Test
    fun theNextTimeItIsOneButtonAndWorksWithoutLookingUpAnything() {
        val repo = repo("readme.md" to "hello")
        signedIn()
        placed(SaveFormat.PDF, SaveFormat.LATEX, SaveFormat.MARKDOWN)
        github.requests.clear()
        launch()
        waitFor { it.step == GitHubStep.PLACE }
        assertEquals("nothing is asked of GitHub until Save", emptyList<String>(), github.requests.toList())
        click(R.string.github_save)
        waitFor { it.savedUrl != null && it.busy == null }
        assertNotNull(github.text(repo, "Maths/Limits.md"))

        Thread.sleep(1_500) // A PDF that held the time would differ by now.
        launch()
        waitFor { it.step == GitHubStep.PLACE }
        assertNotNull("the place and what was saved are remembered", state().place!!.savedAt)
        click(R.string.github_save)
        waitFor { it.message != null && it.busy == null }
        composeRule.onNodeWithText(string(R.string.github_up_to_date)).assertIsDisplayed()
        assertEquals(2, github.log(repo).size)
    }

    private fun conflict(): FakeGitHub.FakeRepo {
        val repo = repo("readme.md" to "hello", "Maths/Limits.md" to "someone's")
        signedIn()
        placed(SaveFormat.MARKDOWN)
        launch()
        waitFor { it.step == GitHubStep.PLACE }
        click(R.string.github_save)
        waitFor { it.conflicts != null }
        composeRule.onNodeWithText("Maths/Limits.md").assertIsDisplayed()
        shot("6-conflict")
        assertEquals(1, github.log(repo).size)
        return repo
    }

    @Test
    fun aChangedFileIsAskedAboutAndBothCanBeKept() {
        val repo = conflict()
        click(R.string.github_keep_both)
        waitFor { it.savedUrl != null && it.busy == null }
        assertEquals("someone's", github.text(repo, "Maths/Limits.md"))
        assertNotNull(github.text(repo, "Maths/Limits.nibtexa.md"))
    }

    @Test
    fun aChangedFileCanBeReplaced() {
        val repo = conflict()
        click(R.string.github_use_mine)
        waitFor { it.savedUrl != null && it.busy == null }
        assertFalse(github.text(repo, "Maths/Limits.md") == "someone's")
    }

    @Test
    fun aChangedFileCanBeLeftAsItIs() {
        val repo = conflict()
        click(R.string.github_use_theirs)
        waitFor { it.message == string(R.string.github_kept_theirs) }
        assertEquals("someone's", github.text(repo, "Maths/Limits.md"))
        click(R.string.github_save)
        waitFor { it.conflicts != null }
        click(R.string.cancel)
        composeRule.onNodeWithText(string(R.string.github_nothing_saved)).assertIsDisplayed()
        assertEquals(1, github.log(repo).size)
    }

    @Test
    fun anotherBranchCanBeChosenAndNamesAreChecked() {
        val repo = repo("readme.md" to "hello")
        github.write(repo, mapOf("readme.md" to "draft"), branch = "draft")
        signedIn()
        placed(SaveFormat.MARKDOWN)
        launch()
        waitFor { it.step == GitHubStep.PLACE }
        click(R.string.github_change_branch)
        waitFor { it.branches != null && it.busy == null }
        composeRule.onNodeWithText("draft").performClick()
        composeRule.onNodeWithTag(GITHUB_NAME_TAG).performTextReplacement("a/b")
        composeRule.onNodeWithText(string(R.string.github_save)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag(GITHUB_NAME_TAG).performTextReplacement("Limits")
        composeRule.onNodeWithText(string(R.string.github_save)).performScrollTo().assertIsEnabled().performClick()
        waitFor { it.savedUrl != null && it.busy == null }
        assertNotNull(github.text(repo, "Maths/Limits.md", "draft"))
        assertNull(github.text(repo, "Maths/Limits.md"))
    }

    @Test
    fun withoutAConnectionItSaysSoAndKeepsThePlace() {
        repo("readme.md" to "hello")
        signedIn()
        placed(SaveFormat.MARKDOWN)
        github.close()
        launch()
        waitFor { it.step == GitHubStep.PLACE }
        click(R.string.github_save)
        waitFor { it.failed && it.busy == null }
        composeRule.onNodeWithText(string(R.string.github_error_offline)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.github_save)).assertIsEnabled()
    }

    @Test
    fun aSignInThatEndedAsksAgainAndSigningOutForgetsIt() {
        repo("readme.md" to "hello")
        signedIn()
        placed(SaveFormat.MARKDOWN)
        github.revoke()
        github.refreshError = "bad_refresh_token"
        launch()
        waitFor { it.step == GitHubStep.PLACE }
        click(R.string.github_save)
        waitFor { it.step == GitHubStep.SIGN_IN && it.busy == null }
        assertNull(own.session.tokens)

        github.refreshError = null
        click(R.string.github_sign_in)
        waitFor { it.step == GitHubStep.PLACE && it.busy == null }
        composeRule.onNodeWithContentDescription(string(R.string.more)).performClick()
        click(R.string.github_sign_out)
        waitFor { it.step == GitHubStep.SIGN_IN && it.busy == null }
        assertNull(own.session.tokens)
        assertNotNull("the place is kept", own.places.of(bookletId))
    }

    @Test
    fun aCodeCanBeCanceledOrRunOut() {
        github.approved = false
        launch()
        waitFor { it.step == GitHubStep.SIGN_IN }
        click(R.string.github_sign_in)
        waitFor { it.step == GitHubStep.CODE }
        composeRule.onNodeWithText(string(R.string.cancel)).performScrollTo().performClick()
        waitFor { it.step == GitHubStep.SIGN_IN && it.busy == null }
        github.signInErrors += "expired_token"
        click(R.string.github_sign_in)
        waitFor { it.message != null }
        composeRule.onNodeWithText(string(R.string.github_code_expired)).assertIsDisplayed()
        assertNull(own.session.tokens)
    }

    @Test
    fun aBuildWithoutAGitHubAppSaysSo() {
        use(GitHubConfig("", ""))
        launch()
        waitFor { it.step == GitHubStep.NOT_SET_UP }
        assertEquals(0, composeRule.onAllNodesWithText(string(R.string.github_sign_in)).fetchSemanticsNodes().size)
    }

    @Test
    fun theSignInIsStoredEncrypted() {
        val file = File(scratch, "token.bin")
        SealedTokenBox(TokenStore(file, KEY)).save(GitHubTokens("ghu_secret", 5, "ghr_secret", 6, "tester"))
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("secret"))
        assertEquals("ghr_secret", SealedTokenBox(TokenStore(file, KEY)).load()!!.refresh)
        SealedTokenBox(TokenStore(file, KEY)).clear()
        assertNull(SealedTokenBox(TokenStore(file, KEY)).load())
    }

    @Test
    fun theStepsPassTheAccessibilityChecks() {
        composeRule.enableAccessibilityChecks()
        repo("readme.md" to "hello", "Maths/a.tex" to "x")
        launch()
        waitFor { it.step == GitHubStep.SIGN_IN }
        composeRule.onRoot().tryPerformAccessibilityChecks()
        github.interval = 2
        click(R.string.github_sign_in)
        waitFor { it.step == GitHubStep.CODE }
        composeRule.onRoot().tryPerformAccessibilityChecks()
        waitFor { it.step == GitHubStep.REPOSITORIES && it.repositories != null && it.busy == null }
        composeRule.onRoot().tryPerformAccessibilityChecks()
        composeRule.onNodeWithText("notes").performClick()
        waitFor { it.browsing?.entries != null && it.busy == null }
        composeRule.onRoot().tryPerformAccessibilityChecks()
        click(R.string.github_use_folder)
        composeRule.onRoot().tryPerformAccessibilityChecks()
    }

    private companion object {
        const val KEY = "nibtexa-test-github"
    }
}
