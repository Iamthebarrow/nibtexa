package io.github.iamthebarrow.nibtexa.github

import android.app.Application
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.iamthebarrow.nibtexa.NibTeXaApplication
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.export.ExportFile
import io.github.iamthebarrow.nibtexa.core.export.ExportProblem
import io.github.iamthebarrow.nibtexa.core.export.ExportResult
import io.github.iamthebarrow.nibtexa.core.export.LatexExporter
import io.github.iamthebarrow.nibtexa.core.export.MarkdownExporter
import io.github.iamthebarrow.nibtexa.core.model.notebook.Booklet
import io.github.iamthebarrow.nibtexa.core.sync.github.ConflictChoice
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubApi
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubError
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubException
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubSaver
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubSignIn
import io.github.iamthebarrow.nibtexa.core.sync.github.Repo
import io.github.iamthebarrow.nibtexa.core.sync.github.RepoEntry
import io.github.iamthebarrow.nibtexa.core.sync.github.RepoNames
import io.github.iamthebarrow.nibtexa.core.sync.github.SaveFormat
import io.github.iamthebarrow.nibtexa.core.sync.github.SavePlace
import io.github.iamthebarrow.nibtexa.core.sync.github.SaveResult
import io.github.iamthebarrow.nibtexa.core.sync.github.SignInCode
import io.github.iamthebarrow.nibtexa.export.BookletPdf
import io.github.iamthebarrow.nibtexa.export.ExportMessages
import io.github.iamthebarrow.nibtexa.export.InkFigureRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the screen shows. */
enum class GitHubStep { STARTING, NOT_SET_UP, SIGN_IN, CODE, REPOSITORIES, FOLDERS, PLACE }

/** A folder of a repository, while choosing where to save. */
data class Browsing(
    val repo: Repo,
    val folder: String = "",
    /** Null while it loads. */
    val entries: List<RepoEntry>? = null,
)

data class GitHubUiState(
    val bookletId: String = "",
    val bookletTitle: String = "",
    val step: GitHubStep = GitHubStep.STARTING,
    val login: String = "",
    val code: SignInCode? = null,
    /** Null until they have been fetched. */
    val repositories: List<Repo>? = null,
    val browsing: Browsing? = null,
    /** The place shown and changed; [savedPlace] is where the booklet was last saved. */
    val place: SavePlace? = null,
    val savedPlace: SavePlace? = null,
    /** Null until the branch menu is opened. */
    val branches: List<String>? = null,
    /** What is going on, in words, while something is. */
    val busy: String? = null,
    /** Files changed on GitHub, to ask about. */
    val conflicts: Map<String, String>? = null,
    val message: String? = null,
    val failed: Boolean = false,
    /** The last save, on GitHub. */
    val savedUrl: String? = null,
) {
    val canSave: Boolean get() = busy == null && place != null && place.formats.isNotEmpty() && RepoNames.isValid(place.name)
}

/**
 * Saving a booklet to GitHub (Phase 44): sign in with a code, choose a repository and folder, and save. The place is remembered, so
 * from then on it is one button. Nothing uses the network until the person asks for something that needs it.
 */
class GitHubViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NibTeXaApplication
    private val github = app.github
    private val figures = InkFigureRenderer(app.pictures)
    private var job: Job? = null

    @Volatile
    private var active: GitHubApi? = null

    /** The files of a save that is waiting for an answer about conflicts. */
    private var exported: Map<String, ByteArray>? = null

    private val _state = MutableStateFlow(GitHubUiState())
    val state: StateFlow<GitHubUiState> = _state.asStateFlow()

    /** Where the person chooses, on GitHub, which repositories the app may use. */
    val installUrl: String get() = github.config.installUrl

    /** Typesets the PDF. It needs an activity's window ([BookletPdf]), so [GitHubActivity] sets it while it exists. */
    var pdfRenderer: (suspend (Booklet) -> BookletPdf.Result)? = null

    fun open(bookletId: String) {
        if (_state.value.bookletId == bookletId) return
        _state.value = GitHubUiState(bookletId = bookletId)
        viewModelScope.launch {
            val title = withContext(Dispatchers.IO) { app.services.repository.loadBooklet(bookletId)?.title }.orEmpty()
            val saved = withContext(Dispatchers.IO) { github.places.of(bookletId) }
            val tokens = withContext(Dispatchers.IO) { github.session.tokens }
            _state.update { it.copy(bookletTitle = title, savedPlace = saved, place = saved, login = tokens?.login.orEmpty()) }
            when {
                !github.config.ready -> show(GitHubStep.NOT_SET_UP)
                tokens == null -> show(GitHubStep.SIGN_IN)
                else -> afterSignIn()
            }
        }
    }

    private fun show(step: GitHubStep) = _state.update { it.copy(step = step) }

    private fun afterSignIn() {
        if (_state.value.place != null) show(GitHubStep.PLACE) else chooseRepository()
    }

    // ---- Signing in ----------------------------------------------------------------------

    fun signIn() = work(R.string.github_busy_code) {
        val code = github.signIn.start()
        _state.update { it.copy(step = GitHubStep.CODE, code = code, busy = null) }
        waitForCode(code)
    }

    /** Asks GitHub every few seconds whether the code was typed. A break in the connection, as while the browser is open, only delays it. */
    private suspend fun waitForCode(code: SignInCode) {
        var wait = code.intervalSeconds
        val until = System.currentTimeMillis() + code.expiresInSeconds * 1000L
        while (System.currentTimeMillis() < until) {
            delay(wait * 1000L)
            val answer = try {
                github.signIn.check(code, wait)
            } catch (e: GitHubException) {
                if (e.error == GitHubError.Offline || e.error == GitHubError.TooManyRequests) continue
                throw e
            }
            currentCoroutineContext().ensureActive()
            when (answer) {
                is GitHubSignIn.Answer.Waiting -> wait = answer.waitSeconds
                GitHubSignIn.Answer.Expired -> break
                GitHubSignIn.Answer.Denied -> return signInFailed(R.string.github_denied)
                is GitHubSignIn.Answer.Done -> {
                    github.session.signedIn(answer.tokens)
                    github.forgetOldSync()
                    // The name is only shown, so not getting it is no reason to fail.
                    val login = try { github.api().login() } catch (e: GitHubException) { "" }
                    github.session.tokens?.let { github.session.signedIn(it.copy(login = login)) }
                    _state.update { it.copy(code = null, login = login) }
                    withContext(Dispatchers.Main) { afterSignIn() }
                    return
                }
            }
        }
        signInFailed(R.string.github_code_expired)
    }

    private fun signInFailed(@StringRes message: Int) = _state.update { it.copy(step = GitHubStep.SIGN_IN, code = null, message = text(message), failed = true) }

    fun cancelSignIn() {
        stop()
        _state.update { it.copy(step = GitHubStep.SIGN_IN, code = null) }
    }

    /** Removes the sign-in from this device. Where booklets are saved is remembered, and nothing on GitHub changes. */
    fun signOut() = work(R.string.github_busy_loading) {
        github.session.signOut()
        _state.update { it.copy(step = GitHubStep.SIGN_IN, login = "", repositories = null, browsing = null, branches = null, savedUrl = null, message = text(R.string.github_signed_out)) }
    }

    // ---- Choosing a place ----------------------------------------------------------------

    /** Shows the repositories, fetching them again: the person may just have allowed another. */
    fun chooseRepository() {
        _state.update { it.copy(step = GitHubStep.REPOSITORIES, browsing = null) }
        loadRepositories()
    }

    fun loadRepositories() = work(R.string.github_busy_loading) { api ->
        val repositories = api.repositories()
        _state.update { it.copy(repositories = repositories) }
    }

    fun openRepository(repo: Repo) = browse(Browsing(repo))

    fun openFolder(name: String) {
        val at = _state.value.browsing ?: return
        browse(Browsing(at.repo, if (at.folder.isEmpty()) name else "${at.folder}/$name"))
    }

    private fun browse(to: Browsing) {
        val from = _state.value
        if (from.busy != null) return
        _state.update { it.copy(step = GitHubStep.FOLDERS, browsing = to) }
        work(R.string.github_busy_loading, failed = { _state.update { it.copy(step = from.step, browsing = from.browsing) } }) { api ->
            val entries = api.snapshot(to.repo.fullName, branchFor(to.repo))?.entries(to.folder).orEmpty()
            _state.update { if (it.browsing == to) it.copy(browsing = to.copy(entries = entries)) else it }
        }
    }

    /** The branch the booklet is saved to, if it is in [repo] already; otherwise the repository's main one. */
    private fun branchFor(repo: Repo) = _state.value.savedPlace?.takeIf { it.repo == repo.fullName }?.branch ?: repo.defaultBranch

    /** Saves will go to the folder that is open. */
    fun useFolder() {
        val at = _state.value.browsing ?: return
        _state.update {
            val old = it.place
            it.copy(
                step = GitHubStep.PLACE,
                browsing = null,
                branches = null,
                savedUrl = null,
                place = SavePlace(
                    repo = at.repo.fullName,
                    branch = branchFor(at.repo),
                    folder = at.folder,
                    name = old?.name ?: RepoNames.of(it.bookletTitle) ?: text(R.string.app_name),
                    formats = old?.formats ?: setOf(SaveFormat.PDF),
                ).after(it.savedPlace),
            )
        }
    }

    private fun change(edit: (SavePlace) -> SavePlace) = _state.update {
        if (it.busy != null || it.place == null) it else it.copy(place = edit(it.place).after(it.savedPlace), savedUrl = null, message = null)
    }

    fun setName(name: String) = change { it.copy(name = name) }
    fun setBranch(branch: String) = change { it.copy(branch = branch) }
    fun toggle(format: SaveFormat) = change { it.copy(formats = if (format in it.formats) it.formats - format else it.formats + format) }

    fun loadBranches() {
        val place = _state.value.place ?: return
        if (_state.value.branches != null) return
        work(R.string.github_busy_loading) { api ->
            val branches = api.branches(place.repo)
            _state.update { it.copy(branches = branches.ifEmpty { listOf(place.branch) }) }
        }
    }

    /** One step back. False when the screen should close. */
    fun back(): Boolean {
        val now = _state.value
        when (now.step) {
            GitHubStep.CODE -> cancelSignIn()
            GitHubStep.FOLDERS -> {
                stop()
                val at = now.browsing
                if (at == null || at.folder.isEmpty()) _state.update { it.copy(step = GitHubStep.REPOSITORIES, browsing = null) }
                else browse(Browsing(at.repo, at.folder.substringBeforeLast('/', "")))
            }
            GitHubStep.REPOSITORIES -> {
                if (now.place == null) return false
                stop()
                show(GitHubStep.PLACE)
            }
            else -> return false
        }
        return true
    }

    // ---- Saving --------------------------------------------------------------------------

    fun save() {
        val now = _state.value
        if (!now.canSave) return
        exported = null
        send(null, emptyMap())
    }

    /** Saves again with an answer for the files that were asked about. */
    fun resolve(choice: ConflictChoice) {
        val asked = _state.value.conflicts ?: return
        _state.update { it.copy(conflicts = null) }
        send(choice, asked)
    }

    fun dismissConflicts() {
        exported = null
        _state.update { it.copy(conflicts = null, message = text(R.string.github_nothing_saved)) }
    }

    private fun send(choice: ConflictChoice?, asked: Map<String, String>) {
        val place = _state.value.place ?: return
        val id = _state.value.bookletId
        work(R.string.github_busy_preparing) { api ->
            val files = exported ?: export(place) ?: return@work
            _state.update { it.copy(busy = text(R.string.github_busy_saving), savedUrl = null) }
            fun keep(place: SavePlace) {
                github.places.save(id, place)
                _state.update { it.copy(place = place, savedPlace = place) }
            }
            val from = github.places.of(id).let { place.after(it) }
            when (val result = GitHubSaver(api).save(from, files, text(R.string.github_commit_message, _state.value.bookletTitle), choice, asked, ::keep)) {
                is SaveResult.Conflicts -> {
                    exported = files
                    _state.update { it.copy(conflicts = result.files) }
                }
                is SaveResult.Saved -> {
                    exported = null
                    keep(result.place.copy(savedAt = System.currentTimeMillis()))
                    _state.update { it.copy(savedUrl = result.url, message = text(if (choice == ConflictChoice.USE_THEIRS) R.string.github_saved_others else R.string.github_saved)) }
                }
                is SaveResult.UpToDate -> {
                    exported = null
                    keep(result.place.copy(savedAt = if (choice == null) System.currentTimeMillis() else result.place.savedAt))
                    _state.update { it.copy(message = text(if (choice == ConflictChoice.USE_THEIRS) R.string.github_kept_theirs else R.string.github_up_to_date)) }
                }
            }
        }
    }

    /** The booklet's files in every chosen format, by their path in the repository; null, with a message, if it can't be exported yet. */
    private suspend fun export(place: SavePlace): Map<String, ByteArray>? {
        val booklet = app.services.repository.loadBooklet(_state.value.bookletId) ?: return null.also { fail(text(R.string.github_no_booklet)) }
        fun blocked(problems: List<ExportProblem>) = fail(text(R.string.export_blocked, ExportMessages.describe(app, booklet, problems)))
        val files = linkedMapOf<String, ByteArray>()
        for (format in SaveFormat.entries.filter { it in place.formats }) {
            val made: List<ExportFile> = when (format) {
                SaveFormat.PDF -> {
                    val render = pdfRenderer ?: return null
                    when (val pdf = withContext(Dispatchers.Main) { render(booklet) }) {
                        is BookletPdf.Result.Invalid -> return null.also { blocked(pdf.problems) }
                        is BookletPdf.Result.Written -> listOf(ExportFile("main.pdf", pdf.bytes))
                    }
                }
                SaveFormat.LATEX, SaveFormat.MARKDOWN -> {
                    val result = withContext(Dispatchers.Default) { if (format == SaveFormat.LATEX) LatexExporter.export(booklet, figures) else MarkdownExporter.export(booklet, figures) }
                    when (result) {
                        is ExportResult.Invalid -> return null.also { blocked(result.problems) }
                        is ExportResult.Success -> result.files
                    }
                }
            }
            for (file in made) files[place.path(format.place(place.name, file.path))] = file.bytes
        }
        return files
    }

    // ---- Plumbing ------------------------------------------------------------------------

    /** Stops what is running. A save that already reached GitHub stays there, and the next one knows it. */
    fun stop() {
        active?.cancel()
        active = null
        job?.cancel()
        job = null
        _state.update { it.copy(busy = null) }
    }

    /** Stop, when the person asks for it. */
    fun stopAndSay() {
        stop()
        _state.update { it.copy(message = text(R.string.github_stopped)) }
    }

    override fun onCleared() = stop()

    private fun fail(message: String) = _state.update { it.copy(message = message, failed = true) }

    private fun work(@StringRes busy: Int, failed: () -> Unit = {}, block: suspend (GitHubApi) -> Unit) {
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = text(busy), message = null, failed = false) }
        val api = github.api()
        active = api
        job = viewModelScope.launch(Dispatchers.IO) {
            try {
                block(api)
            } catch (e: CancellationException) {
                throw e
            } catch (e: GitHubException) {
                if (active !== api) return@launch // Stopped, and maybe something else has started.
                // The error never holds a token.
                Log.w(TAG, "GitHub: ${e.error}")
                failed()
                fail(describe(e.error))
                if (e.error == GitHubError.SignedOut) _state.update { it.copy(step = GitHubStep.SIGN_IN, login = "", code = null) }
                if (_state.value.step == GitHubStep.CODE) _state.update { it.copy(step = GitHubStep.SIGN_IN, code = null) }
            } catch (e: Exception) {
                if (active !== api) return@launch
                Log.e(TAG, "Saving to GitHub failed", e)
                failed()
                fail(text(R.string.github_error_app, e.message ?: e.javaClass.simpleName))
            } finally {
                if (active === api) _state.update { it.copy(busy = null) }
            }
        }
    }

    private fun describe(error: GitHubError): String = when (error) {
        GitHubError.SignedOut -> text(R.string.github_error_signed_out)
        GitHubError.Offline -> text(R.string.github_error_offline)
        GitHubError.NoAccess -> text(R.string.github_error_no_access)
        GitHubError.TooManyRequests -> text(R.string.github_error_too_many)
        GitHubError.Busy -> text(R.string.github_error_busy)
        GitHubError.Canceled -> text(R.string.github_stopped)
        is GitHubError.Blocked -> text(R.string.github_error_blocked, error.path)
        is GitHubError.Refused -> text(R.string.github_error_refused, error.detail)
    }

    private fun text(@StringRes id: Int, vararg args: Any): String = app.getString(id, *args)

    private companion object {
        const val TAG = "GitHubViewModel"
    }
}
