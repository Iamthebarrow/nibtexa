package io.github.iamthebarrow.nibtexa.notebook

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.model.capture.PenButtonAction
import io.github.iamthebarrow.nibtexa.core.model.capture.PenButtons
import io.github.iamthebarrow.nibtexa.licences.LicencesActivity
import io.github.iamthebarrow.nibtexa.ui.theme.IconTile
import io.github.iamthebarrow.nibtexa.ui.theme.Nib
import io.github.iamthebarrow.nibtexa.ui.theme.NibGroup
import io.github.iamthebarrow.nibtexa.ui.theme.NibIcons
import io.github.iamthebarrow.nibtexa.ui.theme.NibRow

const val SETTINGS_TAG = "settings"

/**
 * What applies to the whole app, not to one booklet (Phase 29): the same from the library and from an open booklet, so that
 * neither menu has to hold it.
 */
@Composable
fun SettingsPanel(state: NotebookUiState, viewModel: NotebookViewModel, onDismiss: () -> Unit) {
    val p = Nib.palette
    val context = LocalContext.current
    var choosingButton by remember { mutableStateOf<PenButtonChoice?>(null) }
    choosingButton?.let { choice ->
        PenButtonDialog(
            title = stringResource(choice.title),
            current = choice.current(state.penButtons),
            onChoose = {
                viewModel.setPenButtons(choice.with(state.penButtons, it))
                choosingButton = null
            },
            onDismiss = { choosingButton = null },
        )
    }
    val pickModelFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        tree?.let(viewModel::importModel)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.padding(16.dp)) {
        // Side by side where there is room, so that a tablet shows all of it at once.
        val wide = maxWidth >= TWO_COLUMNS
        Column(Modifier.widthIn(max = if (wide) 880.dp else 560.dp).clip(RoundedCornerShape(24.dp)).background(p.surface).padding(20.dp).testTag(SETTINGS_TAG)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge, color = p.ink, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(NibIcons.Close, contentDescription = stringResource(R.string.close), tint = p.ink) }
            }
            val first: @Composable () -> Unit = {
                NibGroup(stringResource(R.string.settings_you)) {
                    AuthorRow(state, viewModel)
                }
                NibGroup(stringResource(R.string.settings_writing)) {
                    SettingSwitch(NibIcons.Region, stringResource(R.string.auto_regions), state.autoRegions, viewModel::setAutoRegions)
                    SettingSwitch(NibIcons.Angle, stringResource(R.string.snap_shapes), state.snapShapes, viewModel::setSnapShapes)
                    SettingSwitch(NibIcons.Share, stringResource(R.string.clipboard_system), state.systemClipboard, viewModel::setSystemClipboard)
                }
                NibGroup(stringResource(R.string.settings_pen)) {
                    PenButtonChoice.entries.forEach { choice ->
                        val action = choice.current(state.penButtons)
                        SettingRow(
                            choice.icon,
                            stringResource(choice.title),
                            stringResource(penButtonLabel(action)),
                            trailing = { Icon(penButtonIcon(action), contentDescription = null, tint = p.muted, modifier = Modifier.size(22.dp)) },
                        ) { choosingButton = choice }
                    }
                }
            }
            val second: @Composable () -> Unit = {
                NibGroup(stringResource(R.string.settings_recognition)) {
                    ModelRow(state, viewModel)
                    SettingRow(NibIcons.Load, stringResource(R.string.model_import), stringResource(R.string.model_import_about)) { pickModelFolder.launch(null) }
                    if (state.handwritingReady == true) {
                        HandwritingReadyRow()
                    } else {
                        SettingRow(NibIcons.TextPen, stringResource(R.string.handwriting_download), enabled = !state.downloadingHandwriting) { viewModel.downloadHandwriting() }
                    }
                }
                NibGroup(stringResource(R.string.settings_backup)) {
                    BackupRow(state, viewModel)
                }
                NibGroup(stringResource(R.string.settings_about)) {
                    SettingRow(NibIcons.Help, stringResource(R.string.intro_again)) {
                        onDismiss()
                        viewModel.showIntroduction()
                    }
                    SettingRow(NibIcons.Licence, stringResource(R.string.licences_title)) { context.startActivity(LicencesActivity.intent(context)) }
                }
            }
            val gap = Arrangement.spacedBy(16.dp)
            if (wide) {
                Row(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = gap) {
                    Column(Modifier.weight(1f), verticalArrangement = gap) { first() }
                    Column(Modifier.weight(1f), verticalArrangement = gap) { second() }
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = gap) {
                    first()
                    second()
                }
            }
        }
        }
    }
}

private val TWO_COLUMNS = 760.dp

// The rows below are in the introduction too (Phase 42), so each has its own dialogs.

@Composable
internal fun AuthorRow(state: NotebookUiState, viewModel: NotebookViewModel) {
    var authorDialog by remember { mutableStateOf(false) }
    if (authorDialog) {
        var name by remember { mutableStateOf(state.appAuthor) }
        AlertDialog(
            onDismissRequest = { authorDialog = false },
            title = { Text(stringResource(R.string.author_app_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.author_app_text), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text(stringResource(R.string.author_name)) })
                }
            },
            confirmButton = { TextButton(onClick = { authorDialog = false; viewModel.setAppAuthor(name) }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { authorDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    SettingRow(NibIcons.Person, stringResource(R.string.author_name_menu), state.appAuthor.ifEmpty { null }) { authorDialog = true }
}

@Composable
internal fun ModelRow(state: NotebookUiState, viewModel: NotebookViewModel) {
    var modelTerms by remember { mutableStateOf(false) }
    if (modelTerms) {
        ModelTermsDialog(
            tightMemoryGb = viewModel.tightMemoryForModel(),
            onDownload = {
                modelTerms = false
                viewModel.downloadModel()
            },
            onDismiss = { modelTerms = false },
        )
    }
    if (state.askModelMobile) {
        AlertDialog(
            onDismissRequest = viewModel::cancelModelMobile,
            title = { Text(stringResource(R.string.model_download)) },
            text = { Text(stringResource(R.string.model_download_mobile)) },
            confirmButton = { TextButton(onClick = { viewModel.downloadModel(allowMobileData = true) }) { Text(stringResource(R.string.model_download_go)) } },
            dismissButton = { TextButton(onClick = viewModel::cancelModelMobile) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val downloading = state.modelDownload
    when {
        downloading != null -> SettingRow(NibIcons.MathPen, stringResource(R.string.model_download_running, downloading), stringResource(R.string.model_download_stop)) { viewModel.stopModelDownload() }
        state.modelInstalled -> ReadyRow(NibIcons.MathPen, stringResource(R.string.model_ready_title), stringResource(R.string.model_download_installed))
        else -> SettingRow(NibIcons.MathPen, stringResource(R.string.model_download), stringResource(R.string.model_download_size)) { modelTerms = true }
    }
}

@Composable
internal fun HandwritingReadyRow() = ReadyRow(NibIcons.TextPen, stringResource(R.string.handwriting_ready_title), stringResource(R.string.handwriting_downloaded))

@Composable
internal fun BackupRow(state: NotebookUiState, viewModel: NotebookViewModel) {
    val pickBackupFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) viewModel.setAutoBackupFolder(tree)
    }
    val folder = state.autoBackupFolder
    if (folder == null) {
        SettingRow(NibIcons.Backup, stringResource(R.string.auto_backup_on), stringResource(R.string.auto_backup_about)) { pickBackupFolder.launch(null) }
    } else {
        val last = state.lastAutoBackup.takeIf { it > 0L }?.let { java.text.DateFormat.getDateInstance().format(java.util.Date(it)) }
        SettingRow(NibIcons.Backup, stringResource(R.string.auto_backup_off), last?.let { stringResource(R.string.auto_backup_last, it) } ?: stringResource(R.string.auto_backup_pending)) { viewModel.setAutoBackupFolder(null) }
    }
}

/** The source of the math model and its terms, with a warning first if it would be heavy for this tablet (Phase 34). */
@Composable
internal fun ModelTermsDialog(tightMemoryGb: Float?, onDownload: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.model_download)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (tightMemoryGb != null) {
                    Text(stringResource(R.string.model_download_low_memory, tightMemoryGb), color = MaterialTheme.colorScheme.error)
                }
                Text(stringResource(R.string.model_download_terms, io.github.iamthebarrow.nibtexa.recognition.ModelDownloader.SOURCE))
            }
        },
        confirmButton = { TextButton(onClick = onDownload) { Text(stringResource(R.string.model_download_go)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The two rows for a pen's buttons (Phase 34). */
private enum class PenButtonChoice(val title: Int, val icon: ImageVector, val current: (PenButtons) -> PenButtonAction, val with: (PenButtons, PenButtonAction) -> PenButtons) {
    MAIN(R.string.pen_button_main, NibIcons.PenButton, PenButtons::main, { buttons, action -> buttons.copy(main = action) }),
    SECOND(R.string.pen_button_second, NibIcons.PenButtonSecond, PenButtons::second, { buttons, action -> buttons.copy(second = action) }),
}

private fun penButtonLabel(action: PenButtonAction) = when (action) {
    PenButtonAction.ERASER -> R.string.pen_button_eraser
    PenButtonAction.LASSO -> R.string.pen_button_lasso
    PenButtonAction.MOVE -> R.string.pen_button_move
    PenButtonAction.SCRATCH -> R.string.pen_button_scratch
    PenButtonAction.NOTHING -> R.string.pen_button_nothing
}

private fun penButtonIcon(action: PenButtonAction) = when (action) {
    PenButtonAction.ERASER -> NibIcons.Eraser
    PenButtonAction.LASSO -> NibIcons.Lasso
    PenButtonAction.MOVE -> NibIcons.Move
    PenButtonAction.SCRATCH -> NibIcons.ScratchPen
    PenButtonAction.NOTHING -> NibIcons.Nothing
}

@Composable
private fun PenButtonDialog(title: String, current: PenButtonAction, onChoose: (PenButtonAction) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(stringResource(R.string.pen_button_about), style = MaterialTheme.typography.bodyMedium)
                PenButtonAction.entries.forEach { action ->
                    NibRow(
                        title = stringResource(penButtonLabel(action)),
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).selectable(action == current, role = Role.RadioButton) { onChoose(action) },
                        tile = { IconTile(penButtonIcon(action)) },
                        trailing = { RadioButton(selected = action == current, onClick = null) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, detail: String? = null, enabled: Boolean = true, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    NibRow(title, Modifier.clickable(enabled = enabled, onClick = onClick), detail, enabled, tile = { IconTile(icon) }, trailing = trailing)
}

/** Something that is here and working, with nothing to tap. */
@Composable
private fun ReadyRow(icon: ImageVector, title: String, detail: String) {
    NibRow(title, detail = detail, tile = { IconTile(icon) }, trailing = { Icon(NibIcons.Check, contentDescription = null, tint = Nib.palette.drawing) })
}

@Composable
internal fun SettingSwitch(icon: ImageVector, title: String, checked: Boolean, onChange: (Boolean) -> Unit, detail: String? = null) {
    NibRow(
        title,
        Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        detail,
        tile = { IconTile(icon) },
        trailing = { Switch(checked = checked, onCheckedChange = null) },
    )
}
