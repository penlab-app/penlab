package dev.penlab.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * PenLab's 8dp-aligned spacing tokens and ergonomic touch/margin constants.
 */
object PenLabSpacing {
  val xs = 4.dp
  val sm = 8.dp
  val md = 12.dp
  val lg = 16.dp
  val xl = 24.dp
  val xxl = 32.dp

  /** Minimum interactive touch target size across all controls. */
  val touchTarget = 48.dp

  /** Floating canvas chrome safe margin from screen edges (in addition to system bar insets). */
  val edgeMargin = 12.dp
}

/**
 * Named sizes for the Library and onboarding screens, so no literal dp values sit in those
 * composables. Spacing between things still comes from [PenLabSpacing].
 */
object PenLabLayout {
  /** Dialog / sheet maximum widths. */
  val dialogMaxWidth = 520.dp
  val wideDialogMaxWidth = 560.dp

  /** Height of the folder list in the Move dialog: seven 48 dp rows, so the dialog keeps one size and the list scrolls. */
  val folderPickerHeight = 336.dp

  /** Indent per folder level in the Move dialog's tree. */
  val folderTreeIndent = 20.dp

  /** Shadow depth of dialogs and sheets. */
  val dialogElevation = 16.dp

  /** Library page gutter (header, trail, grid, shelves). */
  val libraryGutter = PenLabSpacing.xl

  /**
   * Below this window width (phones) the library tightens: [libraryGutterCompact] gutters, closer cards and a
   * smaller card minimum, so a 360 dp phone shows two notebooks a row instead of one huge one.
   */
  val libraryCompactBelow = 600.dp
  val libraryGutterCompact = PenLabSpacing.lg
  val cardMinWidthCompact = 140.dp

  /**
   * From this width the library shows its courses sidebar and the header runs in one line; narrower
   * (portrait) the header wraps and the sidebar is left out.
   */
  val sidebarMinWidth = 900.dp
  val sidebarWidth = 264.dp

  /**
   * The library search pill when the sidebar is showing: it starts at the gutter and ends where the
   * sidebar's rows end (the sidebar leaves an 8 dp gap before the notebooks), so its edges line up with them.
   */
  val searchWidthOverSidebar = sidebarWidth - libraryGutter - PenLabSpacing.sm

  /** Notebook / folder card widths: grid minimum, Continue strip, course shelf. */
  val cardMinWidth = 160.dp
  val continueCardWidth = 190.dp
  val shelfCardWidth = 150.dp

  /** Minimum width of overflow / import menus. */
  val menuMinWidth = 220.dp

  /** Accent-tinted square behind a menu row's icon (32 + 2 x 8 padding = the 48 dp row). */
  val menuIconWell = 32.dp

  /** Small glyph sizes (status dots, badges, in-field icons). */
  val dot = 8.dp
  val dotLarge = 12.dp
  val iconSmall = 16.dp
  val iconMedium = 20.dp
  val iconLarge = 24.dp
  val iconFolder = 40.dp

  /** Icon glyph sizes inside 48dp controls: compact (18) and the default control icon (22). */
  val iconCompact = 18.dp
  val iconDefault = 22.dp

  /**
   * The tinted round "visual" drawn inside a 48dp hit box (chrome icon buttons, dock cells, the
   * bookmark toggle): smaller than the touch target on purpose, so neighbours do not look crowded.
   */
  val controlVisual = 36.dp
  val controlVisualSmall = 28.dp

  /** Round colour swatch used in the pen panel's 4-column palette (inside its 48dp cell). */
  val swatchSizeCompact = 36.dp

  /** Paper mini-preview tile (New notebook dialog): width-to-height of the paper swatch. */
  const val paperPreviewAspect = 2.3f

  /** Cover-slot aspect for plain folders (A4 portrait, so folder and notebook rows line up). */
  const val a4PortraitAspect = 210f / 297f

  /** Cover aspect of an endless canvas. */
  const val canvasAspect = 4f / 3f

  /** Round colour swatch inside its 48dp touch target (room left for the selection ring). */
  val swatchSize = 40.dp

  /**
   * Visible box of a compact number chip (zoom / angle presets, favourite sizes, ruling presets):
   * 34 dp, two dp under the other control visuals, so a row of chips reads as lighter than a row
   * of buttons and the tool panels stay short. At least [compactChipMinWidth] wide, so it hugs "5"
   * or "100%" instead of filling its 48 dp touch target. [chipTouchInset] on each side plus that
   * minimum width keeps the touch target at 48 dp wide.
   */
  val compactChipHeight = 34.dp
  val compactChipMinWidth = 40.dp
  val chipTouchInset = 4.dp

  /**
   * Gap between a segmented control's track edge and its selected highlight, and between two
   * segments. One value on every side so the highlight looks evenly inset.
   */
  val segmentInset = 3.dp

  /** Selected-tile ring and hairline thickness. */
  val ringSelected = 2.dp
  val hairline = 1.dp
}
