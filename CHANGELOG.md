# Changelog

All notable changes to PenLab are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/) (0.x means the app and its plugin API are still changing).

## [Unreleased]

## [0.1.11] - 2026-12-25

### Fixed

- Pages added just before a notebook was closed could be missing when it was opened again at once, or after its locked folder was unlocked.
- When a save fails because the storage is full, PenLab keeps the writing and tries again until it is saved, and says so.
- A notebook whose file can't be read no longer opens as an empty one. PenLab says so and leaves the file alone, and an export of it fails instead of making an empty PDF.
- Locked folders: moving the library to Documents/PenLab now takes the recovery key along, also for a library that was moved earlier.
- Locked folders: **Empty trash** leaves notebooks from a locked folder alone, and the trash no longer lists them after you restore or delete another one.
- Encrypted folders: fills, PDF crops, pasted photos and the names of a renamed folder's notebooks are encrypted like the rest. What an older version left readable is encrypted when you open the notebook. A photo copied out of an encrypted notebook can be read where you paste it.
- Importing a very large PDF no longer closes the app.
- A plugin's new page goes after pages you have just added, not over them.
- When a plugin opened the notebook you were already in, the old page stayed on the screen and what you wrote on it was not saved.
- PenLab notices when a lecture recorder has stopped by itself, so the recording pill no longer shows a recording that has ended. The message about it stays until you press OK.

## [0.1.10] - 2026-12-23

### Added

- Share or export only some pages. **⋮ › Share this page** sends the page on screen straight to the share sheet; **Share** and **Export PDF** ask for all pages, this page, or pages you choose by their pictures: tap them, hold and drag for a run, or type numbers such as `3, 5-7` in a long notebook. The file name says which pages it holds, and nothing of the other pages is in the file.

### Fixed

- Closing a PDF notebook while a page was still being drawn could crash the app.

## [0.1.9] - 2026-12-13

### Added

- Projector paper: **Settings › Appearance › Projector paper** (also in the ⋮ menu while a projector is connected) lets the projector show **Light** or **Dark** paper whatever the tablet shows, or **Same as tablet** (the default). It applies to Projector view and to screen recordings of the page; Present mode still mirrors the tablet. PDF pages stay white in every mode.

### Changed

- Lasso and equations: a loop picks up an inserted equation (vector ink) only when it covers enough of the glyphs themselves, by the same rule as handwriting, and a drawn line only when it crosses them. Grazing the equation's box or circling empty space round it no longer selects it. Photos and text boxes still go by their box.

### Fixed

- Moving the toolbar wheel: the ball stays under your pen or finger instead of trailing behind it.
- Filling a selected shape no longer holds up the screen while the fill is worked out and saved; it now runs in the background, like the Fill tool.
- Projector view: scrolling no longer skips frames, and the page reaches the projector one frame sooner.

## [0.1.8] - 2026-12-09

### Added

- Vector ink for plugins: a plugin can place an ink picture as SVG (filled shapes) instead of a PNG. PenLab keeps it as SVG and draws it as paths in the ink colour, sharp at any zoom, in thumbnails, on the projector and in PDF exports, and light on a dark page like other ink. The SVG can carry what it was made from (the LaTeX of an equation); a selected one goes back to the plugin as it is, so the plugin can edit it and replace it. New host feature `vector-ink` and `ResultItem.vectorInk` in the SDK; see docs/plugins/data-model.md, "Vector ink".
- Inserted equations (vector ink) wrap tightly: the item is trimmed to its glyphs, a tap picks it up only on its ink (a tap in a gap reaches what is under it), and when selected on its own it shows as a clear film shrink-wrapped round the glyphs instead of a dashed box, with the usual handles. It moves, turns and resizes as one group.

- Selection › Colour: recolour the selected strokes with a pen colour (or the pen's own custom colour) in one undo step. Highlights keep their transparency; pictures and text are left as they are.
- Ruler: while you turn it with two fingers it settles at level (within 4°) and at every 15° step (within 2°), with a light tick as it clicks in. Double-tap the ruler or protractor with one finger to put it back to level. The Ruler & shapes panel has one-tap angles (0°, 30°, 45°, 60°, 90°) while the ruler is out.

### Fixed

- Strokes no longer turn jagged or grow thin spikes the moment the pen lifts, seen on some S Pen phones. The finished stroke is drawn by a different path than the live one, and Jetpack Ink 1.0 had a floating-point precision bug there on some devices. PenLab now uses Jetpack Ink 1.1 (alpha 13), which fixes it, and pins its stock pen and highlighter shapes so saved notebooks look the same.
- Tool demos: moving from a tool with a clip to one without (Fill, Text) left the previous clip playing beside the toolbar. The clip now stops and hides as soon as its window goes.
- On a phone-width screen a notebook page fitted to the screen no longer shows its ink from a softer page picture; pictures are kept for really zoomed-out views.

### Changed

- Phones: the notebook's top bar fits. On windows under 600 dp, zoom − and + leave the bar (the zoom readout's presets and pinch remain) and Full screen moves into the zoom readout's panel. The file title takes the room that is left, down to its chevron. Under 380 dp, Search moves into the ⋮ menu. Before, the right island covered the title and the file menu. Tablets are unchanged.
- Phones: the file menu stays on screen; the top bar, its chips and the full-screen exit keep clear of a cutout or the 3-button nav bar in landscape; search results stop above the keyboard; a background-work pill sits under the bar instead of over it.
- Phones: the toolbar drops Undo and Redo first when it does not fit (the two- and three-finger taps cover them), as DESIGN.md always asked; toolbar panels stay out of the status and navigation bars.
- Phones: the toolbar no longer hides tools past the screen edge. A top or bottom bar under 600 dp keeps what fits (the tool in use, eraser, lasso, then the pens in order, Fill, Ruler) and always keeps More; whatever did not fit is at the top of the More panel, one tap away. The bar has one grip and no collapse button there. On a 360 dp phone More used to be scrolled out of sight.
- Phones: the corner wheel and its round button are a fifth smaller (on windows whose shorter side is under 600 dp), and the wheel's spinning pen rings come back on phones. They used to need a tablet's room, so a phone always got the rectangular panel. The rings close in round the smaller hub and fall back to the panel only where even that does not fit (a phone under about 380 dp tall, on its side).
- Phones: in landscape the pen options panel no longer runs off the screen or over the file and page buttons. In a window under 500 dp tall it lays its sections out in two columns (size and nib on the left, colour and line pattern on the right) and stays below the top buttons; what is still left scrolls inside it.
- Phones: the selection bar keeps Copy, Paste, Colour, Delete and More; Cut, Duplicate and the flips are in More, instead of scrolling off the edge.
- Phones: the library's New folder and Settings buttons are as tall as Import and New beside them, and at the top level the grid/list switch and Sort sit beside "Notebooks" (a row saved).
- Phones: the library uses tighter gutters and smaller cards (two a row on a 360 dp phone instead of one), shorter header buttons ("New", Import as an icon), a list view with pages and date under the title, and puts the folder controls on their own row so the folder name has room. The grid/list switch is a full 48 dp tall.
- Phones: dialogs use 16 dp padding and keep clear of the system bars; the folder picker's list fits a landscape phone; the PDF crop dialog fills the screen without its thumbnail strip; the plugin store's select bar keeps room for the count.

## [0.1.7] - 2026-12-09

### Added

- Tool demos on hover: hold the S Pen over a toolbar tool (or press and hold it with a finger) and a small card shows a short looping clip of the tool at work, with its name and one line on what it does. Pens, highlighter, both erasers, lasso, ruler and shapes, and the laser have clips; fill and text show text only. Never while writing; any touch closes it; reduced motion shows a still frame. Switch: Settings › Writing & input › Tool demos on hover (on by default).
- For developers: a debug-only demo player that replays synthetic handwriting as real stylus input, used to record the clips (`tools/demos/`). Release builds contain none of it.
- Automated release QA (`tools/qa.sh`, `app/src/androidTest`): builds a side-by-side `.qa` copy and runs the release checks on a tablet or emulator in minutes, with screenshots, frame times and a PASS/FAIL report per area; it can never touch the real app's notebooks. `--tool-demos-ab` also measures the tool demos' cost (ON vs OFF). See docs/develop/qa.md.
- **Get plugins** has a page for each plugin: tap a plugin to see what it does, what it can do, the permissions it asks for and why, what's new in this version, screenshots when there are some, and details (version, size, last updated, what it needs, licence, package). The words come from the plugins collection's `index.json` (a new optional `store` object per plugin); older lists without it still work and show name and summary. The install button now reads **Get**. Installing and the checks before it are unchanged.
- **Get plugins** is a new store sheet over the page: categories with counts and a search on the left (chips in a narrow window), cards in three columns on the right, and a page for each plugin with a header band, "What it can do" as tiles and each permission as a chip with its reason. One install button everywhere shows every step: it fills with the download's progress, the card opens to tick off the three checks (size, SHA-256, signing certificate) one by one, then "Installing" while Android asks. A failure says "Failed. Nothing installed." with Retry; an update shows its first change and "Update to x.y"; an installed plugin offers its Settings. Loading shows the grid's shape, and empty or offline lists sit next to an "Install from a file" tile. **Select** installs several plugins one after another (Android still confirms each new one) with one summary at the end. Colours follow the Blueprint and Copper looks. The checks before install are unchanged.
- **Get plugins** can show short example clips on a plugin's page, before its screenshots: silent and looping, the poster first, only the clip in view plays, and reduced motion shows the poster only. They come from a new optional `clips` list in a listing's `store` object (format still 1; older PenLab versions ignore it) and are downloaded only while shown, checked like an APK (address, size, SHA-256) before they play.

## Shipped in 0.1.2 to 0.1.6, not listed at the time

These changes reached the app in releases between 0.1.2 and 0.1.6 but were left out of their notes.

### Added

- Laser pointer: a Laser button next to the tools, only while the page is being shown live (Present mode, Projector view, or while the app's window is being screen-recorded on Android 15+). The pen leaves a short red trail that fades out in under a second; it is never saved, never part of undo, and never in exports or sent to plugins. The S Pen side button still erases. Needs the normal permission `DETECT_SCREEN_RECORDING`.
- Pen options as spinning rings round the corner wheel (size, colour, pen, line), in place of the options panel in the wheel shape.
- Library sidebar and a list view for the library, next to the cover grid.
- Plugins can contribute their own stroke family and layer (in progress).
- Plugin screens can hand long work to PenLab (`background-work`): the screen closes, PenLab shows a pill with a timer and stop, and places the result when it is ready, so text boxes and the keyboard work meanwhile.
- A clear message when two plugins try to use the same plugin id.
- **Get plugins** (Settings › Plugins, and the toolbar's More panel while it has no plugins): lists the PenLab plugins collection and installs or updates a plugin with one tap. Downloads come only from the `penlab-app/plugins` GitHub releases and are checked (size, SHA-256, package, signing certificate) before Android is asked; one anonymous request, nothing about you is sent.
- A daily check for a new PenLab release (in progress).
- Stroke smoothing setting (Off / Light / Strong) under Pressure sensitivity. Light is how strokes were always drawn and stays the default; the tip of the line never lags the pen.
- Open-source project files: CI, contributing guide, code of conduct, security policy, issue and
  pull request templates.

### Fixed

- A tap on empty page now lets go of a tapped photo or diagram with any tool, not only the lasso.
- PDF pages no longer flicker between sharp and blurry when zoomed in: the pages made ahead of
  time could push the page in view out of memory, over and over.
- Diagrams from a plugin come out about the size of the drawing they were made from (they were
  sized against whatever was selected when the result arrived, often nothing, so full size).
- The page can be panned while a plugin works on the selection (a finger on the selected drawing
  used to drag it instead).
- A straight line pulled longer after hold-to-snap keeps its direction unless turned deliberately;
  dragging a selected line's end snaps to the line more readily.

### Changed

- The eraser grows sooner and more (up to 3x) when swept quickly.
- Notebook covers on the canvas are cropped to fill the cover (in progress).
- General cleanup of the code base.


## [0.1.6] - 2026-12-08

### Fixed

- Turning an A4 notebook to landscape no longer adds a page: ink near the bottom of a portrait page used to spill onto a new page (3 pages became 4). Each page's writing now stays on its own page, scaled down only if it does not fit the turned page, and turning back puts every stroke and item exactly where it was.
- The library no longer logs "Unreadable notebook details" on every refresh for a folder in Documents/PenLab that is not a notebook (no notebook.properties); a damaged notebook is logged once per session.

### Changed

- **Move to folder** is one cleaned-up dialog everywhere (library notebook, open notebook, folder): a scrollable folder tree with folder colours instead of a wall of chips, the current folder marked, Move only enabled once you pick another place, and **New folder…** to make a folder inside the chosen one (replaces the typed folder path).
- The **Paste** button (and Ctrl+V) puts the pasted copy in the middle of the visible page, not where it was copied from (which in another notebook could be the top-left corner under the top bar). Pasting again steps along from the last copy as before.

## [0.1.5] - 2026-12-08

### Fixed

- Present mode: the lasso works (select, move, resize, copy, paste, delete). The tablet shows the selection box and buttons; the projector and page recordings show only the content moving, never the box or handles.
- Laser pointer: the trail is one smooth, continuous line instead of a string of dots (each joint drew the see-through glow twice).
- A plugin you switched on stays covered by your consent only as long as it is the same: if an update adds something sensitive (page recording, reading notebook names, a new permission) or it comes signed by another certificate, it is switched off until you agree again. A key change the plugin proves with Android's signing lineage does not ask. Plugins you allowed before this version are not asked again.
- Plugin status updates no longer cost one screen redraw each: a burst shares one, and statuses from plugins that are switched off cause none.
- Tapping "Install the update" twice started two downloads into the same file, which could end with no APK to install. A second tap now does nothing while the download runs, each download has its own temporary file, and a download that cannot be put in place is reported as failed.
- A page capture or status chip could stay on for good when a plugin sent an owner token from PenLab's own process (its end can't be watched); such tokens are now refused.
- SDK `PenLabPageCaptureClient`: a capture restarted after PenLab came back could reach PenLab after `stop()` and keep recording; restart and stop are now sent one after the other.
- `tools/release.sh`: a failed release now always removes its tag (also from GitHub when it was already pushed), checks ANDROID_HOME before tagging, and refuses to release with untracked files in the tree.
- Page recording by a plugin now stops when the plugin is switched off, or switched off after a crash; a plugin switched off after a crash can no longer start one.
- Undo after reopening a notebook could apply steps saved for different strokes when only the number of strokes matched. The saved undo history now carries a fingerprint of the strokes and is dropped if it does not match (history saved by older versions is dropped once).
- A plugin adding a page to a notebook whose page file could not be read replaced the whole notebook with that one page. An unreadable page file is now never overwritten (turning a notebook was affected the same way); PenLab says it could not be read instead.
- The last strokes saved when closing a notebook could be lost if the library search or the covers read that notebook at the same moment: their read deleted the save in progress. Reads now never touch a save that is still being written.

### Changed

- Projector view is much lighter while you write: the page is cached in a GPU layer at the projector's size (same pixels), so each committed stroke costs about 11 to 17 ms of projector drawing instead of 72 to 82 ms (5 to 15 ms instead of 105 to 175 ms on a throttled tablet), and panning no longer rebuilds the stroke list on the main thread every frame.
- A4 notebooks: a faint blank page now always waits after the last page. Writing on it (or pasting,
  dropping a selection, adding a text box or photo) makes it a real page, in one undo step with
  what was placed; a new faint page then appears after it. The faint page is never saved, counted,
  exported or shown to plugins. This replaces "pull to add a page", which needed about 400 dp of
  finger travel and a hold, and the page that appeared when writing in the bottom fifth of the last
  page (it left an empty page at the end of every notebook). Scrolling now stops when the faint page
  is fully in view.

## [0.1.4] - 2026-12-08

### Added

- Plugin status chips (`plugin-status`): a plugin can show something that is going on (a screen recording, say) as a chip in the top bar, beside the file name, with a dot, a running time that stops while paused, its own buttons (pause, resume, stop) and a gear for its settings. A tap on the time opens the plugin's controls. Shown in normal and full screen; in Present mode only with the tools. The chip goes when the plugin is switched off or its app stops. SDK: `PluginStatus`, `PenLabStatusClient`, `penlab:status-action`.
- Page capture (`page-capture`): a plugin that records can have PenLab draw only the page (paper, ruling, PDF, pictures, ink, the line being written, the laser) into its own video, without the toolbar, chips or notifications, and without Android's screen-capture dialog. All tools stay usable while recording. Only for a plugin that declares the new `pageCapture` capability (the consent dialog and Details say so) and is switched on, while PenLab is open; one at a time. The laser is offered while the page is recorded. SDK: `PenLabPageCaptureClient`, `IPenLabPageCapture`.
- A plugin can name its settings screen (manifest `settings`): Settings › Plugins then shows a Settings button on its row.

### Fixed

- Updates install over every earlier version: 0.1.3 was signed with a new key, so phones with 0.1.0–0.1.2 refused it ("package conflicts"). Releases now carry Android's key-rotation proof from the first key to the new one.
- The in-app updater always downloads the release afresh instead of reusing an earlier, possibly wrong, file.
- Lint error in the stroke-smoothing code that failed CI.

## [0.1.1] - 2026-11-28

### Changed

- Library menus (notebook, folder and Import) use the same icon style as the notebook menus.
- First update published after 0.1.0, to test updating through the app and Obtainium.

## [0.1.0] - 2026-11-28

First public test release.

### Added

- Notebooks with A4 pages, endless canvases, and PDFs you can write on and export.
- Pen-only ink with palm rejection; two-finger tap to undo, three-finger tap to redo.
- Lasso select, move, resize, copy and paste, with edge scrolling.
- Folders, library sort (Recent, Name, Kind) and a trash with restore.
- Present mode and projector view for class.
- Bug / idea form that sends a report through the share sheet.
- Updates from inside the app (Settings › Updates) and plugins installed from a file.

[Unreleased]: https://github.com/penlab-app/penlab/compare/v0.1.11...HEAD
[0.1.11]: https://github.com/penlab-app/penlab/compare/v0.1.10...v0.1.11
[0.1.10]: https://github.com/penlab-app/penlab/compare/v0.1.9...v0.1.10
[0.1.7]: https://github.com/penlab-app/penlab/compare/v0.1.6...v0.1.7
[0.1.6]: https://github.com/penlab-app/penlab/compare/v0.1.5...v0.1.6
[0.1.5]: https://github.com/penlab-app/penlab/compare/v0.1.4...v0.1.5
[0.1.4]: https://github.com/penlab-app/penlab/compare/v0.1.1...v0.1.4
[0.1.1]: https://github.com/penlab-app/penlab/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/penlab-app/penlab/releases/tag/v0.1.0
