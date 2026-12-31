# Architecture

NibTeXa is an Android app in Kotlin and Jetpack Compose. Most logic is in pure Kotlin modules, tested on the JVM, with the Android parts kept thin.

## Modules

| Module | What it holds |
|---|---|
| `:core:model` | The stroke model with pens, input rules (`StrokeCapture`), undo and redo, JSON and InkML, LaTeX token normalization, and the notebook model: `Page`, `Region`, `PageEditor`, `Lasso`, `Eraser`, `AutoRegions`, `Diagram`, `Graph` |
| `:core:export` | LaTeX, Markdown and import, with golden-file tests. `Flow` builds the document once for every output. Backup files |
| `:core:recognition` | The recognition pipeline: stroke renderer, TexTeller preprocessing, decoding, tokenizer, checked against Python fixtures. The `TextRecognizer` contract |
| `:core:sync` | Saving to GitHub: signing in, the REST API and the rules for a save, tested against a stand-in server. Also `GitSync` on JGit, which the app no longer uses |
| `:core:maths` | Reads an equation's LaTeX into a function and samples it into a curve. No dependencies |
| `:feature:mathedit` | MathLive in a [locked-down local WebView](../design/MATH_BRIDGE.md), with a typed message bridge |
| `:app` | The notebook UI, Room storage and autosave, the GitHub screen, ONNX Runtime and ML Kit |
| `:spike:recognition` | An evaluation-only device test for ONNX Runtime. Never a dependency of `:app` |

`tools/` holds the recognition evaluation harness, a Docker Git test remote and the secrets scan.

## Ideas that hold it together

**The project's model is the source of truth for ink,** not androidx.ink. The ink library draws; `core/model` stores. Coordinates are canvas units, and `ink/PageTransform` maps every layer and touch to the screen.

**A page is strokes plus regions.** A stroke belongs to at most one region. A region's role comes from the pen (math, text, figure, excluded scratch). **Typed regions** hold no ink: imported text, pictures, graphs and diagrams.

**Every edit goes through `PageEditor`,** as a command with its own undo. Recognition results aren't undoable, and undo never rolls them back.

**A result belongs to exact strokes.** A region remembers which stroke ids its result was made from (`sourceStrokeIds`), and is stale if its strokes differ. That is why strokes cut by the eraser get new ids. A late recognition result for older ink is discarded. Confirmations are stored separately from what the recognizer returned.

**Recognition sits behind interfaces** (`MathRecognizer`, `TextRecognizer`), so a model can be replaced without touching the UI or storage. Heavy work stays off the main thread.

**One document for all outputs.** `core/export/Flow.kt` joins paragraphs and marks inline maths, lists, theorems, columns and page breaks, then LaTeX, PDF and the reading view all use it. See [Exports](../design/EXPORTS.md).

**Saving to GitHub touches only the booklet's own files.** It remembers the id of each file it wrote, asks about any that differ, makes one commit, and never forces the branch. See [ADR-0009](../decisions/ADR-0009-github.md).

## Storage

Room holds notes, with migrations for every schema change. Pictures are files in `storage/PictureStore` (`filesDir/pictures`), and unused ones are removed when the app opens. A change that adds stored data must also extend [the backup format](../design/BACKUP_FORMAT.md) and raise its version, keeping older versions readable.

## Opening after a crash

`storage/CrashGuard` writes a small file before a page, or the library's page pictures, are shown, and removes it after 5 seconds on screen or when the app is paused. If it's still there at the next start, and Android's exit record (API 30 and up) doesn't show a harmless end such as a force stop or an update, that page is held: `HeldPage` takes the canvas's place, and nothing of the page is drawn. **Anything new that shows a page must call `NotebookViewModel.opening` first.** The library's folder tree draws no pages, so it writes no file until it gives way to cards or search results. The library's booklet preview writes one for each page it turns to, and only turns pages by itself while the app is in front, as Android may close an app behind others at any time. Its files are in `noBackupFilesDir/crash-guard`. They describe the app on this device, not the notes, so backups leave them out.

## Layout

`NotebookViewModel` holds the open booklet's state. The canvas is `ink/InkSurfaceView`, a stack of layers: paper, finished strokes, typed regions, androidx.ink's low-latency layer for the stroke being written, and the selection overlay.

Layout adapts to width: the library header stacks below 960 dp, and the results panel becomes a bottom sheet below 900 dp. Config changes don't recreate the activities, which keeps the ink surface alive.

## Decisions

Why each major choice was made is in the [decision records](../decisions/README.md).
