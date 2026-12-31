package io.github.iamthebarrow.nibtexa.notebook

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.export.BackupCard
import io.github.iamthebarrow.nibtexa.ui.theme.IconTile
import io.github.iamthebarrow.nibtexa.ui.theme.Nib
import io.github.iamthebarrow.nibtexa.ui.theme.NibIcons

/** The reminder about backups to show now (Phase 47): only over the library, with nothing else going on in it. */
internal fun backupCardNow(state: NotebookUiState): BackupCard? = state.backupCard.takeIf {
    state.introduction == Introduction.NONE && state.screen == Screen.LIBRARY && state.peek == null && state.searchResults == null
}

/** Asks for the folder automatic backups go to, and turns them on. */
@Composable
internal fun rememberBackupFolderPicker(viewModel: NotebookViewModel): () -> Unit {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) viewModel.setAutoBackupFolder(tree)
    }
    return { pick.launch(null) }
}

/** Asks where to save a backup of the whole library, meant for somewhere off the tablet. */
@Composable
internal fun rememberCopySaver(viewModel: NotebookViewModel): () -> Unit {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) viewModel.exportBackup(uri, elsewhere = true)
    }
    return { save.launch(viewModel.backupFileName()) }
}

/** Reminds about backups, over the bottom of the library (Phase 47). It stays until it is answered. */
@Composable
internal fun BackupReminderCard(card: BackupCard, busy: Boolean, viewModel: NotebookViewModel) {
    val p = Nib.palette
    val pickFolder = rememberBackupFolderPicker(viewModel)
    val saveCopy = rememberCopySaver(viewModel)
    val turnOn = card == BackupCard.TURN_ON
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = p.surface,
        border = BorderStroke(1.dp, p.line),
        shadowElevation = 8.dp,
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag(BACKUP_CARD_TAG),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(NibIcons.Backup, size = 44.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(stringResource(if (turnOn) R.string.backup_card_on_title else R.string.backup_card_copy_title), style = MaterialTheme.typography.titleSmall, color = p.ink)
                    Text(stringResource(if (turnOn) R.string.backup_card_on else R.string.backup_card_copy), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { viewModel.setBackupReminders(false) }) { Text(stringResource(R.string.backup_card_never)) }
                TextButton(onClick = viewModel::putOffBackupCard) { Text(stringResource(R.string.not_now)) }
                TextButton(onClick = if (turnOn) pickFolder else saveCopy, enabled = !busy) { Text(stringResource(if (turnOn) R.string.backup_card_on_go else R.string.backup_card_copy_go)) }
            }
        }
    }
}

const val BACKUP_CARD_TAG = "backup-card"
