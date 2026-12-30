package io.github.iamthebarrow.nibtexa.notebook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.ui.theme.Nib

/**
 * In place of a page that was opening when the app crashed (Phase 38): what happened, and what can be done. Nothing of the page is drawn,
 * and the booklet's other pages work as ever.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeldPage(state: NotebookUiState, viewModel: NotebookViewModel, onBackup: () -> Unit, modifier: Modifier = Modifier) {
    val p = Nib.palette
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp).testTag(HELD_PAGE_TAG),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.held_page_title), style = MaterialTheme.typography.titleLarge, color = p.ink, textAlign = TextAlign.Center)
        Text(stringResource(R.string.held_page_text), style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 560.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = viewModel::openHeldPage, colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)) { Text(stringResource(R.string.held_page_open)) }
            OutlinedButton(onClick = onBackup, enabled = !state.exporting) { Text(stringResource(R.string.backup_menu)) }
            // A booklet's only page is on its own already.
            if (state.pageCount > 1) OutlinedButton(onClick = viewModel::moveHeldPage) { Text(stringResource(R.string.held_page_move)) }
        }
    }
}

/** Said once, when the app starts after a crash (Phase 38). */
@Composable
fun CrashDialog(notice: CrashNotice, viewModel: NotebookViewModel) {
    val title = notice.bookletTitle
    AlertDialog(
        onDismissRequest = viewModel::dismissCrashNotice,
        title = { Text(stringResource(R.string.crash_title)) },
        text = { Text(if (title != null) stringResource(R.string.crash_page_text, notice.pageNumber, title) else stringResource(R.string.crash_library_text)) },
        confirmButton = {
            if (title != null) {
                TextButton(onClick = viewModel::goToHeldPage) { Text(stringResource(R.string.crash_page_go)) }
            } else {
                TextButton(onClick = viewModel::showCovers) { Text(stringResource(R.string.crash_library_show)) }
            }
        },
        dismissButton = { TextButton(onClick = viewModel::dismissCrashNotice) { Text(stringResource(if (title != null) R.string.close else R.string.crash_library_keep)) } },
    )
}

const val HELD_PAGE_TAG = "held_page"
