package io.github.iamthebarrow.nibtexa

import android.app.Application
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubConfig
import io.github.iamthebarrow.nibtexa.github.GitHubServices
import io.github.iamthebarrow.nibtexa.github.NibTeXaOnGitHub
import io.github.iamthebarrow.nibtexa.github.PlaceStore
import io.github.iamthebarrow.nibtexa.github.SealedTokenBox
import io.github.iamthebarrow.nibtexa.github.TokenStore
import io.github.iamthebarrow.nibtexa.recognition.BundledModel
import io.github.iamthebarrow.nibtexa.recognition.DeviceMathModel
import io.github.iamthebarrow.nibtexa.recognition.HandwritingPack
import io.github.iamthebarrow.nibtexa.recognition.MathModel
import io.github.iamthebarrow.nibtexa.recognition.MlKitTextSource
import io.github.iamthebarrow.nibtexa.recognition.RecognizerSource
import io.github.iamthebarrow.nibtexa.recognition.TextRecognizerSource
import io.github.iamthebarrow.nibtexa.recognition.TexTellerSource
import io.github.iamthebarrow.nibtexa.storage.CrashGuard
import io.github.iamthebarrow.nibtexa.storage.NotebookDatabase
import io.github.iamthebarrow.nibtexa.storage.NotebookRepository
import io.github.iamthebarrow.nibtexa.storage.PictureStore
import java.io.File

/** App-wide services. Tests replace them with [replaceServices]. */
class NibTeXaApplication : Application() {

    class Services(
        val database: NotebookDatabase,
        val repository: NotebookRepository,
        val recognizerSource: RecognizerSource,
        val textRecognizerSource: TextRecognizerSource,
        val handwritingPack: HandwritingPack,
        /** The app opens on the library (Phase 12); tests that write straight away start in a booklet. */
        val startInLibrary: Boolean = true,
        /** The model packed into the APK, copied out on first start (Phase 14). */
        val bundledModel: BundledModel? = null,
        /**
         * When the app opens, load the math model and fetch a missing handwriting language
         * (Phase 14). Off in tests, which script both.
         */
        val prepareRecognition: Boolean = false,
        /** Where pictures are kept (Phase 20); null: the app's own store. Tests keep theirs apart. */
        val pictures: PictureStore? = null,
        /** Delete pictures no booklet uses when the app opens. Only with the real notes. */
        val cleanPictures: Boolean = false,
        /** Remembers what was opening when the app crashed (Phase 38); null: the app's own. Tests keep theirs apart. */
        val crashGuard: CrashGuard? = null,
        /** Show the introduction, and its tips, when the app opens for the first time (Phase 42). Off in tests of anything else. */
        val introduce: Boolean = false,
        /** The math model on this device (Phase 46); null: the real one. */
        val mathModel: MathModel? = null,
    )

    private var current: Services? = null

    val services: Services
        @Synchronized get() = current ?: defaultServices().also { current = it }

    @VisibleForTesting
    @Synchronized
    fun replaceServices(services: Services) {
        current = services
    }

    /** Drops replaced services; the next access creates the real ones again. */
    @VisibleForTesting
    @Synchronized
    fun resetServices() {
        current = null
    }

    private val ownPictures by lazy { PictureStore(File(filesDir, PictureStore.DIR)) }

    /** The pictures booklets use (Phase 20). */
    val pictures: PictureStore get() = services.pictures ?: ownPictures

    private val ownCrashGuard by lazy { CrashGuard(File(noBackupFilesDir, CrashGuard.DIR), crashed = { since -> CrashGuard.closedByCrash(this, since) }) }

    val crashGuard: CrashGuard get() = services.crashGuard ?: ownCrashGuard

    /** The folder the recognition model is read from (outside the APK; see docs/guide/MODEL_SETUP.md). */
    fun modelDirectory(): File = File(getExternalFilesDir(MODELS_DIR) ?: File(filesDir, MODELS_DIR), TexTellerSource.MODEL_FOLDER)

    val mathModel: MathModel get() = services.mathModel ?: DeviceMathModel(modelDirectory(), services.bundledModel)

    private val settings by lazy { getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE) }

    /** The name on every booklet's cover page, unless the booklet has its own (Phase 14). */
    var authorName: String
        get() = settings.getString(KEY_AUTHOR, null).orEmpty()
        set(value) {
            settings.edit { putString(KEY_AUTHOR, value.trim()) }
        }

    private var currentGitHub: GitHubServices? = null

    /** Saving to GitHub: the sign-in, encrypted, and where each booklet goes (ADR-0009). Neither is ever in a backup. */
    val github: GitHubServices
        @Synchronized get() = currentGitHub ?: GitHubServices(
            config = GitHubConfig(NibTeXaOnGitHub.CLIENT_ID, NibTeXaOnGitHub.SLUG),
            box = SealedTokenBox(TokenStore(File(noBackupFilesDir, GITHUB_TOKEN_FILE), GITHUB_KEY)),
            places = PlaceStore(File(noBackupFilesDir, GITHUB_PLACES_FILE)),
            forgetOldSync = ::forgetOldSync,
        ).also { currentGitHub = it }

    /** Tests sign in to a stand-in; null brings the real one back. */
    @VisibleForTesting
    @Synchronized
    fun replaceGitHub(github: GitHubServices?) {
        currentGitHub = github
    }

    /** Removes the token, settings and working copy of the Git sync that signing in to GitHub replaced (Phase 44). */
    private fun forgetOldSync() {
        TokenStore(File(noBackupFilesDir, "git-token.bin"), "nibtexa-git-token").clear()
        deleteSharedPreferences("sync")
        File(noBackupFilesDir, "git").deleteRecursively()
    }

    private fun defaultServices(): Services {
        val database = NotebookDatabase.open(this)
        val text = MlKitTextSource()
        val bundled = BundledModel(assets, modelDirectory())
        return Services(
            database = database,
            repository = NotebookRepository(database.dao(), defaultAuthor = { authorName }),
            recognizerSource = TexTellerSource(modelDirectory(), bundled),
            textRecognizerSource = text,
            handwritingPack = text.pack,
            bundledModel = bundled,
            prepareRecognition = true,
            cleanPictures = true,
            introduce = true,
        )
    }

    companion object {
        const val MODELS_DIR = "models"
        const val SETTINGS_PREFS = "settings"
        const val KEY_AUTHOR = "author"
        const val GITHUB_TOKEN_FILE = "github-token.bin"
        const val GITHUB_PLACES_FILE = "github-places.json"
        private const val GITHUB_KEY = "nibtexa-github-token"
    }
}
