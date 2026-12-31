package io.github.iamthebarrow.nibtexa.github

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.sync.github.ConflictChoice
import io.github.iamthebarrow.nibtexa.core.sync.github.RepoEntry
import io.github.iamthebarrow.nibtexa.core.sync.github.RepoNames
import io.github.iamthebarrow.nibtexa.core.sync.github.SaveFormat
import io.github.iamthebarrow.nibtexa.core.sync.github.SavePlace
import io.github.iamthebarrow.nibtexa.ui.theme.IconTile
import io.github.iamthebarrow.nibtexa.ui.theme.Nib
import io.github.iamthebarrow.nibtexa.ui.theme.NibChip
import io.github.iamthebarrow.nibtexa.ui.theme.NibGroup
import io.github.iamthebarrow.nibtexa.ui.theme.NibIcons
import io.github.iamthebarrow.nibtexa.ui.theme.NibMenu
import io.github.iamthebarrow.nibtexa.ui.theme.NibMenuItem
import io.github.iamthebarrow.nibtexa.ui.theme.NibRow

const val GITHUB_NAME_TAG = "github_name"
const val GITHUB_FOLDER_TAG = "github_folder"
const val GITHUB_SEARCH_TAG = "github_search"
const val GITHUB_MESSAGE_TAG = "github_message"

/** Saving a booklet to GitHub, one step at a time ([GitHubStep]). */
@Composable
fun GitHubScreen(viewModel: GitHubViewModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val back = { if (!viewModel.back()) onClose() }
    BackHandler(onBack = back)
    Column(modifier.fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header(state, viewModel, back)
        // Always there, so that nothing jumps when work starts.
        Box(Modifier.fillMaxWidth().height(4.dp)) { if (state.busy != null) LinearProgressIndicator(Modifier.fillMaxWidth()) }
        Column(Modifier.widthIn(max = 640.dp).weight(1f).fillMaxWidth()) {
            Message(state)
            when (state.step) {
                GitHubStep.STARTING -> Unit
                GitHubStep.NOT_SET_UP -> Page { Welcome(R.string.github_not_set_up) }
                GitHubStep.SIGN_IN -> SignIn(state, viewModel)
                GitHubStep.CODE -> Code(state, viewModel)
                GitHubStep.REPOSITORIES -> Repositories(state, viewModel)
                GitHubStep.FOLDERS -> Folders(state, viewModel)
                GitHubStep.PLACE -> Place(state, viewModel)
            }
        }
    }
    state.conflicts?.let { ConflictDialog(it.keys.toList(), viewModel) }
}

@Composable
private fun Header(state: GitHubUiState, viewModel: GitHubViewModel, onBack: () -> Unit) {
    val p = Nib.palette
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().height(64.dp).background(p.surface).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(NibIcons.Back, contentDescription = stringResource(R.string.github_back), tint = p.ink) }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.github_title), style = MaterialTheme.typography.titleMedium, color = p.ink, modifier = Modifier.semantics { heading() })
            Text(state.bookletTitle, style = MaterialTheme.typography.labelMedium, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (state.step in SIGNED_IN) Box {
            IconButton(onClick = { menu = true }, enabled = state.busy == null) { Icon(NibIcons.More, contentDescription = stringResource(R.string.more), tint = p.ink) }
            NibMenu(menu, onDismiss = { menu = false }) {
                if (state.login.isNotEmpty()) Text(stringResource(R.string.github_signed_in_as, state.login), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium, color = p.muted)
                NibMenuItem(stringResource(R.string.github_allow), NibIcons.Settings, onClick = { menu = false; context.openWeb(viewModel.installUrl) })
                NibMenuItem(stringResource(R.string.github_sign_out), NibIcons.Person, onClick = { menu = false; viewModel.signOut() })
            }
        }
    }
}

/** What is going on, or how the last thing went. */
@Composable
private fun Message(state: GitHubUiState) {
    val p = Nib.palette
    val text = state.busy ?: state.message ?: return
    val context = LocalContext.current
    val bad = state.busy == null && state.failed
    Row(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (bad) p.error.copy(alpha = 0.12f) else p.primarySoft).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, Modifier.weight(1f).testTag(GITHUB_MESSAGE_TAG).semantics { liveRegion = LiveRegionMode.Polite }, color = if (bad) p.ink else p.primaryInk)
        if (state.busy == null) state.savedUrl?.let { url -> TextButton(onClick = { context.openWeb(url) }) { Text(stringResource(R.string.github_view)) } }
    }
}

/** A step that scrolls. */
@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)

// ---- Signing in ----------------------------------------------------------------------------

@Composable
private fun Welcome(text: Int) {
    val p = Nib.palette
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        IconTile(NibIcons.Sync, size = 72.dp)
        Text(stringResource(R.string.github_welcome), style = MaterialTheme.typography.headlineSmall, color = p.ink, textAlign = TextAlign.Center)
        Text(stringResource(text), color = p.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SignIn(state: GitHubUiState, viewModel: GitHubViewModel) = Page {
    Welcome(R.string.github_welcome_text)
    Button(onClick = viewModel::signIn, enabled = state.busy == null, modifier = Modifier.align(Alignment.CenterHorizontally).height(48.dp)) { Text(stringResource(R.string.github_sign_in)) }
    Text(stringResource(R.string.github_sign_in_note), style = MaterialTheme.typography.bodySmall, color = Nib.palette.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Code(state: GitHubUiState, viewModel: GitHubViewModel) = Page {
    val code = state.code ?: return@Page
    val p = Nib.palette
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.github_code_title), style = MaterialTheme.typography.titleLarge, color = p.ink, textAlign = TextAlign.Center)
        SelectionContainer {
            Text(
                code.userCode,
                Modifier.clip(RoundedCornerShape(16.dp)).background(p.primarySoft).padding(horizontal = 24.dp, vertical = 14.dp),
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                color = p.primaryInk,
            )
        }
        Button(onClick = { context.copy(code.userCode); context.openWeb(code.url) }, modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.github_copy_open)) }
        Text(stringResource(R.string.github_code_text, code.url.removePrefix("https://")), color = p.muted, textAlign = TextAlign.Center)
        Text(stringResource(R.string.github_code_warning), style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center)
        TextButton(onClick = viewModel::cancelSignIn) { Text(stringResource(R.string.cancel)) }
    }
}

// ---- Choosing a place ----------------------------------------------------------------------

@Composable
private fun Repositories(state: GitHubUiState, viewModel: GitHubViewModel) {
    val p = Nib.palette
    val context = LocalContext.current
    val all = state.repositories
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        StepTitle(stringResource(R.string.github_choose_repository))
        if (all != null && all.size > SEARCH_FROM) {
            OutlinedTextField(query, onValueChange = { query = it }, singleLine = true, label = { Text(stringResource(R.string.github_search)) }, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag(GITHUB_SEARCH_TAG))
        }
        if (all?.isEmpty() == true && state.busy == null) Text(stringResource(R.string.github_no_repositories), Modifier.padding(vertical = 12.dp), color = p.ink)
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(all.orEmpty().filter { it.fullName.contains(query.trim(), ignoreCase = true) }, key = { it.fullName }) { repo ->
                NibRow(
                    title = repo.fullName.substringAfter('/'),
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = state.busy == null, role = Role.Button) { viewModel.openRepository(repo) },
                    detail = stringResource(if (repo.private) R.string.github_private else R.string.github_public, repo.fullName.substringBefore('/')),
                    tile = { IconTile(NibIcons.Folder) },
                    trailing = { Icon(NibIcons.ChevronRight, contentDescription = null, tint = p.muted) },
                )
            }
        }
        Text(stringResource(R.string.github_allow_note), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodySmall, color = p.muted)
        FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { context.openWeb(viewModel.installUrl) }) { Text(stringResource(R.string.github_allow)) }
            TextButton(onClick = viewModel::loadRepositories, enabled = state.busy == null) { Text(stringResource(R.string.github_refresh)) }
        }
    }
}

@Composable
private fun Folders(state: GitHubUiState, viewModel: GitHubViewModel) {
    val at = state.browsing ?: return
    val p = Nib.palette
    var naming by remember { mutableStateOf(false) }
    if (naming) NewFolderDialog(at.entries.orEmpty(), onDone = { naming = false; viewModel.openFolder(it) }, onDismiss = { naming = false })
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        StepTitle(stringResource(R.string.github_choose_folder))
        Text(listOf(at.repo.fullName, at.folder).filter { it.isNotEmpty() }.joinToString("/").replace("/", " / "), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        LazyColumn(Modifier.weight(1f).padding(vertical = 8.dp)) {
            if (at.entries?.isEmpty() == true) item { Text(stringResource(R.string.github_empty_folder), Modifier.padding(vertical = 16.dp), color = p.muted) }
            items(at.entries.orEmpty(), key = { it.name }) { entry ->
                if (entry.folder) NibRow(
                    title = entry.name,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = state.busy == null, role = Role.Button) { viewModel.openFolder(entry.name) },
                    tile = { IconTile(NibIcons.Folder) },
                    trailing = { Icon(NibIcons.ChevronRight, contentDescription = null, tint = p.muted) },
                ) else Text(entry.name, Modifier.padding(start = 66.dp, top = 6.dp, bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = p.muted)
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = viewModel::useFolder, enabled = at.entries != null) { Text(stringResource(R.string.github_use_folder)) }
            OutlinedButton(onClick = { naming = true }, enabled = at.entries != null && state.busy == null) { Text(stringResource(R.string.github_new_folder)) }
        }
    }
}

@Composable
private fun StepTitle(text: String) = Text(text, Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = Nib.palette.ink)

@Composable
private fun NewFolderDialog(there: List<RepoEntry>, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val taken = there.any { !it.folder && it.name == name }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.github_new_folder)) },
        text = {
            OutlinedTextField(
                name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.folder_name)) },
                isError = name.isNotEmpty() && !RepoNames.isValid(name) || taken,
                supportingText = { Text(stringResource(R.string.github_new_folder_note)) },
                modifier = Modifier.testTag(GITHUB_FOLDER_TAG),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = RepoNames.isValid(name) && !taken) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---- The place, and Save -------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Place(state: GitHubUiState, viewModel: GitHubViewModel) = Page {
    val place = state.place ?: return@Page
    val p = Nib.palette
    val idle = state.busy == null
    var branchMenu by remember { mutableStateOf(false) }
    NibGroup(stringResource(R.string.github_where)) {
        NibRow(
            title = place.repo.substringAfter('/'),
            detail = place.folder.ifEmpty { stringResource(R.string.github_top_folder) }.replace("/", " / "),
            tile = { IconTile(NibIcons.Folder) },
            trailing = { TextButton(onClick = viewModel::chooseRepository, enabled = idle) { Text(stringResource(R.string.github_change)) } },
        )
        Box {
            NibRow(
                title = stringResource(R.string.github_branch, place.branch),
                tile = { IconTile(NibIcons.Sync) },
                trailing = {
                    val label = stringResource(R.string.github_change_branch)
                    TextButton(onClick = { branchMenu = true; viewModel.loadBranches() }, enabled = idle) { Text(label) }
                },
            )
            Box(Modifier.align(Alignment.BottomEnd)) {
                NibMenu(branchMenu && state.branches != null, onDismiss = { branchMenu = false }) {
                    state.branches.orEmpty().forEach { name ->
                        NibMenuItem(name, NibIcons.Sync, onClick = { branchMenu = false; viewModel.setBranch(name) }, chosen = name == place.branch)
                    }
                }
            }
        }
    }
    OutlinedTextField(
        place.name,
        onValueChange = viewModel::setName,
        enabled = idle,
        singleLine = true,
        label = { Text(stringResource(R.string.github_name)) },
        isError = !RepoNames.isValid(place.name),
        supportingText = if (RepoNames.isValid(place.name)) null else { { Text(stringResource(R.string.github_name_invalid)) } },
        modifier = Modifier.fillMaxWidth().testTag(GITHUB_NAME_TAG),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.github_formats), style = MaterialTheme.typography.labelLarge, color = p.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NibChip(stringResource(R.string.github_pdf), NibIcons.PdfFile, SaveFormat.PDF in place.formats) { viewModel.toggle(SaveFormat.PDF) }
            NibChip(stringResource(R.string.github_latex), NibIcons.TexProject, SaveFormat.LATEX in place.formats) { viewModel.toggle(SaveFormat.LATEX) }
            NibChip(stringResource(R.string.github_markdown), NibIcons.MarkdownFile, SaveFormat.MARKDOWN in place.formats) { viewModel.toggle(SaveFormat.MARKDOWN) }
        }
        Text(savesAs(place), style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
    if (idle) {
        Button(onClick = viewModel::save, enabled = state.canSave, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.github_save)) }
    } else {
        OutlinedButton(onClick = viewModel::stopAndSay, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.github_stop)) }
    }
    place.savedAt?.let {
        val now = System.currentTimeMillis()
        val ago = if (now - it < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.edited_just_now) else DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS).toString()
        Text(stringResource(R.string.github_last_saved, ago), style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
}

/** The files a save makes, in words. */
@Composable
private fun savesAs(place: SavePlace): String {
    if (place.formats.isEmpty()) return stringResource(R.string.github_no_format)
    val names = SaveFormat.entries.filter { it in place.formats }.map {
        when (it) {
            SaveFormat.PDF -> "${place.name}.pdf"
            SaveFormat.LATEX -> stringResource(R.string.github_as_folder, place.name)
            SaveFormat.MARKDOWN -> "${place.name}.md"
        }
    }
    return stringResource(R.string.github_saves_as, names.joinToString(", "))
}

@Composable
private fun ConflictDialog(files: List<String>, viewModel: GitHubViewModel) {
    val p = Nib.palette
    AlertDialog(
        onDismissRequest = viewModel::dismissConflicts,
        title = { Text(pluralStringResource(R.plurals.github_conflict_title, files.size, files.size)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.github_conflict_text))
                Spacer(Modifier.height(4.dp))
                files.take(SHOWN).forEach { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = p.ink) }
                if (files.size > SHOWN) Text(stringResource(R.string.github_conflict_more, files.size - SHOWN), style = MaterialTheme.typography.bodySmall, color = p.muted)
                Spacer(Modifier.height(8.dp))
                Choice(R.string.github_keep_both, R.string.github_keep_both_text, NibIcons.Copy) { viewModel.resolve(ConflictChoice.KEEP_BOTH) }
                Choice(R.string.github_use_mine, R.string.github_use_mine_text, NibIcons.Edit) { viewModel.resolve(ConflictChoice.USE_MINE) }
                Choice(R.string.github_use_theirs, R.string.github_use_theirs_text, NibIcons.Sync) { viewModel.resolve(ConflictChoice.USE_THEIRS) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = viewModel::dismissConflicts) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Choice(title: Int, detail: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) = NibRow(
    title = stringResource(title),
    modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick),
    detail = stringResource(detail),
    tile = { IconTile(icon) },
)

// ---- Plumbing ------------------------------------------------------------------------------

private val SIGNED_IN = setOf(GitHubStep.REPOSITORIES, GitHubStep.FOLDERS, GitHubStep.PLACE)

/** A list longer than this gets a search field. */
private const val SEARCH_FROM = 8

/** Files named in the question about conflicts. */
private const val SHOWN = 5

private fun Context.openWeb(url: String) = try {
    startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
} catch (_: ActivityNotFoundException) {
    // No browser: the address is on the screen.
}

private fun Context.copy(code: String) = getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.github_title), code))
