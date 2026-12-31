package io.github.iamthebarrow.nibtexa.notebook

import android.animation.ValueAnimator
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.model.notebook.Sheet
import io.github.iamthebarrow.nibtexa.ink.TypedMath
import io.github.iamthebarrow.nibtexa.ink.TypedRegionsView
import io.github.iamthebarrow.nibtexa.ink.typedContent
import io.github.iamthebarrow.nibtexa.ink.typedMaths
import io.github.iamthebarrow.nibtexa.storage.BookletSummary
import io.github.iamthebarrow.nibtexa.ui.theme.Nib
import io.github.iamthebarrow.nibtexa.ui.theme.NibIcons
import io.github.iamthebarrow.nibtexa.ui.theme.entrance
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * A booklet held in the library (Phase 40): its pages enlarged, one after another, with what can be done with it in bubbles beside
 * them in a wide window and below them in a tall one. A swipe turns the page and stops the slide show; a tap opens the booklet there.
 */
@Composable
fun BookletPreview(peek: BookletPeek, viewModel: NotebookViewModel, onAction: (BookletAction) -> Unit, onMove: (String) -> Unit) {
    val booklet = peek.booklet
    val open = { pageId: String? -> viewModel.dismissPeek(); viewModel.openBooklet(booklet.id, if (pageId == null) peek.hit else null, landOn = pageId) }
    val act = { action: () -> Unit -> { viewModel.dismissPeek(); action() } }
    SlideShow(peek, viewModel, stringResource(R.string.preview_held), onPage = { open(it) }) { m ->
        Bubble(0, stringResource(R.string.preview_open), NibIcons.Reading, m, strong = true) { open(null) }
        Bubble(1, stringResource(R.string.rename_booklet), NibIcons.Edit, m, onClick = act { onAction(BookletAction.Rename(booklet.id)) })
        Bubble(2, stringResource(R.string.cover_colour), null, m, dot = Nib.palette.cover(booklet.cover), onClick = act { onAction(BookletAction.Cover(booklet.id)) })
        Bubble(3, stringResource(R.string.duplicate), NibIcons.Copy, m, onClick = act { viewModel.duplicateBooklet(booklet.id) })
        Bubble(4, stringResource(R.string.folder_move), NibIcons.Folder, m, onClick = act { onMove(booklet.id) })
        Bubble(5, stringResource(R.string.export_more), NibIcons.Export, m, onClick = act { onAction(BookletAction.Export(booklet.id)) })
        Bubble(6, stringResource(R.string.delete), NibIcons.Delete, m, danger = true, onClick = act { onAction(BookletAction.Delete(booklet.id)) })
    }
}

/**
 * A booklet in the Trash (Phase 45), to look through before it is restored or deleted for good. It can't be opened, so a tap on the page
 * stops the slide show, or starts it again.
 */
@Composable
fun TrashPreview(peek: BookletPeek, viewModel: NotebookViewModel, onDelete: (BookletSummary) -> Unit) {
    val booklet = peek.booklet
    SlideShow(peek, viewModel, stringResource(R.string.preview_held_trash), onPage = null) { m ->
        Bubble(0, stringResource(R.string.trash_restore), NibIcons.Restore, m, strong = true) { viewModel.dismissPeek(); viewModel.restoreFromTrash(booklet.id) }
        Bubble(1, stringResource(R.string.trash_delete_for_good), NibIcons.Delete, m, danger = true) { viewModel.dismissPeek(); onDelete(booklet) }
    }
}

/** The pages of [peek] one after another, with [options] beside or below. Without [onPage], a tap on the page plays or pauses. */
@Composable
private fun SlideShow(peek: BookletPeek, viewModel: NotebookViewModel, held: String, onPage: ((String) -> Unit)?, options: @Composable (Modifier) -> Unit) {
    val booklet = peek.booklet
    val slide = peek.slide
    val several = peek.pageIds.size > 1
    val context = LocalContext.current
    // It doesn't start by itself where the user has turned motion off, or is having the screen read out.
    var playing by remember(booklet.id) {
        mutableStateOf(ValueAnimator.areAnimatorsEnabled() && context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled != true)
    }
    // Captured here and not in the dialog, as it needs the activity's own window.
    val wanted = remember(slide?.page?.regions) { slide?.page?.let { typedMaths(typedContent(it)) } ?: emptyList() }
    val captured = rememberInlineMath(wanted.map { it.second }).toMap()
    val maths = remember(wanted, captured) {
        wanted.mapNotNull { (key, latex) -> captured[latex]?.let { key to TypedMath(it.bitmap, it.baseline) } }.toMap()
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val typeset = wanted.all { it.first in maths }
    LaunchedEffect(playing, slide?.index, several, typeset) {
        if (!playing || !several || slide == null) return@LaunchedEffect
        // Only in front: Android may close an app behind others at any time, which would look like a crash of the page (Phase 38).
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // A page whose maths is still being typeset waits for it a while.
            delay(if (typeset) SLIDE_MS else SLIDE_MS + TYPESET_MS)
            viewModel.turnPeek(1)
        }
    }
    // Which way the last turn by hand went; 0 for the slide show, which fades.
    var turned by remember(booklet.id) { mutableIntStateOf(0) }
    val turn = { by: Int ->
        playing = false
        turned = by
        viewModel.turnPeek(by)
    }

    val close = viewModel::dismissPeek
    val playOrPause = { turned = 0; playing = !playing }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val p = Nib.palette
        val grown = remember { Animatable(0f) }
        LaunchedEffect(Unit) { grown.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)) }
        BoxWithConstraints(
            Modifier.fillMaxSize().background(p.ground.copy(alpha = 0.94f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.cancel), onClick = close)
                .testTag(BOOKLET_PREVIEW_TAG),
            contentAlignment = Alignment.Center,
        ) {
            val beside = maxWidth > maxHeight
            val margin = if (minOf(maxWidth, maxHeight) < 480.dp) 16.dp else 32.dp
            val sheet = booklet.paper()
            val tap: PageTap? = when {
                onPage != null -> PageTap(null) { slide?.let { onPage(it.pageId) } }
                several -> PageTap(stringResource(if (playing) R.string.preview_pause else R.string.preview_play), playOrPause)
                else -> null
            }
            val label = slide?.let { stringResource(if (onPage != null) R.string.preview_page else R.string.page_position, it.index + 1, peek.pageIds.size) }.orEmpty()
            val pages = @Composable { m: Modifier ->
                PreviewPage(slide, several, label, held, sheet, maths, turned, turn, tap, m.graphicsLayer {
                    val s = 0.8f + 0.2f * grown.value
                    scaleX = s
                    scaleY = s
                    alpha = grown.value.coerceIn(0f, 1f)
                })
            }
            val caption = @Composable {
                Row(Modifier.heightIn(min = 48.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(booklet.title, style = MaterialTheme.typography.titleMedium, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (peek.pageIds.isNotEmpty()) Text(stringResource(R.string.page_position, peek.index + 1, peek.pageIds.size), style = MaterialTheme.typography.bodyMedium, color = p.muted, maxLines = 1)
                    if (several) IconButton(onClick = playOrPause) {
                        Icon(if (playing) NibIcons.Pause else NibIcons.Play, contentDescription = stringResource(if (playing) R.string.preview_pause else R.string.preview_play), tint = p.primaryInk, modifier = Modifier.size(22.dp))
                    }
                }
            }
            if (beside) {
                Row(Modifier.padding(margin), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(margin)) {
                    Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                        pages(Modifier.weight(1f, fill = false))
                        caption()
                    }
                    val gap = Arrangement.spacedBy(10.dp)
                    // A phone on its side is too short for them one above another.
                    if (this@BoxWithConstraints.maxHeight < SHORT.dp) {
                        FlowRow(Modifier.width((OPTIONS_WIDTH * 2).dp).verticalScroll(rememberScrollState()), horizontalArrangement = gap, verticalArrangement = gap, maxItemsInEachRow = 2) { options(Modifier.weight(1f)) }
                    } else {
                        Column(Modifier.width(OPTIONS_WIDTH.dp).verticalScroll(rememberScrollState()), verticalArrangement = gap) { options(Modifier.fillMaxWidth()) }
                    }
                }
            } else {
                Column(Modifier.padding(margin), horizontalAlignment = Alignment.CenterHorizontally) {
                    pages(Modifier.weight(1f, fill = false))
                    caption()
                    Spacer(Modifier.size(8.dp))
                    FlowRow(Modifier.widthIn(max = 640.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) { options(Modifier) }
                }
            }
        }
    }
}

/** What a tap on the page does; [label] says it to a screen reader. */
private class PageTap(val label: String?, val action: () -> Unit)

/** The page showing, in the sheet's shape, as large as there is room for. */
@Composable
private fun PreviewPage(slide: PeekSlide?, several: Boolean, label: String, held: String, sheet: Sheet, maths: Map<String, TypedMath>, turned: Int, onTurn: (Int) -> Unit, tap: PageTap?, modifier: Modifier) {
    val p = Nib.palette
    val shape = RoundedCornerShape(10.dp)
    var dragged by remember { mutableFloatStateOf(0f) }
    var pixels by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current.density
    // How many times the captured maths is halved, to be no more than about twice as large as it is drawn.
    val halvings = if (pixels == 0) 0 else generateSequence(TypedRegionsView.captureRatio(density, sheet.width, pixels)) { it / 2 }.takeWhile { it >= 1.9f }.count()
    val fitted = remember(maths, halvings) { maths.mapValues { (_, m) -> (0 until halvings).fold(m) { smaller, _ -> smaller.halved() } } }
    val next = stringResource(R.string.preview_next)
    val previous = stringResource(R.string.preview_previous)
    AnimatedContent(
        slide,
        modifier = modifier.aspectRatio(sheet.aspect()).onSizeChanged { pixels = it.width }.shadow(8.dp, shape).clip(shape).background(p.paper).border(1.dp, p.line, shape)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (abs(dragged) > SWIPE.dp.toPx()) onTurn(if (dragged < 0) 1 else -1) },
                ) { change, by ->
                    change.consume()
                    dragged += by
                }
            }
            // With nothing to do, it still keeps the tap from closing the preview, as one beside the page does.
            .then(if (tap != null) Modifier.clickable(enabled = slide != null, onClickLabel = tap.label, role = Role.Button, onClick = tap.action) else Modifier.pointerInput(Unit) { detectTapGestures {} })
            .semantics(mergeDescendants = true) {
                contentDescription = label
                if (several) customActions = listOf(CustomAccessibilityAction(next) { onTurn(1); true }, CustomAccessibilityAction(previous) { onTurn(-1); true })
            }
            .testTag(BOOKLET_PREVIEW_PAGE_TAG),
        // The old page stays under the new one, so the paper doesn't flicker between them.
        transitionSpec = {
            val enter = fadeIn(tween(FADE_MS))
            (if (turned == 0) enter else enter + slideInHorizontally(tween(FADE_MS)) { it / 3 * turned }) togetherWith ExitTransition.KeepUntilTransitionsFinished
        },
        contentKey = { it?.pageId },
        label = "preview page",
    ) { shown ->
        when {
            shown == null -> Box(Modifier.fillMaxSize().background(p.paper))
            shown.page != null -> PageThumbnail(shown.page, sheet, Modifier.fillMaxSize(), fitted)
            else -> Box(Modifier.fillMaxSize().background(p.paper).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(if (shown.held) held else stringResource(R.string.preview_unreadable), style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center)
            }
        }
    }
}

/** One thing to do with the booklet. They come in one after another. */
@Composable
private fun Bubble(index: Int, label: String, icon: ImageVector?, modifier: Modifier, dot: Color? = null, strong: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val p = Nib.palette
    val color = when {
        strong -> p.onAccent
        danger -> p.error
        else -> p.ink
    }
    Row(
        modifier.entrance(index).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(if (strong) p.accent else p.surface)
            .border(1.dp, if (strong) p.accent else p.line, RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        if (dot != null) Box(Modifier.size(20.dp).clip(CircleShape).background(dot).border(1.dp, p.line, CircleShape))
        Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

const val BOOKLET_PREVIEW_TAG = "booklet_preview"
const val BOOKLET_PREVIEW_PAGE_TAG = "booklet_preview_page"

/** How long the slide show stays on a page. */
private const val SLIDE_MS = 2_000L
private const val TYPESET_MS = 3_000L
private const val FADE_MS = 450
private const val SWIPE = 48
private const val OPTIONS_WIDTH = 230

/** Shorter than this, the options beside the page are in two columns. */
private const val SHORT = 480
