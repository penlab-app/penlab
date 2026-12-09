# PenLab design notes

How the UI is meant to look and behave, and why. Read this before changing the toolbar.
Decided from the maintainers' choices, a review of other pen apps' manuals and user
feedback, and a critique against usability heuristics, accessibility, edge cases and motion.

## Principles

1. The page is the product. UI stays at the edge, small, and never moves while the pen writes.
2. Nothing in the UI may cost a frame of ink. Toolbar state changes on page changes, never per
   pen sample.
3. Few choices, visible at once: no scrolling inside the toolbar; sliders and the colour wheel live in panels opened by a second tap.
4. Every action can be undone, so nothing needs a confirmation dialog.
5. Nothing moves on its own while the pen is writing. Assists act only after the pen pauses
   (hold to snap) or lifts. A straight-writing guide line in another app was reported as
   "fighting you ... faster than you". A guide that reacts ahead of the hand
   feels like being chased; never build one. (If the ink itself ever feels like it leads the
   pen, the motion prediction is the first thing to turn down.)

## Decisions

- Toolbar: vertical pill, starting on the left edge; movable. It docks to the
  left or right edge and keeps the height it was dropped at; panels open towards the page.
- Pen types: Pen (even), Pressure, Fountain (slanted nib).
- Hold to perfect shapes: hold 500 ms at the end of a stroke; line, arc,
  triangle, rectangle/square, ellipse/circle. Overshoot past the start is trimmed and rounded
  corners are merged, because triangles were finicky. A haptic tick confirms; one undo removes it.
  Strokes under 48 dp are ignored so pausing inside a letter never turns it into a shape.
- Starting pens: black, blue, red.
- Dark page that is display-only: ink is stored in paper colours and shown lightness-inverted,
  so exports are ink on white.
- The eraser covers an area (a circle), and paper can be blank, lined or dotted.

- Lasso: select, move, resize (four corners keep proportions, four edge
  midpoints stretch one way), rotate (handle on a stem above the box, any angle, no snapping:
  a free range was requested), cut, copy, duplicate, mirror, delete. The box is drawn on the
  page, so it turns with the page view. A selection can be dragged
  with any tool; the clipboard lasts across tools until cleared.
- Paste opens from holding the pen still on the page (500 ms, only when the clipboard has
  something), not from a button that sits on screen. The selection's buttons float above its box; a lone Paste button
  shows at the top while the lasso is picked and something has been copied.

- Page view readout: top-right pill "zoom% angle°", tap for
  editable presets and zoom/rotation locks. No snapping of the page angle while turning;
  presets give exact values.

- Looks (the UI felt too bland): two switchable looks, **Blueprint** (blue) and **Copper**, in the
  zoom readout panel under Animations. Each tints the neutrals slightly and owns one accent, used only for
  meaning (picked tool, acting buttons, switches, progress). Tokens:
  `AccentTheme` in `ui/theme/Color.kt`; Material's primary is the accent.
- Titles use Bricolage Grotesque (variable, OFL, `res/font/bricolage.ttf`); body, labels and controls stay
  on the system face. Licence in `licenses/`.
- Full screen is a button on the top bar, not in the ••• menu.
- A plugin's ongoing state (a screen recording) is a chip beside the file island: dot, time, its buttons, a gear. The
  state was invisible and pause/stop sat behind a menu; a chip shows it at a glance and stops it in one tap. It stays in
  full screen. In Present mode it shows only with the tools (pencil button), because the projector and a screen
  recording would put it in front of the class. Two chips at most; nothing pulses. Plugin settings also get a
  Settings button on the plugin's row in Settings › Plugins (they were only in the More panel).
- Pictures that act as ink (equations, diagrams, fills, covers) are shown on the dark page lightness-inverted
  with the hue kept (RGB invert + 180° hue turn), never a plain RGB inversion (that turned red cyan).

## The toolbar

| Part | Spec |
|---|---|
| Pill | 56 dp wide, fully rounded, 12 dp from the edge, 1 dp hairline, no shadow; a 26 dp grip at the top drags it |
| Cells | 48 x 48 dp touch targets; marks inside are 22 dp (26 dp when selected) |
| Tools | pens are dots, the highlighter is a square chip, the eraser is an icon: shape as well as colour |
| Selected tool | 2 dp ring at 36 dp plus the larger mark |
| Groups | tools / undo, redo / paper, clear, separated by short hairlines |
| Second tap on the selected tool | opens a panel beside that cell: pen type (pens only), size slider in mm with editable favourites (no fixed set of values), 8 pen or 4 highlighter colours |
| Panels | 16 dp radius, same surface as the pill; a pick applies and closes; pen-down on the page closes |
| Clear | set apart from undo/redo; shows "Page cleared · Undo" for a few seconds |
| Short windows | undo/redo hide first (the 2- and 3-finger taps cover them); the rest scrolls. `fitDockItems` in `ToolDock.kt` |
| Palm | fingers on the toolbar are ignored while the pen is writing and for 250 ms after |

Motion: tool switch 120 ms ease-out, press scales to 0.94 on a stiff spring, panels fade and
grow from the strip's edge in 140 ms and fade out in 90 ms. Undo, redo and gestures do not
animate. Animated values are read only in the draw phase (`graphicsLayer`), so an animation
frame never re-runs the toolbar's composition.

The strip and its panel are placed by one layout (`ToolbarWithPanel`), not by position
callbacks. The chosen tool is sent to the canvas directly from the tap that changes it.

## Colours

UI colours are in `ui/theme/Color.kt`; ink and page colours in `ink/InkTool.kt` and
`ink/InkColors.kt`. Measured contrast on the toolbar (#2A2C2F): icons 11.1:1, disabled icons
2.8:1, blue pen 4.2:1, red pen 2.7:1 (hence the thin edge on every swatch).

## Left out of the first version on purpose

The lasso, shapes, layers, colour wheel and size slider were added later, each behind a
second tap or a panel so the default view stays small. The rest is still left out:

auto-hiding toolbar, onboarding. Each adds a mode or a control; the kill criterion is
"too complicated or bloated". (Plain text tooltips are still out; tool demos on hover replaced
them, see below. Onboarding later came back as the Welcome sheet.)

## Tool demos on hover (added 8 Dec 2026, at the maintainer's request)

Asked for in the maintainer's words: "U know how in photoshop when u hover over a tool it shows a
little example video? Can we do that?" Hold the S Pen over a toolbar tool for 600 ms and a card
opens beside it: a 2 to 4 second looping clip of the tool at work, its name and one line. With a
finger, press and hold the tool for 500 ms (sliding along the toolbar then shows each tool's card;
lifting closes it and does not pick the tool).

- **Settings › Writing & input › Tool demos on hover**, on by default. Off turns off pen hover
  and the finger long press together.
- **Never while writing:** no card while the pen writes or just lifted, while the toolbar is
  dragged or a panel is open; any touch closes it. The card takes no touches at all (the clip
  is a non-clickable view outside Compose), so a pen landing on it writes on the page.
- **Cost:** with the setting off, one boolean per hover or touch event. On, a hit test against
  the toolbar's cell centres per hover event; state changes only when the card opens, moves or
  closes. One player, created when the card opens and released when it closes.
- **Placement:** where the tool's panel would open (beside a rail, under a top bar); from a
  corner wheel, diagonally towards the middle of the screen.
- **Reduced motion** (Animations off, or Android's Remove animations): the card shows the
  clip's poster frame, the finished result, and nothing plays.
- **TalkBack:** the card is informative only and hidden from accessibility; the tools keep their
  descriptions.
- **Clips** are recorded on dark paper by a debug-only player that replays synthetic
  handwriting (never anyone's real notes): `tools/demos/`. Cells without a clip (fill, text)
  get a text-only card; actions (undo, redo, More, paper, layers) get none.
- **Look:** the mockup boards offered ten cards; until one is picked this follows the "rich card
  beside the tool" option without its loop bar: the panel surface, a 16:10 clip window, the
  name in titleSmall and the line in bodySmall.

## Phones (added 9 Dec 2026)

PenLab is built for tablets, but it is used on S Pen phones too. Tablets keep everything above; windows under
600 dp wide (phones) adapt. Each rule is decided from the window's width, never from "is this a phone".

- **Top bar** (`TopChromeFit` in `CanvasTopChrome.kt`): the two islands did not fit side by side (about 335 + 168 dp
  on a 360 dp screen), so the right one covered the title and the file menu. Under 600 dp, zoom −/+ leave the bar
  (the readout's presets and pinch remain) and Full screen moves into the readout's panel; the title takes what
  the right island leaves (`fileTitleMaxWidthDp`), down to its chevron. Under 380 dp, Search moves into the ⋮ menu
  and the bar's dividers go.
- **Insets:** phones put the cutout and the 3-button nav bar at the sides in landscape, so the top islands,
  toolbar panels and dialogs keep clear of `safeDrawing`, not only the status bar.
- **Toolbar** (`overflowDockItems` in `ToolDock.kt`): a top or bottom bar under 600 dp has one grip and no collapse
  button, and never scrolls cells out of sight. Undo and Redo leave first (the finger taps cover them); then it keeps
  what fits in this order of need: the tool in use, eraser, lasso, the pens in order, Fill, Ruler & shapes. **More**
  always stays, and the cells that did not fit head the More panel as a "Tools" row (`DockOverflowRow`), working as
  on the bar. On a 360 dp phone: three pens, eraser, lasso, More.
- **Corner wheel** (`PHONE_WHEEL_SCALE` in `ToolDock.kt`): when the window's shorter side is under 600 dp the wheel,
  its cells and the round button are drawn at 0.8 (`ToolDock.wheelScale`, `LocalWheelScale`). The pen rings scale
  their hub, More button and outer pad by the same amount and may shrink to `PHONE_MIN_FIT` (0.76) instead of 0.9,
  so they fit a 360 dp phone upright and a 384 dp-tall phone on its side; anything shorter keeps the panel.
- **Options panel in landscape** (`toolPanelTwoColumns` in `ToolPanels.kt`): in a window under 500 dp tall with room
  for two, the panel's sections go into two columns (alternating: size and nib left, colour and line pattern right).
  Every panel beside the toolbar stays below the top buttons, not only the status bar.
- **Selection bar:** under 600 dp it keeps Copy, Paste, Colour, Delete and More; Cut, Duplicate and the flips move to
  the top of More.
- **Library** (`LocalCompactLibrary`): 16 dp gutters, 140 dp card minimum and 12 dp between cards (two notebooks a
  row on 360 dp), "New" and an icon-only Import in the header (all four header buttons drawn 48 dp tall), list rows
  with pages · date under the title. Inside a folder its controls get their own row; at the top level they stay
  beside "Notebooks".
- **Dialogs:** 16 dp padding outside and in, no 320 dp minimum width; long lists take at most 45% of the height.
- **Ink:** page pictures (`PageRasters`) only below 60% of the view's width as well as below 1000 px, since a
  page fitted to a phone is under 1000 px and is not "zoomed out".



While dragged, the toolbar shrinks into a ball. Dropped on the left or right edge it becomes
a vertical bar, on the top or bottom a horizontal bar, in a corner the tool wheel.

### Pen options as spinning rings (corner wheel only)

In the wheel shape, a pen's or the highlighter's options open as four quarter-ring bands round the
hub instead of the rectangular panel: size (dots), colour (swatches, then a "+" for the colour
wheel), pen (stroke pictures: ballpoint, pressure, fountain, highlighter) and line (real dashed
lines). Each ring spins on its own; the item resting in the lane (the soft diagonal band from the
hub) is the choice, applied when the ring settles. A tap brings an item into the lane. The hub shows
a live preview; the "..." button beside it opens the full panel. The highlighter entry switches to
the highlighter tool (the size and colour rings then show its widths and palette; the line ring is
dimmed). A nib picked from the highlighter returns to the last pen and restyles it. Bars, rails
and the ball keep the panel, and so does a screen too small to hold the rings. The code is
`PenRingMath.kt` (geometry, tested), `PenRingChoices.kt` (what is offered and how a pick maps
onto the tools, tested) and `PenRingsMenu.kt` (the Compose side).

## Open

- Highlighter over coloured ink on the dark page: the band is faded to 70% there; judge on
  the tablet with real writing.
- Left-handed use: the pill's side is a single alignment in `MainActivity.kt`, not a setting.
