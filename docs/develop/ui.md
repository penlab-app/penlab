# UI and theme

How the Compose interface is put together: where state lives, the screens and the composables that make them, the tool dock and its panels, the theme and its tokens, the shared components, motion, and which parts of `DESIGN.md` are still true.

Paths are relative to `app/src/main/kotlin/dev/penlab/app/`. The ink canvas is a classic `View`, not Compose: see [Ink engine and canvas](ink-and-canvas.md). Plugin entries in menus are only mentioned where the UI code draws them; the plugin docs are [here](../plugins/index.md).

## Structure at a glance

```text
MainActivity (ComponentActivity)                      MainActivity.kt
 └─ setContent { PenLabTheme { ... } }                ui/theme/Theme.kt
     ├─ SettingsSheet          (a Dialog, when open)   ui/SettingsSheet.kt
     ├─ TrashDialog, RequestDialog, ExportLookDialog, plugin-result dialog
     ├─ if (open == null)  LibraryScreen(...)          ui/LibraryScreen.kt   (+ LibraryCards, NewNotebookDialog, SearchUi, FirstLaunchSheet)
     └─ else               NoteScreen(canvas, ...)     MainActivity.kt  (private @Composable, ~1500 lines)
                             ├─ AndroidView(factory = { canvas })       the InkCanvasView
                             ├─ DockedToolbar + panels                  ui/ToolDock.kt, ui/ToolPanels.kt
                             ├─ top chrome: FileChromePill, PageConfigChromePill, popovers   ui/CanvasTopChrome.kt
                             ├─ selection bar, paste menu, snackbars, hints
                             └─ PdfCropDialog, text-box dialog, colour wheel overlay
```

### State: who owns what

- **`MainActivity`** owns the notebook-level state as Compose `mutableStateOf` properties: `library`, `folders`, `folderColors`, `libraryFolder`, `open` (`OpenNotebook?`: `info`, `canvas`, `pages`, `pdf`, `search`, `loaded`, `dirty`, `savedView`, `editedThisVisit`), `tabs`, `exportMessage`, `trashItems`, `libraryLoaded`, `firstLaunchDone`, `welcomeRequested`, `needsStorageAccess`. Setting `open` also tells the media host about the change (`onOpenChanged`). Everything slow is done on the `io` executor and posted back.
- **Small preference-backed holders** are plain classes created in `onCreate` and passed down: `ViewSettings` (`ui/ViewSettings.kt`), `ToolbarConfig` (`ui/ToolbarConfig.kt`), `ToolDock` (`ui/ToolDock.kt`), `ToolSettings` (`ui/ToolSettings.kt`), plus the singletons `Accent` (theme choice, `ui/theme/Color.kt`) and `Motion` (animation speed, `ui/Motion.kt`). Each persists to its own `SharedPreferences` file ([Storage](storage.md) lists the keys).
- **`NoteScreen`** keeps screen-only state with `remember`: `tools` (the toolbar slots), `selected`, `openPanel` / `shownPanel` (which panel is open: a tool index or one of `PAPER_CELL`, `LAYERS_CELL`, `INSTRUMENTS_CELL`, `MORE_CELL`), the popover flags (`fileQuickMenuOpen`, `fileOptionsOpen`, `viewPanelOpen`, `pageConfigOpen`, `searchOpen`), `fullScreen`, `present`, `toolsPeeking`, `selectionRect`, `pasteMenuAt`, search state, `layerState`, `pageStyle`, `rulingMm`.
- **The canvas pushes, Compose pulls once.** `NoteScreen` assigns callbacks on the canvas (`onHistoryChanged`, `onSelectionChanged`, `onViewChanged`, `onPageStyleChanged`, `onLayersChanged`, `onPasteMenu`, `onTextRequest`, `onNotice`, ...) in a `DisposableEffect(canvas)`, which copy values into Compose state. The canvas never reads Compose state during drawing; it has its own copies (`zoomLocked`, `rotationLocked`, `shapeSnappingEnabled`, `pressureSensitivity`, `eraserVelocityScalingEnabled`, `fingerDrawEnabled`), refreshed from `ViewSettings` each recomposition.
- **Tool changes go straight to the canvas**: tapping a tool calls `sendToolsToCanvas()` from the same click, not through composition.

### Back button and system gestures

`NoteScreen` has one `BackHandler` that peels layers (`backAction` in `ui/PresentMode.kt`, covered by `SelectionAndPresentTest`): overlays → selection → Present → full screen → leave the notebook. `ScreenChrome` (same file) is the pure rule for what is visible in normal, full-screen and Present modes. The corner-wheel toolbar sits where the system Back and Home swipes start, so while it is docked the system bars are hidden (`systemBarsHidden`) and gesture zones are measured from `WindowInsets.systemGestures` (`DockInsets`).

### Keyboard shortcuts

`MainActivity.onKeyDown` (hardware keyboards): Ctrl+C / X / V / D copy, cut, paste, duplicate; Delete deletes the selection; Ctrl+Z undo; Ctrl+Shift+Z or Ctrl+Y redo; the zoom keys or Ctrl+= / Ctrl+- zoom by 25% steps (`KEY_ZOOM_STEP = 1.25`).

### Stacking and the palm

Floating chrome is stacked with `Modifier.zIndex`: pills and the dock around 2 (3 while one of the top popovers is open, `topChromeZ`), the paste menu 2.2, messages 2.5, the Present corner pill and the leave-full-screen pill 3, the full-screen colour wheel overlay 4. **Every floating surface applies `ignorePalm(isPalm)`** (`ui/InkToolbar.kt`): it consumes finger touches at the `Initial` pass while `canvas.isPenWriting`, so a resting hand cannot press the toolbar; the pen always gets through. `PenLabChromePill` and `PenLabPopoverSurface` do it for you.

## Screens

### Library (`ui/LibraryScreen.kt`, `ui/LibraryCards.kt`, `ui/LibraryLogic.kt`)

`LibraryScreen(...)` takes the data and one lambda per action (it holds no business logic). Pieces: `LibraryHeader` (search field, `ImportMenuButton`, New folder, Settings, New notebook; it wraps onto two lines below `PenLabLayout.headerNarrowBreakpoint`), `FolderTrail` (breadcrumbs), `SortButton`, `LibraryGrid` (a `LazyVerticalGrid` of: the Continue strip, course **shelves** at top level, folder cards, notebook cards; headings only where they add information), the empty states, `StorageBanner`, and the dialogs `NewNotebookDialog`, `MoveToFolderDialog` (shared, see below), `FolderColorDialog`, `TextPromptDialog` (rename, new folder). Cards (`NotebookCard`, `FolderCard`, `CourseShelf`) share `LibraryMenu` and a visible three-dot `CardMenuButton`; a long press opens the same menu.

Decisions are **pure functions with tests** in `ui/LibraryLogic.kt` and `ui/LibrarySort.kt`: `breadcrumbs`, `importMenuEntries`, `importFailureMessage`, `continueNotebooks` (`CONTINUE_LIMIT = 4`, top level only, only when there are more than 4), `sectionHeadings`, `titleMatches`, `relativeDayLabel` / `cardDateLabel`, `firstLaunchAction`, `startWritingCreatesNotebook`, the per-folder paper memory (`PaperDefaults`, `paperDefaultsFor`), `sortNotebooks`, `naturalComparator`. Cover images: `ui/Covers.kt` decodes and caches `cover.jpg` / `cover-dark.jpg`; `PaperPreview` (in `LibraryCards.kt`) draws a miniature sheet for each `PageStyle`.

### Note screen (`NoteScreen` in `MainActivity.kt`)

Hosts the canvas with `AndroidView(factory = { canvas })` and lays the chrome over it. The top chrome is `ui/CanvasTopChrome.kt`:

- `FileChromePill` (left island): back, file name (tap for `FileQuickMenuPopover`: recent files, Rename, Move to folder, Turn), `⋮` (`FileOptionsPopover`: Export PDF, Share, Present mode, Projector view when a display is connected, Settings, Bug / idea, plus plugin entries).
- Beside the left island, in one measured slot (`mediaPillWidthPx`, so a top-docked toolbar keeps clear of it): the recording pill of a media plugin (`ui/MediaPill.kt`) and the plugin status chips (`ui/PluginStatusChip.kt`, one per plugin status in `plugins/host/PluginStatusHost`, at most two). Where they show is `ScreenChrome.mediaPill` and `ScreenChrome.pluginStatus`.
- `PageConfigChromePill` (right island): search, `− 100% +` (the number opens `ViewPanel` from `ui/ViewReadout.kt`: zoom and rotation presets and locks, fit/home, Draw with finger, Settings), full screen, and the page-config button.
- `PageConfigPopover` with a `PenLabSegmentedControl` over `PageConfigTab` (`PAGES` for A4 notebooks only, `PAPER`, `LAYERS`): `PagesPanelContent` (`ui/PagesPanel.kt`: thumbnails, bookmarks, add/insert/delete), `PaperPanelContent` (`ui/ToolPanels.kt`), `LayersPanelContent`.
- `ui/SearchUi.kt`: `SearchPanel` and `SearchStepper` for in-notebook search; `PenLabSearchField` and the result list for library search.

The page edge can take the look's accent (`canvas.pageEdgeAccent`, from `InkColors.pageEdgeAccent`).

### Tool dock (`ui/ToolDock.kt`, `ui/ToolbarConfig.kt`, `ui/WheelGeometry.kt`)

- **What is on it**: `ToolbarItem` (enum in `ToolbarConfig.kt`: `PENS`, `ERASER`, `SELECT`, `FILL`, `TOOLS`, `MORE`, `UNDO_REDO`, `HIGHLIGHTER`, `TEXT`, `LAYERS`, `CLEAR`), ordered and shown/hidden by `ToolbarConfigState` (pure, serialised as `v1|penCount=..|order=..|visible=..`; items added in a later version are appended on read). `NoteScreen` turns `visibleOrderedItems` into `DockItem`s (`DockItem.Tool(index)`, `Undo`, `Redo`, `Paper`, `Instruments`, `Layers`, `More`, `Clear`) and `onDockItem` handles taps: tapping the selected tool toggles its panel (`togglePanel`); the lasso has no panel.
- **Where and what shape**: `DockSide` (`LEFT`, `RIGHT` = rail; `TOP`, `BOTTOM` = bar; `FLOATING`; four corners = wheel). `ToolDock` stores side, position along the edge and the floating centre, and the collapse flag. Dragging a grip (`Modifier.dockGrip`) calls `startDrag`; the toolbar becomes a ball (`ball` animatable) that follows the finger; `drop(release)` decides the shape with `DockDrop.resolveTarget` (corner if within `cornerReachPx` of two edges, an edge if within `EDGE_SNAP_DP = 76` dp, else floating) and projects a flick (`DockDrop.project`, same deceleration as a scrolled list) so a throw lands on the edge or corner it was thrown at. `ToolbarPlacementTest` and the `DockDrop` unit tests pin the rules.
- **The wheel** (corner): a round hub button; tap opens/closes; press and pull to a cell and release to pick; hold still `HOLD_TO_MOVE_MS = 650` to pick the toolbar up and move it. Geometry (ring radius, cell sizes, clear zones for the system gesture areas) is pure maths in `ui/WheelGeometry.kt` (`WheelGeometry.ring`, `colorRing`, `corner`, `edgeInset`), tested by `WheelGeometryTest`. The gesture handler is keyed only on `dock` and the corner; an older version keyed on the item list was cancelled mid-gesture by every recomposition (the "do it twice" bug).
- **Panels** open beside the cell they belong to. They live in `ui/ToolPanels.kt`: `ToolOptionsPanel` (pen style cards, `LineType` buttons, eraser mode and size, colour swatches, favourites), `InstrumentsPanel` (ruler, protractor, hold to snap), `MoreToolsPanel` (Insert tiles, Highlighter, Layers, plugin groups, Clear page), `PaperPanel`, `SelectionActions` (the floating Copy / Cut / Paste / Duplicate / Delete / Flip H / Flip V / More bar) and `PasteMenu`, `LayersPanel`. `ui/ColorWheel.kt` is the full-screen colour picker (a hue/saturation wheel with RGB sliders, recents and the eyedropper), `ui/MarkerWheel.kt` the highlighter's own palette wheel.
- **Sizes** are stored in dp and shown in millimetres through `mmPerDp`; favourites are per tool kind.

### Tool demos on hover (`ui/ToolDemos.kt`, `ui/ToolDemoCard.kt`, `ui/ClipPlayer.kt`)

Hovering the S Pen over a cell for `HOVER_DELAY_MS` (600) or holding it with a finger for `LONG_PRESS_MS` (500) opens a card beside the cell with a looping clip, the tool's name and one line (`DESIGN.md` has the rules).

- **Events, not modifiers.** `MainActivity.dispatchGenericMotionEvent` (stylus hover) and `dispatchTouchEvent` feed one `ToolDemoState`; `hoveredCell` hit-tests `ToolDock.cellCenters` within `cellReachPx`. No cell composable changes. A lift that ends a long press is turned into `ACTION_CANCEL`, so the tool is not picked. With the setting off this is one boolean per event.
- **State.** `ToolDemoState.shownKey` is the only Compose state; it changes when the card opens, moves to another tool or closes, and only `ToolDemoLayer` (inside `DockedToolbar`) reads it. `NoteScreen` sets `enabled`, `demoFor` (cell key → `ToolDemo`, from `ToolDemos.forItem`) and `blocked` (pen writing, dock dragged, panel open) in a `SideEffect`. Timers go through `DemoClock`, so `ToolDemosTest` drives them with a fake clock.
- **Placement.** `toolDemoCardPosition` reuses the panel placement (`computePanelBesidePlan/Position`) for rails and bars; from a corner wheel it goes diagonally towards the middle of the screen.
- **The clip.** `ClipPlayer` is a platform `MediaPlayer` on a `TextureView` (no library). In the card it sits in `ClipOverlay`, a non-clickable view added to the activity's content frame over the card's clip window: an `AndroidView` inside the card would join Compose's hit test and swallow a pen landing on it. The overlay and player exist only while the card is up. With motion off only the poster (`demos/<name>.webp`) is drawn.
- **Clips** are assets: `app/src/main/assets/demos/<name>.mp4` + `<name>.webp`, listed once (`BundledClips`); a cell whose clip is missing gets a text-only card. They are made with the debug demo player, see `tools/demos/README.md`.
- **`LoopingClip`** is the same player as a composable, for places where taking touches is fine (a plugin's page in Get plugins). It plays local files and assets only; a store clip must be downloaded by the catalog's own checked downloader first.

### Settings (`ui/SettingsSheet.kt`)

One `Dialog` with a header and a scrolling column of sections separated by hairlines: Appearance (`ThemeMode`, `AccentTheme` tiles, `PageThemeMode`), Writing & input, Toolbar (pen slots stepper, `DockPositionOption` control, the customise list with up/down and toggle per `ToolbarItem`, Reset), Storage (location row, Allow access, Trash), Plugins (rows, consent dialog), Updates, Help & feedback. Optional rows are shown by passing a non-null lambda (`onWelcomeGuide`, `onReport`, `onOpenTrash`, `onInstallPlugin`, ...). The texts of the trash manager are constants in `ui/TrashText.kt` so tests can read them.

### Get plugins (`ui/store/`)

The plugin store is one `Dialog` sheet, `PluginCatalogSheet` (`StoreSheet.kt`), hosted by `SettingsSheet` (which also asks the consent for each plugin it installed, from the controller's `consentWanted` queue). `StoreBrowse.kt` holds the sidebar (search + categories; `StoreNarrowFilters` below `CatalogStore.NARROW_SHEET_DP`), the grid (a `LazyColumn` of rows keyed by package, each row `IntrinsicSize.Max` so cards share a height), the skeleton, the message tiles and the no-results state. `StoreCard.kt` is the card, `StoreDetail.kt` the plugin's page. `StoreParts.kt` has the pieces both use: `StoreChip`, `StoreActionButton` (every install step on one button; the download fraction `CatalogController.progress` is read only in its draw phase and one small label) and `StoreStatus` (the line next to the button, including the checks list). Every decision (search, categories, columns, button face, status lines, icons for permissions and features, the select-mode queue `InstallQueue`) is pure Kotlin in `plugins/catalog/CatalogStore.kt`, tested by `CatalogStoreTest`. Debug builds have "preview every install state" under the cards, which shows each face of the card without installing anything.

### Dialogs and sheets

`NewNotebookDialog` (title, `NotebookFormat` segmented control, `PaperTile` grid), `RequestDialog` (Bug / Feature form; also holds `TextBoxDialog` and `RenameDialog`), `TrashDialog`, `ExportLookDialog`, `PdfCropDialog` (a full-screen dialog; see [PDF](pdf.md)), `FirstLaunchSheet` (live theme, accent and paper choices recolour the app behind it), `MoveToFolderDialog` (`ui/FolderPicker.kt`). All of them except the full-screen ones are built on `PenLabDialog`.

**Move to folder** is one dialog for all three places (a notebook from the library, the open notebook's file menu, a folder from the library): `MoveToFolderDialog`. The folders are a tree in a fixed-height `LazyColumn` (`PenLabLayout.folderPickerHeight`, so the dialog keeps one size), indented by depth (`folderTreeIndent`), each with its folder colour. The first row is the top level, called `LIBRARY_ROOT_LABEL` ("Notebooks", the library's first breadcrumb). The current place is marked "Current" and disabled; Move stays off until another row is chosen. "New folder in X…" opens a name field and selects the typed folder as a *pending* path: nothing is created until Move, which makes the path (as the old free-text field did), so Cancel leaves no empty folder. Moving a folder leaves out itself and its subfolders. The rows come from the pure `folderTree` in `ui/FolderTree.kt` (`FolderTreeTest`).

## Theme (`ui/theme/`)

`PenLabTheme` (`Theme.kt`) wraps the app in a **three-layer** design system:

| Layer | Where | What |
|---|---|---|
| 1. Primitives | `PenLabPrimitives` in `Color.kt` | Raw tonal ramps (slate, blue, copper, status colours, shadow colours). **UI code never reads these.** |
| 2. Roles | `penLabColorScheme(accent, isDark)` → Material `ColorScheme` (`BlueprintLightScheme`, `BlueprintDarkScheme`, `CopperLightScheme`, `CopperDarkScheme`); `PenLabExtendedColors` via `LocalPenLabColors` (`canvasBackdrop`, `floatingChrome`, `floatingChromeBorder`, `toolSelectedRing`, `iconDisabled`, `chipIdle`, `searchMatch`, `swatchEdge`, `success`, `warning`, `isDark`) | Material's `primary` **is** the accent. |
| 3. Component tokens | `PenLabComponentTokens` | Named aliases for components: `chromePillBg`, `panelBg`, `panelBorder`, `cardBg`, `chipIdleBg`, `chipSelectedBg`, `segmentSelectedBg`, `dialogBg`, `snackbarBg`, `selectionBarBg`, `toolCellSelectedBg`, switch colours, ... |

Prefer `MaterialTheme.colorScheme`, `LocalPenLabColors` and `PenLabComponentTokens` in new code. `PenLabColors` (an object) is a bridge for `DrawScope` and other non-composable code that cannot read a `CompositionLocal`; it reads the `Accent` singleton.

**Looks and modes.** `AccentTheme` is `BLUEPRINT` ("Cool slate & cobalt") or `COPPER` ("Warm stone & clay"). `ThemeMode` is `LIGHT`, `DARK`, `SYSTEM` (default `DARK`); `PageThemeMode` is `LIGHT` or `DARK` (default `DARK`). `Accent` (an `object` with Compose state) loads and saves them (`look` prefs), `PenLabTheme` resolves `SYSTEM` with `isSystemInDarkTheme()` and calls `Accent.syncResolvedDark` in a `SideEffect`. The UI theme and the **paper** are independent settings. `ThemeTokensTest` checks every look and mode combination (contrast and distinctness).

**Dark page is display-only.** `InkCanvasView.darkPage` makes the canvas show the page lightness-inverted; ink is stored in paper colours (`ink/InkColors.kt`: `pageOnScreen`, `deskOnScreen`, `onScreen(paperColor, darkPage)`, `invertLightness`, `pageEdgeAccent`). `invertLightness` flips HSL lightness and keeps hue, saturation and alpha (applying it twice gives the original); translucent colours (the highlighter) are also made 30% fainter on dark (`DARK_PAGE_TRANSLUCENT_FACTOR = 0.7`). Pictures that act as ink use a colour matrix in `ItemPainter` (RGB inverted then hue turned 180°) because plain RGB inversion turned red cyan. PDF pages never invert. Status-bar icon colour follows the paper while a notebook is open (`systemBarsOverDarkSurface`).

**Spacing and sizes** (`Spacing.kt`): `PenLabSpacing` (`xs` 4, `sm` 8, `md` 12, `lg` 16, `xl` 24, `xxl` 32 dp; `touchTarget` 48; `edgeMargin` 12) and `PenLabLayout` (named sizes: dialog widths, library gutter, card widths, icon sizes `iconSmall` 16 / `iconCompact` 18 / `iconMedium` 20 / `iconDefault` 22 / `iconLarge` 24, `menuIconWell` 32, `ringSelected` 2, `hairline` 1). **Shapes** (`Shape.kt`): `PenLabShapes` (`extraSmall` 6, `small` 10, `medium` 14, `large` 18, `extraLarge` 24, `pill`). **Type** (`Type.kt`): titles use Bricolage Grotesque (variable font `res/font/bricolage.ttf`, licence in `licenses/`) through `TitleFont`; body, labels and controls use the system face; `PenLabTextStyles` has the extra styles (tabular figures, badge, line-type label). `TypographyDisciplineTest` fails the build if `.sp` appears outside `ui/theme/`: add a style to `PenLabTextStyles` instead of writing a font size inline. Folder colours: `FolderPalette.kt` (nine colours).

**Surfaces**: `Modifier.softShadow`, `floatingChromeSurface` (shadow + clip + background; on light theme an optional 0.5 dp hairline) and `flatCardSurface` (1 dp hairline, no shadow). One depth cue per surface.

**Icons**: `ui/Icons.kt` exposes `PenLabIcons` (Phosphor icons, mostly the Duotone weight); add an icon there and use `PenLabIcons.Name`.

## Shared components (`ui/components/`)

`ChromeComponents.kt`:

| Composable | Use |
|---|---|
| `PenLabChromePill` | Floating island (top-bar pills, selection bar). Shadow, clip, palm guard, 48 dp minimum height. |
| `Modifier.insetPillClickable` | A tappable pill in a bar whose hit area is the whole bar height while the visible shape is inset. |
| `PenLabIconButton` | 48 dp icon button, press scale read in `graphicsLayer`, tonal highlight when `selected`. |
| `PenLabSegmentedControl<T>` | One-of-N control; the chosen segment is solid primary. |
| `PenLabPopoverSurface` | The anchored popover container used by every panel and menu. |
| `PenLabChoiceChip` | "Pick one place" chips; the chosen one shows ring, tint **and** a check. |

`MenuAndDialogComponents.kt`:

| Composable | Use |
|---|---|
| `PenLabMenuItem(label, onClick, icon, subtitle, trailingText, showChevron, destructive, enabled, trailingContent, horizontalPadding, iconWell)` | The standard menu row, at least 48 dp tall. With `iconWell = true` (popover menus) the icon sits in a `PenLabIconWell`. |
| `PenLabIconWell(tint)` | The accent-tinted 32 dp rounded square behind a menu icon (14% of the tint); error colour for destructive rows. |
| `PenLabMenuSectionTitle` | A firm group title inside a popover ("Share this notebook", "In class"). |
| `PenLabMenuTiles` / `PenLabMenuTile` | A row of large tap targets at the top of a menu (the Insert tiles). |
| `PenLabPluginGroup(name)` | One plugin's actions in their own card, with the plugin's name and a "Plugin" tag, so a reader can tell PenLab's own entries from an add-on's. `PluginActionGroups(actions: List<MenuAction>)` in `ToolPanels.kt` groups by plugin. |
| `PenLabSectionHeader`, `PenLabSwitchRow` (+ `penLabSwitchColors`), `PenLabSliderRow` (live preview, slider, favourite chips) | Settings and panel rows. |
| `PenLabDialog(title, onDismiss, primaryLabel, onPrimaryClick, primaryEnabled, destructive, secondaryLabel, subtitle, maxWidth, body)` | The one dialog container: pill primary (error colour when `destructive`), text secondary ("Cancel", or null for none), scrollable body, `imePadding()`. |
| `PenLabSnackbar`, `PenLabEmptyState` | Toasts and empty screens (one primary and at most one secondary action). `ToolbarMessage` (in `ToolPanels.kt`) is the in-canvas message pill used for hints and snackbars. |

## Motion (`ui/Motion.kt`)

Every UI animation goes through `Motion.spring(...)` / `Motion.tween(...)`, so one setting scales, slows or turns them off. `MotionSpeed` is `OFF`, `SLOW` (factor 1.8), `NORMAL` (1), `FAST` (0.55). The effective speed is `OFF` while Android's "Remove animations" (`ANIMATOR_DURATION_SCALE` = 0) is on; until the user picks a speed, the setting follows Android's scale (`resolveSpeed`, `speedForSystemScale`; `Motion.refreshSystem` runs in `onResume`). Springs scale stiffness by `1 / factor²`. **The page itself (ink, pan, zoom) never animates**, so motion cannot slow writing. Animated values are read in the **draw phase** (`graphicsLayer { ... }`), so an animation frame never re-runs a composition; undo, redo and gestures do not animate. `MotionTest` covers the speed rules.

## Design rules: what is still true in `DESIGN.md`

Where the code and `DESIGN.md` disagree, **the code wins**. Still true and worth keeping:

- The page is the product; UI stays at the edge and never moves while the pen writes; nothing in the UI may cost a frame of ink (toolbar state changes on page changes, never per pen sample).
- Few choices visible at once; options live in panels opened by a second tap; every action can be undone, so confirmation dialogs are kept for what cannot be (permanent delete).
- Assists act only after the pen pauses or lifts (hold to snap after 500 ms; strokes under 48 dp are ignored); never build a guide that reacts ahead of the hand.
- Lasso handles (four corners proportional, four edges one-way, free rotation handle above the box), clipboard that lasts across tools, dark page that is display-only, Bricolage Grotesque titles, `AccentTheme` tokens with Material's primary as the accent, full screen as a top-bar button, ink pictures inverted with the hue kept.

**Outdated in `DESIGN.md`** (checked against the code):

| `DESIGN.md` says | The code does |
|---|---|
| The toolbar is a vertical pill on the left edge; it docks left or right; the left-handed alignment is a single constant. | The dock defaults to `TOP` and can be a rail, a bar, a floating bar or a corner wheel on any edge or corner (`DockSide`, **Settings › Toolbar › Dock position**). The 56 dp pill spec describes the legacy strip in `ui/InkToolbar.kt`, whose `InkToolbar` and `ToolbarWithPanel` composables are no longer used by `NoteScreen`; the file is still needed for `ignorePalm`, which every floating surface uses, and for the `PAPER_CELL` / `INSTRUMENTS_CELL` constants (the rest of it, including `ToolbarPlacement`, which only `ToolbarPlacementTest` and the legacy strip reference, is a candidate for clean-up). |
| Pen types Pen / Pressure / Fountain; starting pens black, blue, red. | `PenStyle` is `BALLPOINT` ("Ballpoint"), `PRESSURE`, `FOUNTAIN`; 1 to 6 pen slots (default 4), each remembering colour, width, style and line pattern. |
| Paper can be blank, lined or dotted. | Nine styles (`PageStyle`), spacing per notebook. |
| The zoom pill reads "zoom% angle°". | It shows only the zoom percentage; rotation is in the panel it opens. |
| Animations and the Blueprint / Copper looks are switched in the zoom readout panel. | Animations are in **Settings › Writing & input**, the looks in **Settings › Appearance**. |
| Paste opens from holding the pen still for 500 ms. | With the lasso it is 500 ms; with a pen it is about 1.1 s (`HOLD_MS` + `PEN_PASTE_EXTRA_HOLD_MS`). |
| Clear is its own toolbar group. | Clear page is in the **More** panel (or can be pinned from Settings); the "Page cleared" message with **Undo** is still shown (`clearPageWithUndo` in `MainActivity.kt`). |
| Onboarding is left out. | There is a Welcome sheet (`ui/FirstLaunchSheet.kt`). |
| The eraser is a circle only. | It also has a partial-stroke mode and speed scaling. |
| Toolbar contrast figures, sizes and motion durations in the toolbar table. | Not re-measured here; treat them as history and check the tokens in `ui/theme/` and the dock code. |
