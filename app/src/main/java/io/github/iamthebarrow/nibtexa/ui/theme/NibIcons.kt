package io.github.iamthebarrow.nibtexa.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * NibTeXa's icons (Phase 13): simple 24 × 24 stroke drawings made for this app, so no icon
 * library is bundled. They are drawn in black and tinted by `Icon`; every icon button still has
 * a text label for screen readers.
 */
object NibIcons {
    private fun stroke(name: String, vararg paths: String, width: Float = 2f, filled: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (d in paths) {
                addPath(
                    pathData = addPathNodes(d),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
            for (d in filled) addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black))
        }.build()

    private fun dot(cx: Float, cy: Float, r: Float = 1.8f) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private const val SHEET = "M6 3h8l4 4v14H6z"
    private const val TRAY_FOLDER = "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"
    private const val PAGE = "M5 3h14v18H5z"

    // The kinds of pen (Phase 22): the same squiggle in the kind's own line weight.
    val PenBallpoint = stroke("pen_ballpoint", "M4 16c3-7 5-7 7-3s4 4 9-5", width = 1.2f)
    val PenGel = stroke("pen_gel", "M4 16c3-7 5-7 7-3s4 4 9-5", width = 2.2f)
    val PenFelt = stroke("pen_felt", "M4 16c3-7 5-7 7-3s4 4 9-5", width = 3.8f)

    val Back = stroke("back", "M15 6l-6 6 6 6", width = 2.2f)
    val Undo = stroke("undo", "M9 14L4 9l5-5", "M4 9h11a5 5 0 0 1 0 10h-3")
    val Redo = stroke("redo", "M15 14l5-5-5-5", "M20 9H9a5 5 0 0 0 0 10h3")
    val Reading = stroke("reading", "M3 5.5C5.5 4 8.5 4 11 5.5V20c-2.5-1.5-5.5-1.5-8 0z", "M21 5.5C18.5 4 15.5 4 13 5.5V20c2.5-1.5 5.5-1.5 8 0z")
    val Export = stroke("export", "M12 15V3", "M7 8l5-5 5 5", "M5 13v6a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6", width = 2.2f)
    val More = stroke("more", filled = listOf(dot(12f, 5f), dot(12f, 12f), dot(12f, 19f)))
    val Close = stroke("close", "M6 6l12 12M18 6L6 18", width = 2.2f)
    val Check = stroke("check", "M12 3a9 9 0 1 1 0 18a9 9 0 1 1 0-18z", "M8 12.5l2.6 2.6L16 9.6", width = 2.2f)
    val Pages = stroke("pages", "M9 3h10a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", "M4 7v12a2 2 0 0 0 2 2h9")
    val Plus = stroke("plus", "M12 5v14M5 12h14", width = 2.4f)
    val Search = stroke("search", "M11 4a7 7 0 1 1 0 14a7 7 0 1 1 0-14z", "M20 20l-4-4")
    val Sync = stroke("sync", "M6 3v12", "M18 9a3 3 0 1 0 0-6a3 3 0 0 0 0 6z", "M6 21a3 3 0 1 0 0-6a3 3 0 0 0 0 6z", "M18 9a9 9 0 0 1-9 9")
    val ReadingOrder = stroke("reading order", "M8 6h12M8 12h12M8 18h12", filled = listOf(dot(4f, 6f, 1.2f), dot(4f, 12f, 1.2f), dot(4f, 18f, 1.2f)))
    val ChevronRight = stroke("chevron right", "M9 6l6 6-6 6", width = 2.2f)
    val ChevronDown = stroke("chevron down", "M6 9l6 6 6-6", width = 2.2f)
    val ChevronUp = stroke("chevron up", "M6 15l6-6 6 6", width = 2.2f)
    val Grip = stroke("grip", filled = listOf(dot(9f, 6f, 1.6f), dot(15f, 6f, 1.6f), dot(9f, 12f, 1.6f), dot(15f, 12f, 1.6f), dot(9f, 18f, 1.6f), dot(15f, 18f, 1.6f)))
    val GripHorizontal = stroke("grip horizontal", filled = listOf(dot(6f, 9f, 1.6f), dot(12f, 9f, 1.6f), dot(18f, 9f, 1.6f), dot(6f, 15f, 1.6f), dot(12f, 15f, 1.6f), dot(18f, 15f, 1.6f)))
    val Edit = stroke("edit", "M4 20l4-1 11-11-3-3L5 16z", "M14 6l3 3")

    // The pens and tools, as in the floating pen bar.
    val MathPen = stroke("math pen", "M17 5H6l6.5 7L6 19h11", width = 2.2f)
    val TextPen = stroke("text pen", "M5 6h14M12 6v13M9 19h6", width = 2.2f)
    val DiagramPen = stroke("diagram pen", "M3 8h6v8H3zM15 8h6v8h-6zM9 12h6", width = 2.2f)
    val DrawPen = stroke("drawing pen", "M4 20c3 0 5-1.5 5-4.5L17.5 7a2.1 2.1 0 0 0-3-3L6 12.5C3 12.5 4 20 4 20z", width = 2.2f)
    val ScratchPen = stroke("scratch pen", "M3 15c3-7 5 7 8 0s5 7 8 0", width = 2.2f)
    val Eraser = stroke("eraser", "M7 20h11M5 15l8.5-8.5 5.5 5.5L13 18H8z")
    val Lasso = stroke("lasso", "M12 4c5 0 9 2.7 9 6s-4 6-9 6-9-2.7-9-6 4-6 9-6z", "M7 15.5c-1.5 2-0.5 4.5 2 4.5")
    val Move = stroke("move", "M12 3v18M3 12h18", "M9 6l3-3 3 3M9 18l3 3 3-3M6 9l-3 3 3 3M18 9l3 3-3 3")
    val Finger = stroke(
        "finger",
        "M9 13V6.5a1.5 1.5 0 0 1 3 0V11m0-5.5a1.5 1.5 0 0 1 3 0V11m0-3.5a1.5 1.5 0 0 1 3 0V14c0 4-2.8 7-6.5 7-3 0-4.6-1.6-5.8-4l-1.6-3.2a1.5 1.5 0 0 1 2.6-1.5L9 14",
    )

    // Selection actions.
    val Copy = stroke("copy", "M9 9h10v10H9z", "M5 15V5h10")
    val Paste = stroke("paste", "M9 4h6v3H9z", "M9 5H6v15h12V5h-3")
    val Clipboard = stroke("clipboard", "M9 4h6v3H9z", "M9 5H6v15h12V5h-3", "M9 11h6M9 15h6")
    val Play = stroke("play", "M8 5l11 7-11 7z")
    val Pause = stroke("pause", "M8 5v14M16 5v14", width = 2.6f)
    val Cards = stroke("cards", "M4 4h6v7H4zM14 4h6v7h-6zM4 15h6v5H4zM14 15h6v5h-6z")
    val Tree = stroke("tree", "M4 5h8", "M6 5v13h5", "M6 11.5h5", "M14 11.5h6", "M14 18h6")
    val Folder = stroke("folder", "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val Pin = stroke("pin", "M9 4h6l-1 7 3 3v1H7v-1l3-3z", "M12 15v6")
    val Delete = stroke("delete", "M5 7h14", "M10 11v6M14 11v6", "M7 7l1 12h8l1-12", "M10 7V4h4v3")
    val Convert = stroke("convert", "M4 12h12", "M12 6l6 6-6 6", width = 2.2f)
    val Region = stroke("region", "M4 4h6M14 4h6M4 20h6M14 20h6M4 4v6M4 14v6M20 4v6M20 14v6")

    // Menus, settings and choices (Phase 41).
    val FolderNew = stroke("folder new", TRAY_FOLDER, "M12 11v5M9.5 13.5h5")
    val Backup = stroke("backup", "M3 4h18v4H3z", "M5 8v12h14V8", "M12 11v6M9.5 14.5l2.5 2.5 2.5-2.5")
    val Restore = stroke("restore", "M4 12a8 8 0 1 0 2.5-5.8L4 8.5", "M4 4v4.5h4.5", "M12 8v4.5l3 1.8")
    val Clock = stroke("clock", "M12 3.5a8.5 8.5 0 1 1 0 17a8.5 8.5 0 1 1 0-17z", "M12 7.5V12l3 2")
    val Settings = stroke("settings", "M4 7h8M18 7h2M4 17h2M12 17h8", "M15 4.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0-5z", "M9 14.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0-5z")
    val Picture = stroke("picture", "M4 5h16v14H4z", "M4 16l4.5-4.5 4 4L15 13l5 4.5", filled = listOf(dot(15.5f, 9f, 1.4f)))
    val Cover = stroke("cover", PAGE, "M9 8h6M10 11h4M10.5 17h3")
    val PageLayout = stroke("page layout", PAGE, "M9 3v18", "M12 8h4M12 12h4M12 16h4")
    val ClearPage = stroke("clear page", PAGE, "M9.5 9.5l5 5M14.5 9.5l-5 5")
    val Person = stroke("person", "M12 4a4 4 0 1 1 0 8a4 4 0 1 1 0-8z", "M4.5 20c.8-3.6 3.6-5 7.5-5s6.7 1.4 7.5 5")
    val Angle = stroke("angle", "M20 19H4L16 5", "M12 19a8 8 0 0 0-2.8-6")
    val Share = stroke("share", "M10 5H5v14h14v-5", "M14 4h6v6M20 4l-9 9")
    val PenButton = stroke("pen button", "M4 20l1.2-4.8L16 4.4a2 2 0 0 1 2.8 0l.8.8a2 2 0 0 1 0 2.8L8.8 18.8z", "M12.2 11.8l2.4-2.4", width = 2f)
    val PenButtonSecond = stroke("second pen button", "M4 20l1.2-4.8L16 4.4a2 2 0 0 1 2.8 0l.8.8a2 2 0 0 1 0 2.8L8.8 18.8z", "M9.6 14.4l1.4-1.4M13.4 10.6l1.4-1.4", width = 2f)
    val Load = stroke("load", "M12 3v12", "M7 10l5 5 5-5", "M5 15v4a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-4", width = 2.2f)
    val Help = stroke("help", "M12 3.5a8.5 8.5 0 1 1 0 17a8.5 8.5 0 1 1 0-17z", "M9.6 9.6a2.5 2.5 0 1 1 3.6 2.3c-.8.4-1.2.9-1.2 1.7", filled = listOf(dot(12f, 16.6f, 1.1f)))
    val Licence = stroke("licence", SHEET, "M9 10h6M9 13.5h6M9 17h3")
    val Nothing = stroke("nothing", "M12 4a8 8 0 1 1 0 16a8 8 0 1 1 0-16z", "M6.5 6.5l11 11")
    val Heading = stroke("heading", "M6 5v14M18 5v14M6 12h12", width = 2.2f)
    val ZoomActual = stroke("actual size", "M6 8l2-1.5V17M16 8l2-1.5V17", filled = listOf(dot(12f, 10f, 1.2f), dot(12f, 15f, 1.2f)))
    val FitWidth = stroke("fit width", "M4 5v14M20 5v14", "M7.5 12h9M10 9.5L7.5 12l2.5 2.5M14 9.5l2.5 2.5-2.5 2.5")
    val WholePage = stroke("whole page", "M8 7h8v10H8z", "M4 7V4h3M17 4h3v3M20 17v3h-3M7 20H4v-3")

    // Files: the sheet is one file and the folder a project; the mark on it is the format.
    val TexFile = stroke("tex file", SHEET, "M14.5 10.5h-5l2.6 3.2-2.6 3.3h5", width = 1.8f)
    val TexProject = stroke("tex project", TRAY_FOLDER, "M14.5 10.5h-5l2.6 2.8-2.6 2.9h5", width = 1.8f)
    val MarkdownFile = stroke("markdown file", SHEET, "M9 17v-6l3 3 3-3v6", width = 1.8f)
    val MarkdownProject = stroke("markdown project", TRAY_FOLDER, "M9 16.2v-5.4l3 3 3-3v5.4", width = 1.8f)
    val PdfFile = stroke("pdf file", SHEET, "M9 11h6M9 14h6M9 17h4", width = 1.8f)
    val PdfInk = stroke("pdf to write on", SHEET, "M8.8 15.5c1.4-5 2.6-4.6 3.2-1.8s1.8 2.4 3.2-.7", width = 1.8f)

    // A page as it would be: its paper, columns, margins, direction and alignment.
    val PaperBlank = stroke("blank paper", PAGE, width = 1.8f)
    val PaperRuled = stroke("ruled paper", PAGE, "M5 8h14M5 12h14M5 16h14", width = 1.8f)
    val PaperGrid = stroke("grid paper", PAGE, "M5 9h14M5 15h14M9.7 3v18M14.3 3v18", width = 1.8f)
    val ColumnsAuto = stroke("columns as written", "M4 16c3-7 5-7 7-3s4 4 9-5")
    val ColumnsOne = stroke("one column", PAGE, "M8.5 8h7M8.5 12h7M8.5 16h7", width = 1.8f)
    val ColumnsTwo = stroke("two columns", PAGE, "M8 8h2.5M8 12h2.5M8 16h2.5M13.5 8H16M13.5 12H16M13.5 16H16", width = 1.8f)
    val MarginCheatSheet = margin("cheat sheet margins", 1.5f)
    val MarginNarrow = margin("narrow margins", 2.6f)
    val MarginNormal = margin("normal margins", 3.7f)
    val MarginWide = margin("wide margins", 4.8f)
    val Portrait = stroke("portrait", "M7 3h10v18H7z")
    val Landscape = stroke("landscape", "M3 7h18v10H3z")
    val AlignLeft = stroke("align left", "M4 6h16M4 12h9M4 18h13")
    val AlignCenter = stroke("align centre", "M4 6h16M7.5 12h9M5.5 18h13")
    val AlignRight = stroke("align right", "M4 6h16M11 12h9M7 18h13")
    val Numbered = stroke("numbered", "M5 9h14M5 15h14M10 4L8 20M16 4l-2 16")
    val RunningHeader = stroke("running header", PAGE, "M8.5 7h7", width = 1.8f)
    val TitleOnPage = stroke("title on page", PAGE, "M9 7h6M8 12h8M8 15h8M8 18h5", width = 1.8f)

    /** A page with a block of writing [inset] from its edges. */
    private fun margin(name: String, inset: Float) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        addPath(addPathNodes(PAGE), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        val (left, top) = 5f + inset to 3f + inset
        addPath(addPathNodes("M$left ${top}H${24f - left}V${24f - top}H${left}z"), fill = SolidColor(Color.Black), fillAlpha = 0.55f)
    }.build()
}
