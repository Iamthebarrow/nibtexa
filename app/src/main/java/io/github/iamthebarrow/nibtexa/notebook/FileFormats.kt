package io.github.iamthebarrow.nibtexa.notebook

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.ui.theme.IconTile
import io.github.iamthebarrow.nibtexa.ui.theme.Nib
import io.github.iamthebarrow.nibtexa.ui.theme.NibIcons
import io.github.iamthebarrow.nibtexa.ui.theme.NibRow

/** What a format belongs to, which gives its icon a colour (Phase 41). */
enum class FormatFamily { LATEX, MARKDOWN, PDF }

/** The colours of [family]'s icons: the drawing, and the tile behind it. */
@Composable
internal fun formatColors(family: FormatFamily): Pair<Color, Color> {
    val p = Nib.palette
    return when (family) {
        FormatFamily.LATEX -> p.primaryInk to p.primarySoft
        FormatFamily.MARKDOWN -> p.math to p.mathChip
        FormatFamily.PDF -> p.accent to p.accent.copy(alpha = 0.16f)
    }
}

/** A format as [FormatDialog] lists it. */
interface Format {
    val icon: ImageVector
    val family: FormatFamily
    val title: Int
    val description: Int
}

/**
 * The formats a booklet can be exported to (Phases 18 and 20): the Export button lists them, and the
 * chosen one opens the system "Save as" dialog. A new format is one more entry here.
 */
enum class ExportFormat(override val icon: ImageVector, override val family: FormatFamily, @StringRes override val title: Int, @StringRes override val description: Int, val extension: String, val mimeType: String) : Format {
    PDF(NibIcons.PdfFile, FormatFamily.PDF, R.string.format_pdf, R.string.format_pdf_description, "pdf", "application/pdf"),
    LATEX(NibIcons.TexProject, FormatFamily.LATEX, R.string.format_latex_zip, R.string.format_latex_zip_export, "zip", "application/zip"),
    MARKDOWN(NibIcons.MarkdownProject, FormatFamily.MARKDOWN, R.string.format_markdown_zip, R.string.format_markdown_zip_export, "zip", "application/zip"),
    ANNOTATED_PDF(NibIcons.PdfInk, FormatFamily.PDF, R.string.format_annotated_pdf, R.string.format_annotated_pdf_description, "pdf", "application/pdf"),
}

/**
 * The formats a booklet can be imported from (Phases 18 and 20): the Import button lists them, and the
 * chosen one opens the system file picker with [mimeTypes]. A new format is one more entry here.
 */
enum class ImportFormat(override val icon: ImageVector, override val family: FormatFamily, @StringRes override val title: Int, @StringRes override val description: Int, val mimeTypes: Array<String>) : Format {
    LATEX_FILE(NibIcons.TexFile, FormatFamily.LATEX, R.string.format_tex, R.string.format_tex_import, arrayOf("text/*", "application/x-tex", "application/x-latex", "application/octet-stream")),
    LATEX_PROJECT(NibIcons.TexProject, FormatFamily.LATEX, R.string.format_latex_zip, R.string.format_latex_zip_import, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")),
    MARKDOWN_FILE(NibIcons.MarkdownFile, FormatFamily.MARKDOWN, R.string.format_markdown, R.string.format_markdown_import, arrayOf("text/markdown", "text/x-markdown", "text/*", "application/octet-stream")),
    MARKDOWN_PROJECT(NibIcons.MarkdownProject, FormatFamily.MARKDOWN, R.string.format_markdown_zip, R.string.format_markdown_zip_import, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")),
    PDF_PAGES(NibIcons.PdfInk, FormatFamily.PDF, R.string.format_pdf_pages, R.string.format_pdf_pages_import, arrayOf("application/pdf")),
}

/** What an import made: the new booklet's title, its pages, and what was dropped or simplified. */
data class ImportReport(val title: String, val pages: Int, val warnings: List<String>)

/** A list of formats to choose from, each with what it is for; choosing one closes the dialog. */
@Composable
fun FormatDialog(title: String, formats: List<Format>, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).testTag(FORMAT_DIALOG_TAG)) {
                formats.forEachIndexed { i, format ->
                    val name = stringResource(format.title)
                    val (tint, soft) = formatColors(format.family)
                    NibRow(
                        title = name,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = name) { onPick(i) },
                        detail = stringResource(format.description),
                        tile = { IconTile(format.icon, tint, soft, size = 44.dp) },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** What the last import left out or simplified, after it opened the new booklet. */
@Composable
fun ImportReportDialog(report: ImportReport, onDismiss: () -> Unit) {
    val p = Nib.palette
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_done_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(androidx.compose.ui.res.pluralStringResource(R.plurals.import_done, report.pages, report.title, report.pages), style = MaterialTheme.typography.bodyMedium, color = p.ink)
                if (report.warnings.isEmpty()) {
                    Text(stringResource(R.string.import_nothing_dropped), style = MaterialTheme.typography.bodySmall, color = p.muted)
                } else {
                    Text(stringResource(R.string.import_dropped), style = MaterialTheme.typography.labelLarge, color = p.muted)
                    report.warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = p.ink) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

const val FORMAT_DIALOG_TAG = "format_dialog"
