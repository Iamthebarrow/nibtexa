package io.github.iamthebarrow.nibtexa.notebook

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.iamthebarrow.nibtexa.R
import io.github.iamthebarrow.nibtexa.core.export.GraphPlot
import io.github.iamthebarrow.nibtexa.core.model.notebook.Bounds
import io.github.iamthebarrow.nibtexa.core.model.notebook.Diagram
import io.github.iamthebarrow.nibtexa.core.model.notebook.DiagramLabel
import io.github.iamthebarrow.nibtexa.core.model.notebook.DiagramLine
import io.github.iamthebarrow.nibtexa.core.model.notebook.DiagramPoint
import io.github.iamthebarrow.nibtexa.core.model.notebook.DiagramShape
import io.github.iamthebarrow.nibtexa.core.model.notebook.DiagramShapeType
import io.github.iamthebarrow.nibtexa.core.model.notebook.Graph
import io.github.iamthebarrow.nibtexa.core.model.notebook.GraphCurve
import io.github.iamthebarrow.nibtexa.core.model.notebook.Page
import io.github.iamthebarrow.nibtexa.core.model.notebook.Paper
import io.github.iamthebarrow.nibtexa.core.model.notebook.RecognitionStatus
import io.github.iamthebarrow.nibtexa.core.model.notebook.Region
import io.github.iamthebarrow.nibtexa.core.model.notebook.RegionRole
import io.github.iamthebarrow.nibtexa.recognition.HANDWRITING_PACK_SIZE_MB
import io.github.iamthebarrow.nibtexa.ui.theme.IconTile
import io.github.iamthebarrow.nibtexa.ui.theme.Nib
import io.github.iamthebarrow.nibtexa.ui.theme.NibGroup
import io.github.iamthebarrow.nibtexa.ui.theme.NibIcons
import kotlinx.coroutines.launch

/** Whether the introduction (Phase 42) is on the screen. CHECKING lasts until the library has been read, which decides it. */
enum class Introduction { NONE, CHECKING, SHOWN }

/** A tip shown once, where it is of use (Phase 42), until it is dismissed or its advice is taken. */
enum class Tip(val icon: ImageVector, val title: Int, val text: Int) {
    PENS(NibIcons.MathPen, R.string.tip_pens_title, R.string.tip_pens),
    RESULT(NibIcons.Check, R.string.tip_result_title, R.string.tip_result),
    HOLD(NibIcons.Reading, R.string.tip_hold_title, R.string.tip_hold),
}

/** The tip for what is on the screen now, one at a time; null if there is none left for it. */
internal fun tipNow(state: NotebookUiState): Tip? = when {
    state.tips.isEmpty() || state.introduction != Introduction.NONE || state.peek != null -> null
    state.screen == Screen.LIBRARY -> Tip.HOLD.takeIf { state.library.isNotEmpty() && state.searchResults == null }
    state.screen == Screen.BOOKLET && state.loaded && !state.readingMode && !state.resultsOpen && !state.pageHeld ->
        if (Tip.RESULT in state.tips && waiting(state.page) > 0) Tip.RESULT else Tip.PENS.takeIf { !state.penBarHidden }
    else -> null
}?.takeIf { it in state.tips }

/** What the app does in three pictures, the math model (Phase 46), then what can be set up (Phase 42). Every part of it can be skipped. */
@Composable
fun IntroductionScreen(state: NotebookUiState, viewModel: NotebookViewModel) {
    val p = Nib.palette
    val again = state.introductionAgain
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == PAGES - 1
    val offering = pager.currentPage == MATH_PAGE && !state.modelInstalled && state.modelDownload == null
    var modelTerms by rememberSaveable { mutableStateOf(false) }
    if (modelTerms) {
        ModelTermsDialog(viewModel.tightMemoryForModel(), onDownload = { modelTerms = false; viewModel.downloadModel() }, onDismiss = { modelTerms = false })
    }
    // A first run gets the sample booklet, also if it is skipped. Someone who asks to see this again has to ask for that too.
    var sample by rememberSaveable { mutableStateOf(!again) }
    var handwriting by rememberSaveable { mutableStateOf(true) }
    val turn = { to: Int -> scope.launch { pager.animateScrollToPage(to) } }
    val skip = { viewModel.endIntroduction(handwriting = !again, sample = !again, setUp = false) }
    // Back from the first page leaves the app on a first run, as it does from the library.
    BackHandler(enabled = again || pager.currentPage > 0) { if (pager.currentPage > 0) turn(pager.currentPage - 1) else skip() }
    Column(Modifier.fillMaxSize().background(p.ground).testTag(INTRODUCTION_TAG), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
            if (!last) TextButton(onClick = skip) { Text(stringResource(R.string.intro_skip)) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
            val shown = pager.settledPage == page
            when (page) {
                0 -> StoryPage(R.string.intro_write_title, R.string.intro_write) { WritePicture(shown) }
                1 -> StoryPage(R.string.intro_check_title, R.string.intro_check) { CheckPicture(shown, latex = false) }
                2 -> StoryPage(R.string.intro_export_title, R.string.intro_export) { ExportPicture() }
                MATH_PAGE -> StoryPage(R.string.intro_model_title, R.string.intro_model, below = { ModelState(state) }) { CheckPicture(shown, latex = true) }
                else -> SetUpPage(state, viewModel, handwriting, { handwriting = it }, sample, { sample = it })
            }
        }
        Row(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            PageDots(pager.currentPage, Modifier.weight(1f))
            if (offering) TextButton(onClick = { turn(MATH_PAGE + 1) }, modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.not_now)) }
            Button(
                onClick = { if (offering) modelTerms = true else if (last) viewModel.endIntroduction(handwriting, sample, setUp = true) else turn(pager.currentPage + 1) },
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                modifier = Modifier.height(48.dp),
            ) { Text(stringResource(if (offering) R.string.model_download_go else if (last) R.string.intro_start else R.string.intro_next)) }
        }
    }
}

@Composable
private fun PageDots(current: Int, modifier: Modifier) {
    val p = Nib.palette
    val label = stringResource(R.string.intro_page, current + 1, PAGES)
    Row(modifier.clearAndSetSemantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(PAGES) { i ->
            val width by animateDpAsState(if (i == current) 24.dp else 8.dp, label = "dot")
            Box(Modifier.size(width, 8.dp).clip(CircleShape).background(if (i == current) p.primary else p.line))
        }
    }
}

/** On the math page: how the download is going, or that the model is here. */
@Composable
private fun ModelState(state: NotebookUiState) {
    val p = Nib.palette
    val percent = state.modelDownload
    if (percent != null) {
        Column(Modifier.widthIn(max = 460.dp).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.model_download_running, percent), style = MaterialTheme.typography.titleSmall, color = p.ink)
            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth(), color = p.primary, trackColor = p.line)
            Text(stringResource(R.string.intro_model_going), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        }
    } else if (state.modelInstalled) {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(NibIcons.Check, contentDescription = null, tint = p.drawing, modifier = Modifier.size(24.dp))
            Text(stringResource(R.string.model_download_installed), style = MaterialTheme.typography.titleSmall, color = p.ink)
        }
    }
}

/** A picture and a line about it: one above the other, or side by side on a screen too low for that. [below] goes under the line. */
@Composable
private fun StoryPage(title: Int, text: Int, below: @Composable () -> Unit = {}, picture: @Composable () -> Unit) {
    val p = Nib.palette
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        val low = maxHeight < LOW.dp
        val words = @Composable { align: TextAlign ->
            Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, color = p.ink, textAlign = align, modifier = Modifier.semantics { heading() })
            Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = align, modifier = Modifier.widthIn(max = 460.dp))
            below()
        }
        // The picture says what the words do, so screen readers get the words only.
        // On a tablet everything in it is drawn larger, by its density.
        val density = LocalDensity.current
        val larger = if (maxWidth >= LARGE.dp && maxHeight >= LARGE.dp - 100.dp) 1.5f else 1f
        val drawing = @Composable {
            CompositionLocalProvider(LocalDensity provides Density(density.density * larger, density.fontScale)) {
                Box(Modifier.size(300.dp, 220.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) { picture() }
            }
        }
        if (low) {
            Row(Modifier.verticalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                drawing()
                Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) { words(TextAlign.Start) }
            }
        } else {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                drawing()
                Box(Modifier.height(10.dp))
                words(TextAlign.Center)
            }
        }
    }
}

/** Three pens, each writing what it is for, in its own colour. */
@Composable
private fun WritePicture(shown: Boolean) {
    val p = Nib.palette
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.width(290.dp).clip(shape).background(p.paper).border(1.dp, p.line, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        listOf(
            Triple(NibIcons.MathPen, p.math to p.mathChip, INK_EQUATION),
            Triple(NibIcons.TextPen, p.text to p.textChip, INK_WORD),
            Triple(NibIcons.DrawPen, p.drawing to p.drawChip, INK_WAVE),
        ).forEachIndexed { i, (icon, colors, ink) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                IconTile(icon, colors.first, colors.second, size = 48.dp)
                Ink(ink, colors.first, shown, delay = i * INK_MS, modifier = Modifier.size(130.dp, 52.dp))
            }
        }
    }
}

/** The ink, and the equation it is read as, or with [latex] what that is in LaTeX. */
@Composable
private fun CheckPicture(shown: Boolean, latex: Boolean) {
    val p = Nib.palette
    val shape = RoundedCornerShape(20.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.clip(shape).background(p.paper).border(1.dp, p.line, shape).padding(horizontal = 28.dp, vertical = 12.dp)) {
            Ink(INK_EQUATION, p.math, shown, delay = 0, modifier = Modifier.size(140.dp, 56.dp))
        }
        Icon(NibIcons.ChevronDown, contentDescription = null, tint = p.muted, modifier = Modifier.size(24.dp))
        Row(
            Modifier.clip(shape).background(p.mathChip).padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (latex) Text("y = x^2", fontFamily = FontFamily.Monospace, fontSize = 26.sp, color = p.math) else Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append("y") }
                    append(" = ")
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append("x") }
                    withStyle(SpanStyle(fontSize = 18.sp, baselineShift = BaselineShift.Superscript)) { append("2") }
                },
                fontFamily = FontFamily.Serif,
                fontSize = 30.sp,
                color = p.math,
            )
            Icon(NibIcons.Check, contentDescription = null, tint = p.drawing, modifier = Modifier.size(28.dp))
        }
    }
}

/** A booklet, and the kinds of file it can become. */
@Composable
private fun ExportPicture() {
    val p = Nib.palette
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(NibIcons.Reading, tint = p.ink, background = p.cover(3), size = 84.dp)
        Icon(NibIcons.ChevronDown, contentDescription = null, tint = p.muted, modifier = Modifier.size(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf(
                Triple(NibIcons.PdfFile, FormatFamily.PDF, "PDF"),
                Triple(NibIcons.TexFile, FormatFamily.LATEX, "LaTeX"),
                Triple(NibIcons.MarkdownFile, FormatFamily.MARKDOWN, "Markdown"),
            ).forEach { (icon, family, name) ->
                Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val (tint, soft) = formatColors(family)
                    IconTile(icon, tint, soft, size = 60.dp)
                    Text(name, style = MaterialTheme.typography.labelMedium, color = p.muted, maxLines = 1)
                }
            }
        }
    }
}

/** Handwriting, stroke by stroke, that writes itself when it comes into view. It is there at once if animations are off. */
@Composable
private fun Ink(strokes: List<String>, color: Color, shown: Boolean, delay: Int, modifier: Modifier) {
    val written = remember { Animatable(0f) }
    LaunchedEffect(shown) { if (shown) written.animateTo(1f, tween(INK_MS, delay, LinearEasing)) }
    val lines = remember(strokes) {
        strokes.map { d -> PathMeasure().apply { setPath(PathParser().parsePathString(d).toPath(), false) } }
    }
    val length = remember(lines) { lines.sumOf { it.length.toDouble() }.toFloat() }
    Canvas(modifier) {
        val fit = minOf(size.width / INK_WIDTH, size.height / INK_HEIGHT)
        scale(fit, fit, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            var left = written.value * length
            for (line in lines) {
                if (left <= 0f) break
                val part = Path()
                line.getSegment(0f, minOf(left, line.length), part, true)
                drawPath(part, color, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                left -= line.length
            }
        }
    }
}

/** What is worth setting up at the start, all of it optional and in Settings too. */
@Composable
private fun SetUpPage(
    state: NotebookUiState,
    viewModel: NotebookViewModel,
    handwriting: Boolean,
    onHandwriting: (Boolean) -> Unit,
    sample: Boolean,
    onSample: (Boolean) -> Unit,
) {
    val p = Nib.palette
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp).widthIn(max = 560.dp).testTag(SET_UP_TAG),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.intro_setup_title), style = MaterialTheme.typography.headlineMedium, color = p.ink, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.intro_setup), style = MaterialTheme.typography.bodyLarge, color = p.muted)
            }
            NibGroup(stringResource(R.string.settings_recognition)) {
                if (state.handwritingReady == true) {
                    HandwritingReadyRow()
                } else {
                    SettingSwitch(NibIcons.TextPen, stringResource(R.string.handwriting_ready_title), handwriting, onHandwriting, stringResource(R.string.intro_handwriting, HANDWRITING_PACK_SIZE_MB))
                }
            }
            NibGroup(stringResource(R.string.settings_you)) {
                AuthorRow(state, viewModel)
                BackupRow(state, viewModel)
            }
            NibGroup(stringResource(R.string.intro_try)) {
                SettingSwitch(NibIcons.Reading, stringResource(R.string.intro_sample), sample, onSample, stringResource(R.string.intro_sample_about))
            }
        }
    }
}

/** One tip, over the bottom of the screen. */
@Composable
fun TipCard(tip: Tip, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val p = Nib.palette
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = p.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, p.line),
        shadowElevation = 8.dp,
        modifier = modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag(TIP_TAG),
    ) {
        Row(Modifier.heightIn(min = 72.dp).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(tip.icon, size = 44.dp)
            Column(Modifier.weight(1f, fill = false).padding(horizontal = 14.dp)) {
                Text(stringResource(tip.title), style = MaterialTheme.typography.titleSmall, color = p.ink)
                Text(stringResource(tip.text), style = MaterialTheme.typography.bodyMedium, color = p.muted)
            }
            TextButton(onClick = onDone) { Text(stringResource(R.string.tip_done)) }
        }
    }
}

/** Not over the results, where the same is said beside the writing. */
internal fun modelOfferShown(state: NotebookUiState): Boolean =
    state.offerModel && state.introduction == Introduction.NONE && state.screen == Screen.BOOKLET && !state.readingMode && !state.resultsOpen

/** Offers the math model the first time math is written without it (Phase 46), whether the introduction was skipped or said not now. */
@Composable
fun ModelOfferCard(viewModel: NotebookViewModel) {
    val p = Nib.palette
    var terms by rememberSaveable { mutableStateOf(false) }
    if (terms) ModelTermsDialog(viewModel.tightMemoryForModel(), onDownload = { terms = false; viewModel.downloadModel() }, onDismiss = { terms = false })
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = p.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, p.line),
        shadowElevation = 8.dp,
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag(MODEL_OFFER_TAG),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(NibIcons.MathPen, size = 44.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(stringResource(R.string.model_offer_title), style = MaterialTheme.typography.titleSmall, color = p.ink)
                    Text(stringResource(R.string.model_offer), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            }
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = viewModel::modelOfferSeen) { Text(stringResource(R.string.not_now)) }
                TextButton(onClick = { terms = true }) { Text(stringResource(R.string.model_download_go)) }
            }
        }
    }
}

/** How far the math model has come, over the library (Phase 46). */
@Composable
internal fun ModelProgress(percent: Int, onStop: () -> Unit) {
    val p = Nib.palette
    Row(
        Modifier.fillMaxWidth().background(p.primarySoft).padding(start = 32.dp, end = 20.dp, top = 4.dp, bottom = 4.dp).testTag(MODEL_PROGRESS_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(NibIcons.MathPen, contentDescription = null, tint = p.primaryInk, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.model_download_running, percent), style = MaterialTheme.typography.bodyMedium, color = p.ink)
            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth(), color = p.primary, trackColor = p.line)
        }
        TextButton(onClick = onStop) { Text(stringResource(R.string.model_stop)) }
    }
}

/**
 * The sample booklet's pages (Phase 42): the same typed regions, graph and diagram a user makes, so everything on them can be
 * edited, moved and exported. The second leaves room to write.
 */
internal fun sampleBooklet(text: (Int) -> String): List<Page> {
    fun heading(id: Int, top: Float, words: Int, level: Int = 2) =
        Region("r$id", RegionRole.HEADING, emptySet(), Bounds(LEFT, top, RIGHT, top + 44f), id, RecognitionStatus.CONFIRMED, text = text(words), headingLevel = level, typed = true)
    fun words(id: Int, top: Float, words: Int) =
        Region("r$id", RegionRole.TEXT, emptySet(), Bounds(LEFT, top, RIGHT, top + 40f), id, RecognitionStatus.CONFIRMED, text = text(words), newParagraph = true, typed = true)
    fun figure(id: Int, top: Float, width: Float, height: Float) =
        Region("r$id", RegionRole.FIGURE, emptySet(), Bounds((LEFT + RIGHT - width) / 2, top, (LEFT + RIGHT + width) / 2, top + height), id, typed = true)

    val equation = "y = x^2 - 4x + 3"
    val graph = GraphPlot.fitted(Graph(listOf(GraphCurve(equation, source = "r5")), xMin = -2.0, xMax = 6.0))
    val diagram = Diagram(
        width = 480f,
        height = 120f,
        shapes = listOf(DiagramShape(1, DiagramShapeType.BOX, 240f, 70f, 150f, 90f)),
        lines = listOf(
            DiagramLine(2, listOf(DiagramPoint(20f, 70f), DiagramPoint(240f, 70f)), to = 1, arrowEnd = true),
            DiagramLine(3, listOf(DiagramPoint(240f, 70f), DiagramPoint(460f, 70f)), from = 1, arrowEnd = true),
        ),
        labels = listOf(
            DiagramLabel(4, 240f, 70f, latex = "H(s)", shape = 1),
            DiagramLabel(5, 75f, 42f, latex = "x(t)"),
            DiagramLabel(6, 405f, 42f, latex = "y(t)"),
        ),
        nextId = 7,
    )
    val show = Page(
        "sample-1",
        regions = listOf(
            heading(1, 140f, R.string.sample_title, level = 1),
            words(2, 210f, R.string.sample_about),
            heading(3, 300f, R.string.sample_math_title),
            words(4, 370f, R.string.sample_math),
            Region("r5", RegionRole.MATH, emptySet(), Bounds(LEFT, 436f, RIGHT, 496f), 5, RecognitionStatus.CONFIRMED, confirmedLatex = equation, typed = true),
            words(6, 522f, R.string.sample_graph),
            figure(7, 588f, 560f, 400f).copy(graph = graph, caption = text(R.string.sample_graph_caption)),
            heading(8, 1065f, R.string.sample_diagram_title),
            words(9, 1135f, R.string.sample_diagram),
            figure(10, 1202f, 480f, 120f).copy(diagram = diagram, caption = text(R.string.sample_diagram_caption)),
        ),
        nextRegionNumber = 11,
    )
    val turn = Page(
        "sample-2",
        paper = Paper.RULED,
        regions = listOf(
            heading(1, 140f, R.string.sample_turn_title, level = 1),
            words(2, 210f, R.string.sample_turn_write),
            words(3, 274f, R.string.sample_turn_check),
            words(4, 338f, R.string.sample_turn_export),
        ),
        nextRegionNumber = 5,
    )
    return listOf(show, turn)
}

const val INTRODUCTION_TAG = "introduction"
const val SET_UP_TAG = "set_up"
const val TIP_TAG = "tip"
const val MODEL_OFFER_TAG = "model_offer"
const val MODEL_PROGRESS_TAG = "model_progress"
private const val PAGES = 5

/** The page that offers the math model (Phase 46). */
private const val MATH_PAGE = 3

/** Below this many dp, a page's words go beside its picture. */
private const val LOW = 400

/** From this many dp across, the pictures are larger. */
private const val LARGE = 640

/** The sample's writing area, inside an A4 page's normal margins. */
private const val LEFT = 130f
private const val RIGHT = 1190f

/** How long one line of ink takes to write itself. */
private const val INK_MS = 900
private const val INK_WIDTH = 110f
private const val INK_HEIGHT = 46f
private val INK_EQUATION = listOf(
    "M8 14c0 9 4 13 9 11c4-2 7-6 8-12", "M25 13c-1 11-2 21-7 26c-3 3-8 1-6-4", "M40 19h15", "M40 27h15",
    "M70 13c7 2 8 16 17 16", "M87 12c-7 4-9 15-18 17", "M93 8c1-6 9-5 8 0c-1 4-6 6-8 9c3-1 6-1 9 0",
)
private val INK_WORD = listOf(
    "M8 18c1 4 1 8 0 13c2-8 5-13 9-12c4 1 1 9 3 12c1 1 3 0 4-2", "M36 19c-8-1-9 12-2 12c7 0 8-12 1-12c2 3 6 3 9 1",
    "M52 7c-1 8-4 23 1 24c3 0 5-2 6-4", "M46 18h14", "M63 26c7 0 10-8 4-8c-6 0-7 13 2 13c4 0 6-2 8-4",
    "M94 19c-6-3-11 2-6 5c5 2 7 6 1 7c-3 0-5-1-7-2",
)
private val INK_WAVE = listOf("M8 4v38", "M4 23h98", "M8 23c8-22 16-22 23 0s15 22 23 0s15-22 23 0s14 20 21 6")
