# Features

How NibTeXa works, and what it doesn't do yet.

## Starting out

The first time the app opens, three short pages show what it does. The next offers to download math recognition, which you can look around during, and the last has what else is worth setting up: the handwriting language, your author name and automatic backups. All of it is optional, and in Settings too. If you leave math recognition out, a card offers it once more the first time you write math. A sample booklet, **Welcome to NibTeXa**, has an equation, a graph and a diagram to try things on, and can be deleted like any other.

Three tips follow, each shown once: in the library, when you first open a booklet, and when your writing has first been read. To see the introduction again, choose **Show the introduction** in Settings.

## The library

The app opens on your booklets, newest first, each with a picture of its first page. You can create, rename, duplicate and delete them, sort them into one level of folders, and search everything that has been recognized.

The two buttons beside **Your booklets** switch between those cards and a folder tree, which lists everything by name. Tap a folder in the tree to open or close it. Press and hold a folder to change or delete it, as on the cards. The app remembers the view and which folders are open. Search results are always cards.

Press and hold a booklet, in either view or in search results, to see its pages enlarged. They turn by themselves, round and round; swipe to turn them yourself, which stops that. Tap a page to open the booklet there. The options, such as **Rename booklet…** and **Export…**, are beside the page, or below it when the screen is upright. If animations are turned off in Android's settings, pages turn only when you swipe or press play.

Deleted booklets stay in the **Trash** for 30 days, unless you turn that off in the Trash. Tap one there to look through its pages, then choose **Restore** or **Delete for good** beside the page, or below it when the screen is upright. A restored booklet goes back to its folder, or to the top level if that folder is gone.

## Pages

- **Paper:** blank, ruled or grid, in A4, A5, US Letter and US Legal, portrait or landscape. A new page has the same paper as the page before it, or the one you choose under **Cover page and layout**.
- **Margins:** Cheat sheet, Narrow, Normal or Wide, for a booklet or a single page. Ink, pictures and moved content stay inside them. A stroke that crosses the margin is cut there.
- **Zoom and pan:** pinch with two fingers. One finger moves the page unless finger drawing is on. The **Move** tool moves it with any pointer.
- **Columns:** detected from your writing, or set in **Page layout…**.

## Pens and tools

| Tool | What it does |
|---|---|
| **Math** | Writing that becomes LaTeX |
| **Text** | Writing that becomes words |
| **Draw** | Freehand figures. Hold the pen still at the end of a stroke to make it a perfect line, circle, box or other shape |
| **Diagram** | Each stroke becomes a clean part of a figure |
| **Scratch** | Pencil-grey working that is never exported, but can be found by search |
| **Select** | The lasso: select to move, resize, copy, paste or delete |
| **Erase** | Removes ink as the pen moves; one undo restores the whole pass |
| **Move** | Moves the page |

Math, Text and Draw come in ballpoint, gel and felt, which only change how the ink looks.

### The eraser

With the eraser in hand, the button beside the tools sets how it works:

- **Precise** removes only the ink it passes over, and **Stroke** removes each whole stroke it touches.
- **Small, Medium, Large and Extra large** are measured on the paper, so a size stays the same on the page at any zoom. A ring shows the size.

If erasing changes handwriting that hasn't been confirmed, it's read again. Confirmed work stays as you confirmed it, and is marked out of date.

### Pen buttons

Settings has **Pen button** (Eraser by default) and **Second pen button** (Lasso by default). Each can be Eraser, Lasso, Move the page, Scratch pen or Nothing. Hold the button as the pen touches the page, and let go to get your tool back. Something selected this way can be moved, and tapping away brings your tool back.

## From handwriting to a document

Ink groups into **regions** by itself when you pause. Math and text regions are then recognized on the tablet, and drawings become figures with captions. Check each result in the results panel, or tap **Confirm all**.

- Maths is corrected in a rendered editor, and text in a text box with formatting.
- Your ink is always kept. A result that no longer matches its ink is marked out of date, and export reports it.
- Writing larger suggests a heading. Lines starting with a dash, bullet or number become lists.
- Text can also be a theorem-style block or an abstract, and equations can be inline, aligned or numbered.

Only recognized ink can be found by search.

## Diagrams

Draw with the Diagram pen, and each stroke becomes a box, circle, line with arrowheads, summing point or label as soon as it ends. Lines stay attached to shapes when those move. With the lasso, a tap opens a part in the panel, and a drag moves it. Circuit symbols are chosen in the panel, on a line or shape.

Limits: a small circle with a straight stroke inside it becomes a summing point, and writing that can't be read stays as handwriting. Undo takes back any one stroke. Lines don't route around things.

## Graphs

Graph an equation you've written, and it follows later corrections. While a graph's controls are open, touches inside it pan and zoom it.

**It reads** `y=x^2`, `f(x)=…` and an expression alone, with arithmetic, `\frac`, roots, trigonometric and hyperbolic functions, logs, Greek letters and constants you give values to.

**It can't read yet** implicit curves such as `x^2+y^2=1`, vertical lines, sums, integrals, limits, derivatives, matrices or inequalities. It says why, and makes no graph. Polar and parametric curves aren't supported either.

The exact reading rules, such as `1/2x` meaning `(1/2)x`, are in [ADR-0008](../decisions/ADR-0008-maths-engine.md).

## Clipboard

Copy keeps your selection, with results, in a list that survives closing the app: the latest 50 entries, plus any you pin. Confirmed equations paste typed, or **With handwriting** to keep the ink. An entry can also be sent to a graph. Confirmed words and equations also go to Android's clipboard unless you turn that off.

Pasting from other apps' clipboards isn't supported.

## Import and export

| Format | Export | Import |
|---|---|---|
| **PDF** | Typeset on the tablet, or annotated pages as they look | Pages to write on, at most 200; no text is read from them |
| **LaTeX** | A project `.zip`, or `.tex` | `.tex` or a project `.zip`, as typed regions, with a report of what was dropped |
| **Markdown** | With pictures | Common Markdown; web images aren't downloaded |

Importing a LaTeX export leaves graphs and diagrams out, with a warning, and importing Markdown gives them as pictures. A backup keeps them whole.

LaTeX exports with a graph need `pgfplots`, which full TeX distributions and Overleaf include.

## Keeping notes safe

- Everything saves automatically and reopens as you left it.
- **Automatic backups** go to a folder you choose, at most one a day when the app opens, keeping the newest 3. One that had to leave a booklet out has `-partial` in its name, and the newest 3 complete ones are kept as well. A tablet where the app isn't opened makes none.
- **Reminders** show in the library when the app opens, never over a page. If automatic backups are off, a card offers to turn them on, and **Not now** puts it off for 14 days. If they go to a folder on the tablet itself, a card offers **Save a copy** for somewhere else, at most every 30 days, and only if a booklet changed since the last copy. The app uploads nothing by itself: you choose where the copy goes. **Don't remind me** stops both, and **Remind me about backups** in Settings brings them back.
- **Settings** shows the days of the last automatic backup and the last copy saved off the tablet. A memory card or USB drive counts as off the tablet.
- **Back up** and **Restore from backup** are in the library's menu. A backup holds booklets, ink, results and pictures, and isn't encrypted. A booklet that can't be read is left out, and the app names it.
- If the notes database is damaged, a copy is kept, and the app says so.
- If the app crashes while opening a page, it says so at the next start, and doesn't draw that page until you choose **Open the page**. The rest of the booklet works as usual. You can back up first, or move the page to a new booklet. If the library itself was opening, booklets are shown without pictures of their pages until you choose **Show pictures**.
- Uninstalling the app deletes everything in it, so back up first.

## Save to GitHub

**Save to GitHub…** in a booklet's menu puts it in one of your repositories.

1. **Sign in:** the app shows a short code. Type it on GitHub's page, on the tablet or any other device.
2. **Choose repositories:** the first time, choose on GitHub which ones NibTeXa may use. It can't see the others.
3. **Choose a folder,** or make a new one, then a file name, and any of PDF, LaTeX and Markdown.
4. **Save.** The place is remembered, so next time it's one button.

- **Where files go:** `Name.pdf` and `Name.md` in the folder, Markdown's pictures in `images/` beside it, and LaTeX in a folder of its own, `Name/`.
- **If a file changed on GitHub,** nothing is saved until you choose: **Keep both** saves yours beside it with `.nibtexa` in its name, **Use mine** replaces it, and **Use GitHub's** leaves it.
- **Other files are never touched,** and history is never overwritten.
- **Changing the place, name or formats** leaves what was saved before where it is.
- **Stopping, or losing the connection,** is safe: save again.

It saves only when you tap **Save**, and doesn't bring changes from GitHub back into the app. **Sign out** is in the screen's menu. To take away NibTeXa's access altogether, remove it in GitHub's settings, under **Applications**. See [ADR-0009](../decisions/ADR-0009-github.md).

## Known limits

- Large libraries and very long booklets haven't been measured on a real tablet.
- Tablets without Google Play services may not run text recognition.
- Only English handwriting is set up.
- A page that crashes the app later than its first few seconds on screen, or from the page overview, isn't held back.
- A booklet with something in it that can't be read doesn't open at all, and backups leave it out. The app says so.
