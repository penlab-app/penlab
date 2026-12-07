# Contributing

How to contribute to PenLab: the workflow, the code style you will see in the repository, commit messages, and short recipes for the changes people most often make (a setting, a menu item, a paper style, a pen style, a toolbar item).

PenLab is free software under the [GNU GPL v3.0](https://github.com/penlab-app/penlab/blob/main/LICENSE). By contributing you agree your work is released under the same licence. Read the [overview](index.md) and [architecture](architecture.md) first; build and test with [Building](building.md) and [Testing](testing.md).

## Workflow

1. **Start from `main`**, the default branch. Make a branch with a short name in the style already used (`feat/library-trash-and-sort`, `ui/redesign`, `plugins/bridge`).
2. **Build and test** before you open anything: `./gradlew :app:testDebugUnitTest` and, for UI or ink changes, `./gradlew assembleRelease` and try it on a tablet (see [Testing](testing.md)). Drawing, gestures and Compose layout are not covered by unit tests, so say in the pull request what you tried by hand.
3. **Open a pull request against `main`.** It is reviewed before it is merged. Keep one pull request about one thing; say what changed, why, and how you checked it. For a change that touches the pen path, say what you measured (see the performance rules in [Ink engine and canvas](ink-and-canvas.md)).
4. **Documentation moves with the code.** If you change behaviour a user sees, update the page in `docs/guide/`; if you change a format, a package or a flow, update the matching page in `docs/develop/`. The docs site is built from `docs/` with `mkdocs build --strict` by `.github/workflows/docs.yml` on every push to `main` that touches the docs, so a broken link fails the build.
5. **Releases** are cut by the maintainers with `tools/release.sh` (see [Building](building.md)). Do not commit signing keys, ever.

Do not add anything that sends data off the device without a clear need and an explicit user action. At the moment the app's network use is the update check (when asked, and once a day if that switch is on), the plugin catalog (only while **Get plugins** is open, and the downloads the user starts there) and the one-time handwriting model download.

## What to protect

These are the project's rules; reviews check them. Most are explained on the linked pages.

1. **Ink first.** Nothing may cost a frame on the pen path or in `onDraw`; no disk, network or plugin work there ([Ink engine and canvas](ink-and-canvas.md)).
2. **Notes are never lost.** Old files must still read; writes are atomic; permanent deletion only through `TrashGuard` ([Storage](storage.md)).
3. **Every action can be undone**, so there are no confirmation dialogs except for what cannot be (permanent delete).
4. **Tokens only in UI**: colours from `MaterialTheme.colorScheme` / `PenLabComponentTokens`, spacing from `PenLabSpacing` / `PenLabLayout`, text styles from `MaterialTheme.typography` / `PenLabTextStyles`, shapes from `PenLabShapes`. `TypographyDisciplineTest` fails on a literal `.sp` outside `ui/theme/`. 48 dp minimum touch targets.
5. **Stored names never change.** Enums stored by name (`PageStyle`, `AccentTheme`, `ThemeMode`, `PageThemeMode`, `MotionSpeed`, `LibrarySort`, `PressureSensitivity`, `ToolbarItem`, `DockSide`, brush family ids like `"pressure"`) and enums stored by ordinal (`LineType`) are only ever **appended to**.

## Code style you will see

- **Kotlin official style** (`kotlin.code.style=official` in `gradle.properties`), **two-space indentation**, trailing commas in multi-line parameter lists. There is no formatter or `.editorconfig` in the repository; match the surrounding code.
- **Comments explain why**, not what: the reason a rule exists, the bug it came from ("audit BUG-14", "QA 26 Nov"), the number's source ("a 120 Hz frame is 8.3 ms"). Public classes and non-obvious functions have KDoc. Section banners are `// ---- Name ----` comments in long files.
- **Small, named constants with units in the name** (`HOLD_MS`, `PEN_NEARBY_GRACE_MS`, `EDGE_ZONE_DP`, `PEN_DETAIL_PX`), in a `companion object` or at the top of the file, not magic numbers.
- **Pure logic is split out** into small files or functions that the tests call (see [Testing](testing.md)); composables and views stay thin. Prefer `internal` over public.
- **Immutable data** for anything that crosses threads (`InkStroke`, `PageItem`, snapshots).
- **UI text is written in Kotlin string literals** next to the code that shows it (`strings.xml` only holds `app_name`), in plain, short sentences. User-visible names use the exact words of the UI in docs. There is no localisation system yet.
- **Files**: one concept per file, named after it; tests mirror the source path (`ink/StrokeHistory.kt` → `src/test/.../ink/StrokeHistoryTest.kt`).
- No emoji in code, comments, UI text or docs.

## Commit messages

Look at `git log` for the tone. The pattern is a short sentence, in the imperative or plain descriptive mood, usually starting with the **area** and a colon, saying what changed and, when it is not obvious, why:

```text
Lasso: dragging a selection (or a handle) near a screen edge scrolls the page with it, on notebook pages and endless canvases; stops at the end of the last page.
Library: Sort button (Recent, Name, Kind) beside the folder trail.
Trash manager: a double tap on Restore or Delete cannot run twice; clearer message when the folder is gone.
Test: a trashed notebook's deletion time survives LibraryMigration.
Fix remaining BUG-17 lifecycle, clear-page, layer-undo, rotation-clamp, DPI-zoom, import, and theme invariants
Merge Stage 8: trash manager (Settings › Trash) and library sort
```

Guidelines: one logical change per commit, tests in the same commit as the code they cover, no "fix stuff" or "WIP" on `main`. Feature branches are merged with a merge commit named `Merge <branch>: <what it brings>`.

## Recipes

Each recipe lists the exact places to touch. Search for an existing example and copy its pattern; names below point to one.

### Add a setting

Example: **Hold to snap shapes** (`shapeSnapping`).

1. **Store and expose it** in `ui/ViewSettings.kt`: a `KEY_...` constant, a state property backed by `mutableStateOf(...)` that reads the preference (with a safe default), and a `setX(value)` that updates the state and does `prefs.edit().putBoolean(KEY, value).apply()`. Put the default rule in a **top-level pure function** (`shapeSnappingDefault(storedChoice: Boolean?)`), because a stored choice that was never set must differ from "set to the default".
2. **Show it** in `ui/SettingsSheet.kt`, in the right section: `PenLabSwitchRow(label = ..., subtitle = ..., checked = viewSettings.x, onCheckedChange = viewSettings::setX, horizontalPadding = 0.dp)`; for a choice of several, `PenLabSegmentedControl(options = MyEnum.entries, selected = ..., onSelect = ..., label = { it.label })`. Use the exact label text you will put in the docs.
3. **Apply it**:
    - to the canvas: add a property to `InkCanvasView` (`var shapeSnappingEnabled = true`), assign it where a notebook opens (`MainActivity.openNotebook`) **and** in the block in `NoteScreen` that re-applies settings on recomposition (the lines `canvas.zoomLocked = viewSettings.zoomLocked` ...), so a change takes effect at once;
    - to the UI: read `viewSettings.x` directly in the composable.
4. **If it also appears elsewhere** (the zoom panel and the Tools panel repeat some switches), pass the same state and setter.
5. **Test the pure part** in `ui/ViewSettingsLogicTest.kt` (default when unset, explicit choice wins).
6. **Document** it in `docs/guide/` (name, where it is, what it does) and add the preference key to the table in [Storage](storage.md).

If the setting belongs to a toolbar tool rather than the app (a pen option), it goes in `InkTool` (`ink/InkTool.kt`), is stored by `ui/ToolSettings.kt` (`encode` / `decode`: keep old values readable) and edited in `ToolOptionsPanel` (`ui/ToolPanels.kt`).

### Add a menu item

**File ⋮ menu** (Export PDF, Share, Present mode, Settings, Bug / idea):

1. `FileOptionsPopover` in `ui/CanvasTopChrome.kt`: add a lambda parameter and a `PenLabMenuItem(label = ..., subtitle = ..., icon = PenLabIcons.X, onClick = ..., iconWell = true)` in the right `PenLabMenuSectionTitle` group.
2. Pass the lambda where `NoteScreen` calls `FileOptionsPopover(...)` in `MainActivity.kt` (the popover is closed with `closeOverlays(topBarToo = true)` before the action runs); if it needs the activity, add a parameter to `NoteScreen` and pass it from `setContent`.
3. Add an icon to `ui/Icons.kt` if none fits.

**More panel** (Insert tiles, Highlighter, Layers, Clear page): `MoreToolsPanel` in `ui/ToolPanels.kt`; wire it in the `MORE_CELL ->` branch in `NoteScreen`.

**Library card ⋮ menu**: `NotebookCard` / `FolderMenuItems` in `ui/LibraryCards.kt`, then the parameter chain `LibraryScreen` → `LibraryGrid` → `NotebookCard` in `ui/LibraryScreen.kt`, then the lambda in `MainActivity` where `LibraryScreen(` is called.

**Settings row**: a `PenLabMenuItem(..., horizontalPadding = 0.dp, showChevron = true)` in the right section of `ui/SettingsSheet.kt`; make it optional with a nullable lambda parameter as the other rows do.

Keep menu rows at 48 dp, use `destructive = true` only for removal, and keep labels to a few words.

### Add a paper style

Example: **Cornell**. The enum value is **stored by name**, so choose the name carefully (the existing `CP` is shown as "Worksheet").

1. `ink/PageBackground.kt`: append an entry to `enum class PageStyle(val label: String)`; add a branch to the `when (style)` in `PageBackground.draw(...)` and a `private fun drawX(canvas, visible, zoom)`. Draw hairlines that stay one pixel on screen (`paint.strokeWidth = MIN_MARK_PX / zoom`) and use `spacingUnits(style)` for the spacing. Add the style to `defaultSpacingMm(style)` and `spacingPresetsMm(style)` if it has adjustable spacing.
2. `ui/LibraryCards.kt`: add a branch for the style to `PaperPreview` (the miniature on library covers and in the **New notebook** dialog), and to the private `PaperPreview` in `ui/ToolPanels.kt` (the tile in the paper panel).
3. Nothing else needs to change for the grids to list it: `NewNotebookDialog` and `PaperPanelContent` iterate `PageStyle.entries` (`chunked(3)`; a tenth style adds a fourth row, so check panel heights on a tablet). **PDF export**, the **projector**, cover drawing and thumbnails all use `PageBackground`, so they pick it up automatically. For a style with its own page size or margins (like Cornell), set `pageWidth` / `pageHeight` the way `drawCornell` expects.
4. **Test and document**: add a case if there is logic; check how it looks on light and dark paper, zoomed in and out (the ruling must stay cheap and thin: only the visible part is drawn); list it in `docs/guide/writing.md` and `docs/guide/notebooks.md`.

### Add a pen style

The enum is `PenStyle` in `ink/InkTool.kt` (stored by name by `ui/ToolSettings.kt`).

1. Add the entry (label shown on the card in the pen panel).
2. `ink/PenBrushes.kt`: add the brush family and map the style in `familyFor`, `idOf` and `familyById`. If it responds to pressure, add its curves to `ink/PressureCurve.kt` (`pressureCurveFor`) for every `PressureSensitivity`. Choose a **new, permanent id string**: it is written to every page file.
3. `ToolOptionsPanel` iterates `PenStyle.entries`; add a preview in `PenStylePreview` if the default does not suit.
4. Test the curve in `PressureCurveTest`; try it on a device for feel.

### Add a toolbar item

1. `ui/ToolbarConfig.kt`: append a `ToolbarItem` (label shown in **Settings › Toolbar › Customise toolbar items**); decide if it is in `DEFAULT_VISIBLE_TOOLBAR_ITEMS`. Saved configurations append newly added items on read, so old preferences keep working. Update `ToolbarConfigTest`.
2. `ui/ToolDock.kt`: add a `DockItem` (an `object`, with a negative key), a `*_CELL` constant if it opens a panel, a branch in `dockLabel(...)` and in the `when (item)` that builds the cell (`ActionCell(icon, label, enabled, active, ...)`), and, if it opens a panel, make sure `collapsedToolbarItems` does what you want.
3. `NoteScreen` in `MainActivity.kt`: map the `ToolbarItem` to the `DockItem` in the `dockItems` builder, handle it in `onDockItem`, and add the panel to the `when (shownPanel)` block if there is one.

### Add or change an import or export format

Those go through the plugin registry; see [the plugin docs](../plugins/index.md). The built-in PDF plugin (`plugins/pdf/PdfPlugin.kt`) is the model: an `Importer` and an `Exporter` written against `:plugin-api`.

## Getting help

Open an issue on [GitHub](https://github.com/penlab-app/penlab/issues) to discuss a bigger change before you build it, or to report a bug. For a bug, include the app version (**Settings › Updates**), the device and Android version, and what you did.
