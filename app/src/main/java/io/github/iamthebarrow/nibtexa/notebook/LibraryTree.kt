package io.github.iamthebarrow.nibtexa.notebook

import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.storage.BookletSummary
import io.github.iamthebarrow.nibtexa.storage.FolderSummary
import io.github.iamthebarrow.nibtexa.ui.theme.Nib
import io.github.iamthebarrow.nibtexa.ui.theme.NibIcons

/**
 * The library as a folder tree (Phase 39): folders that unfold in place, then the booklets in none, all by name. It draws no pages,
 * so opening it needs no crash note.
 */
@Composable
fun LibraryTree(state: NotebookUiState, viewModel: NotebookViewModel, compact: Boolean, gutter: Dp) {
    val folders = remember(state.folders) { state.folders.sortedWith(compareBy(BY_NAME) { it.name }) }
    // A booklet whose folder is gone is at the top level, as on the cards.
    val booklets = remember(state.library, state.folders) {
        val ids = state.folders.mapTo(HashSet()) { it.id }
        state.library.sortedWith(compareBy(BY_NAME) { it.title }).groupBy { b -> b.folderId?.takeIf(ids::contains) }
    }
    LazyColumn(Modifier.fillMaxSize().testTag(TREE_TAG), contentPadding = PaddingValues(start = gutter - 8.dp, end = gutter - 8.dp, top = 4.dp, bottom = 32.dp)) {
        for (folder in folders) {
            val open = folder.id in state.openBranches
            item(key = folder.id) { FolderRow(folder, open, viewModel, Modifier.animateItem()) }
            if (!open) continue
            val inside = booklets[folder.id].orEmpty()
            items(inside, key = { it.id }) { BookletRow(it, depth = 1, compact, viewModel, Modifier.animateItem()) }
            if (inside.isEmpty()) item(key = "empty_${folder.id}") {
                Text(
                    stringResource(R.string.tree_folder_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Nib.palette.muted,
                    modifier = Modifier.animateItem().padding(start = ROW_START + INDENT + MARK, top = 10.dp, bottom = 14.dp),
                )
            }
        }
        items(booklets[null].orEmpty(), key = { it.id }) { BookletRow(it, depth = 0, compact, viewModel, Modifier.animateItem()) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRow(folder: FolderSummary, open: Boolean, viewModel: NotebookViewModel, modifier: Modifier) {
    val p = Nib.palette
    var menu by remember { mutableStateOf(false) }
    val count = pluralStringResource(R.plurals.booklet_count, folder.bookletCount, folder.bookletCount)
    val description = stringResource(R.string.folder_card, folder.name, count)
    val folded = stringResource(if (open) R.string.tree_folder_open else R.string.tree_folder_closed)
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = { viewModel.setBranchOpen(folder.id, !open) }, onLongClick = { menu = true }, onLongClickLabel = stringResource(R.string.more))
                .semantics { contentDescription = description; stateDescription = folded }
                .testTag(folderTag(folder.id))
                .heightIn(min = 52.dp).padding(horizontal = ROW_START, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(INDENT)) { Icon(if (open) NibIcons.ChevronDown else NibIcons.ChevronRight, contentDescription = null, tint = p.muted, modifier = Modifier.size(20.dp)) }
            Box(Modifier.width(MARK)) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(p.cover(folder.cover)), contentAlignment = Alignment.Center) {
                    Icon(NibIcons.Folder, contentDescription = null, tint = p.ink, modifier = Modifier.size(20.dp))
                }
            }
            Text(folder.name, style = MaterialTheme.typography.titleMedium, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(16.dp))
            Text(count, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1)
        }
        FolderMenu(folder, viewModel, menu) { menu = false }
    }
}

/** A booklet, [depth] folders in. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookletRow(booklet: BookletSummary, depth: Int, compact: Boolean, viewModel: NotebookViewModel, modifier: Modifier) {
    val p = Nib.palette
    val edited = editedText(booklet)
    val pages = pluralStringResource(R.plurals.booklet_pages, booklet.pageCount, booklet.pageCount)
    val waiting = if (booklet.pending > 0) pluralStringResource(R.plurals.to_confirm, booklet.pending, booklet.pending) else null
    val description = stringResource(R.string.booklet_card, booklet.title, pages, edited) + (waiting?.let { ", $it" } ?: "")
    val title = @Composable { m: Modifier -> Text(booklet.title, style = MaterialTheme.typography.bodyLarge, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = m) }
    val details = @Composable { Text("$pages · $edited", style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = { viewModel.openBooklet(booklet.id) }, onLongClick = { viewModel.peek(booklet) }, onLongClickLabel = stringResource(R.string.preview_hold))
                .semantics { contentDescription = description }
                .heightIn(min = 48.dp).padding(horizontal = ROW_START, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Lined up under the folders' names, one step in for each folder it is in.
            Spacer(Modifier.width(INDENT * (depth + 1)))
            Box(Modifier.width(MARK), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.padding(start = 4.dp).size(22.dp, 28.dp).clip(RoundedCornerShape(4.dp)).background(p.cover(booklet.cover)).border(1.dp, p.line, RoundedCornerShape(4.dp)))
            }
            if (compact) {
                Column(Modifier.weight(1f)) { title(Modifier); details() }
            } else {
                title(Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(16.dp))
                details()
            }
            if (waiting != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    waiting,
                    style = MaterialTheme.typography.labelMedium,
                    color = p.onPrimary,
                    maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(p.primary).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** Cards or the tree. */
@Composable
fun ViewChoice(tree: Boolean, onChange: (Boolean) -> Unit) {
    val p = Nib.palette
    Row(Modifier.selectableGroup().clip(RoundedCornerShape(14.dp)).border(1.dp, p.line, RoundedCornerShape(14.dp))) {
        val choice = @Composable { icon: ImageVector, label: String, value: Boolean ->
            Box(
                Modifier.size(48.dp).background(if (tree == value) p.primarySoft else p.surface)
                    .selectable(selected = tree == value, role = Role.RadioButton) { onChange(value) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, tint = if (tree == value) p.primaryInk else p.muted, modifier = Modifier.size(22.dp)) }
        }
        choice(NibIcons.Cards, stringResource(R.string.view_cards), false)
        choice(NibIcons.Tree, stringResource(R.string.view_tree), true)
    }
}

/** By name as people count: "Lecture 2" before "Lecture 10", and capitals don't matter. */
private val BY_NAME: Comparator<String> = Collator.getInstance().apply { (this as? RuleBasedCollator)?.numericCollation = true }.let { c -> Comparator { a, b -> c.compare(a, b) } }

const val TREE_TAG = "library_tree"
private val ROW_START = 8.dp
private val INDENT = 28.dp
private val MARK = 44.dp
