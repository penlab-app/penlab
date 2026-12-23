package dev.penlab.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.ui.components.PenLabChromePill
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabMenuItem
import dev.penlab.app.ui.components.PenLabMenuSectionTitle
import dev.penlab.app.ui.components.PenLabPopoverSurface
import dev.penlab.app.ui.components.insetPillClickable
import dev.penlab.app.ui.components.PenLabSegmentedControl
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles

/** Tabs inside [PageConfigPopover]. Endless canvases omit [PAGES]. */
/**
 * How much of the top bar fits beside the file island. Phones are too narrow for both islands at full size: on a
 * 360-412 dp phone the right island (about 335 dp) was drawn over the left one, hiding the title and the file menu.
 *
 * - [FULL] (600 dp and wider, every tablet): everything, as designed.
 * - [COMPACT]: zoom - and + leave the bar (the zoom readout's presets and pinch cover them) and Full screen moves
 *   into the zoom readout's panel.
 * - [NARROW] (below 380 dp): Search also moves into the file menu, and the bar's dividers go.
 */
enum class TopChromeFit { FULL, COMPACT, NARROW }

internal const val TOP_CHROME_COMPACT_BELOW_DP = 600f
internal const val TOP_CHROME_NARROW_BELOW_DP = 380f

/** The [TopChromeFit] for a window [windowWidthDp] wide. Pure. */
internal fun topChromeFit(windowWidthDp: Float): TopChromeFit =
  when {
    windowWidthDp >= TOP_CHROME_COMPACT_BELOW_DP -> TopChromeFit.FULL
    windowWidthDp >= TOP_CHROME_NARROW_BELOW_DP -> TopChromeFit.COMPACT
    else -> TopChromeFit.NARROW
  }

/** Widest the file title may be (the design's limit). */
internal const val FILE_TITLE_MAX_DP = 160f

/** Below this the title shows only its chevron (the quick menu still opens; TalkBack still reads the name). */
internal const val FILE_TITLE_MIN_TEXT_DP = 56f

/** Back and ⋮ (48 dp each) plus the pill's own padding: the file island without its title. */
internal const val FILE_ISLAND_FIXED_DP = 104f

/**
 * Room for the file title: the row's [rowWidthDp] (window minus side margins) less the right island
 * ([rightIslandDp], measured; it never depends on the title, so this cannot oscillate), whatever sits beside the
 * file island ([besideDp]: recording pill, status chips), the gaps and the island's fixed part. Pure.
 */
internal fun fileTitleMaxWidthDp(rowWidthDp: Float, rightIslandDp: Float, besideDp: Float, gapDp: Float): Float =
  (rowWidthDp - rightIslandDp - besideDp - gapDp - FILE_ISLAND_FIXED_DP).coerceIn(0f, FILE_TITLE_MAX_DP)

enum class PageConfigTab(val label: String) {
  PAGES("Pages"),
  PAPER("Paper"),
  LAYERS("Layers"),
}

/**
 * Left floating island of the 3-island top chrome:
 * `[ < | file name (+ compact PDF badge / folder subtitle) | ⋮ ]`.
 */
@Composable
fun FileChromePill(
  title: String,
  folder: String,
  quickMenuOpen: Boolean,
  optionsOpen: Boolean,
  onBack: () -> Unit,
  onToggleQuickMenu: () -> Unit,
  onToggleOptions: () -> Unit,
  isPalm: () -> Boolean,
  modifier: Modifier = Modifier,
  isPdfNotebook: Boolean = false,
  /** Room for the title ([fileTitleMaxWidthDp]); under [FILE_TITLE_MIN_TEXT_DP] only the chevron shows. */
  titleMaxWidth: Dp = FILE_TITLE_MAX_DP.dp,
) {
  val titleText = titleMaxWidth.value >= FILE_TITLE_MIN_TEXT_DP
  val scheme = MaterialTheme.colorScheme
  val titleBg by animateColorAsState(
    targetValue = if (quickMenuOpen) PenLabComponentTokens.toolCellSelectedBg else Color.Transparent,
    animationSpec = Motion.tween(120),
    label = "fileTitleBg",
  )

  val titleInteraction = remember { MutableInteractionSource() }

  PenLabChromePill(
    modifier = modifier.heightIn(min = BarHeight),
    isPalm = isPalm,
    contentPadding = PaddingValues(horizontal = PenLabSpacing.xs),
    horizontalArrangement = Arrangement.spacedBy(0.dp),
  ) {
    ChromePillIconButton(
      icon = PenLabIcons.Back,
      contentDescription = "Back to library",
      onClick = onBack,
    )
    Box(
      modifier =
        Modifier
          .heightIn(min = BarHeight)
          .then(if (titleText) Modifier.widthIn(min = minOf(64f, titleMaxWidth.value).dp, max = titleMaxWidth) else Modifier.widthIn(min = 40.dp))
          .insetPillClickable(titleInteraction, onToggleQuickMenu, titleBg)
          .padding(horizontal = PenLabSpacing.sm)
          .semantics {
            val pdfPrefix = if (isPdfNotebook) "PDF notebook, " else ""
            contentDescription =
              if (folder.isNotEmpty()) "$pdfPrefix$title in ${folder.replace("/", ", ")}. Double tap for recent files and file actions."
              else "$pdfPrefix$title. Double tap for recent files and file actions."
          },
      contentAlignment = Alignment.CenterStart,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.xs),
      ) {
        if (titleText) Column(
          modifier = Modifier.weight(1f, fill = false),
          verticalArrangement = Arrangement.Center,
        ) {
          Text(
            text = title,
            color = if (quickMenuOpen) scheme.onPrimaryContainer else scheme.onSurface,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (isPdfNotebook || folder.isNotEmpty()) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              if (isPdfNotebook) {
                PdfNotebookBadge(inverted = quickMenuOpen)
              }
              if (folder.isNotEmpty()) {
                Text(
                  text = folder.replace("/", " › "),
                  color = if (quickMenuOpen) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                  style = MaterialTheme.typography.labelSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )
              }
            }
          }
        }
        Icon(
          imageVector = PenLabIcons.ChevronDown,
          contentDescription = null,
          tint = if (quickMenuOpen) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
          modifier = Modifier.size(13.dp),
        )
      }
    }
    ChromePillIconButton(
      icon = PenLabIcons.MoreVert,
      contentDescription = "File options",
      selected = optionsOpen,
      onClick = onToggleOptions,
    )
  }
}

/** Compact tonal badge indicating the open notebook is an annotated PDF. */
@Composable
private fun PdfNotebookBadge(inverted: Boolean) {
  val scheme = MaterialTheme.colorScheme
  val badgeBg =
    if (inverted) scheme.onPrimaryContainer.copy(alpha = 0.14f)
    else scheme.primaryContainer
  val badgeFg = scheme.onPrimaryContainer
  Row(
    modifier =
      Modifier
        .clip(PenLabShapes.extraSmall)
        .background(badgeBg)
        .padding(horizontal = PenLabSpacing.xs, vertical = 1.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Icon(
      imageVector = PenLabIcons.Pdf,
      contentDescription = null,
      tint = badgeFg,
      modifier = Modifier.size(10.dp),
    )
    Text(
      text = "PDF",
      color = badgeFg,
      style = PenLabTextStyles.badge,
      maxLines = 1,
      softWrap = false,
    )
  }
}

/**
 * Anchored popover under [FileChromePill] filename: recent files switcher + current file controls
 * (Rename, Move to folder, and Turn portrait/landscape for plain A4 notebooks).
 */
@Composable
fun FileQuickMenuPopover(
  current: NotebookInfo,
  recentNotebooks: List<NotebookInfo>,
  folderColorFor: (String) -> Int?,
  onSwitchNotebook: (NotebookInfo) -> Unit,
  onRename: () -> Unit,
  onMoveToFolder: () -> Unit,
  onTurnOrientation: (() -> Unit)?,
  isPalm: () -> Boolean,
  modifier: Modifier = Modifier,
) {
  val scheme = MaterialTheme.colorScheme
  PenLabPopoverSurface(
    isPalm = isPalm,
    modifier = modifier.width(316.dp).heightIn(max = 560.dp),
    contentPadding = PaddingValues(vertical = PenLabSpacing.sm, horizontal = PenLabSpacing.sm),
    verticalArrangement = Arrangement.Top,
  ) {
    Column(
      modifier = Modifier.verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = "Recent files",
        color = scheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(horizontal = PenLabSpacing.md, vertical = PenLabSpacing.xs),
      )
      for (info in recentNotebooks) {
        val isCurrent = info.id == current.id
        val accentInt = if (info.folder.isNotEmpty()) folderColorFor(info.folder) else null
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = PenLabSpacing.touchTarget)
              .clip(PenLabShapes.small)
              .clickable(role = Role.Button) { if (!isCurrent) onSwitchNotebook(info) }
              .padding(horizontal = PenLabSpacing.md, vertical = PenLabSpacing.sm)
              .semantics {
                contentDescription =
                  if (isCurrent) "${info.title}, currently open"
                  else "Switch to ${info.title}"
              },
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // Always render the leading doc/PDF icon in the 20 dp slot so all rows align cleanly;
          // show the folder's colour dot beside the folder path underneath.
          Box(Modifier.size(PenLabLayout.iconMedium), contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (info.pdfPages.isNotEmpty()) PenLabIcons.Pdf else PenLabIcons.Paper,
              contentDescription = null,
              tint = scheme.onSurfaceVariant,
              modifier = Modifier.size(PenLabLayout.iconMedium),
            )
          }
          Spacer(Modifier.width(PenLabSpacing.md))
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = info.title,
              color = scheme.onSurface,
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (info.folder.isNotEmpty()) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.xs),
              ) {
                if (accentInt != null) {
                  Box(
                    Modifier
                      .size(PenLabLayout.dot)
                      .clip(CircleShape)
                      .background(Color(accentInt)),
                  )
                }
                Text(
                  text = info.folder.replace("/", " › "),
                  color = scheme.onSurfaceVariant,
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
          if (isCurrent) {
            Spacer(Modifier.width(PenLabSpacing.sm))
            // Selection is the bare check alone (as in the swatches), not check plus a fill.
            Icon(
              imageVector = PenLabIcons.CheckBare,
              contentDescription = null,
              tint = scheme.primary,
              modifier = Modifier.size(PenLabLayout.iconCompact),
            )
          }
        }
      }

      HorizontalDivider(
        color = scheme.outlineVariant,
        thickness = 1.dp,
        modifier = Modifier.padding(vertical = PenLabSpacing.xs),
      )

      PenLabMenuSectionTitle("Current file")
      PenLabMenuItem(
        label = "Rename",
        icon = PenLabIcons.Rename,
        onClick = onRename,
        iconWell = true,
      )
      PenLabMenuItem(
        label = "Move to folder",
        subtitle = current.folder.ifEmpty { LIBRARY_ROOT_LABEL }.replace("/", " › "),
        icon = PenLabIcons.Move,
        onClick = onMoveToFolder,
        iconWell = true,
      )
      if (onTurnOrientation != null) {
        val toLandscape = current.pageWidthMm < current.pageHeightMm
        PenLabMenuItem(
          label = if (toLandscape) "Turn to landscape" else "Turn to portrait",
          icon = PenLabIcons.Rotate,
          onClick = onTurnOrientation,
          iconWell = true,
        )
      }
    }
  }
}

/**
 * Anchored popover under [FileChromePill]'s `⋮` button: Export PDF (its save picker lists Drive too), Share,
 * Present mode, Settings, Bug / idea, plus any registered `SELECTION_EMPTY` plugin actions.
 */
@Composable
fun FileOptionsPopover(
  onExportPdf: () -> Unit,
  onShare: () -> Unit,
  /** The page on screen, from 1, for "Share this page"; null when there is only one, or none (an endless canvas). */
  thisPage: Int? = null,
  onSharePage: () -> Unit = {},
  onPresentMode: () -> Unit,
  onOpenSettings: () -> Unit,
  /** Null when no external display is connected: then the entry is hidden. */
  projectorActive: Boolean? = null,
  onProjectorView: () -> Unit = {},
  /** The Projector paper choice and the tap that moves to the next one (shown with the Projector view entry). */
  projectorPaper: dev.penlab.app.projector.ProjectorPaper = dev.penlab.app.projector.DEFAULT_PROJECTOR_PAPER,
  onProjectorPaper: () -> Unit = {},
  onReportBugs: () -> Unit,
  pluginActions: List<MenuAction>,
  isPalm: () -> Boolean,
  modifier: Modifier = Modifier,
  /** Set on narrow phones, where Search is not on the top bar ([TopChromeFit.NARROW]). */
  onSearch: (() -> Unit)? = null,
) {
  val scheme = MaterialTheme.colorScheme
  PenLabPopoverSurface(
    isPalm = isPalm,
    modifier = modifier.width(284.dp).heightIn(max = 560.dp),
    contentPadding = PaddingValues(vertical = PenLabSpacing.sm, horizontal = PenLabSpacing.sm),
    verticalArrangement = Arrangement.Top,
  ) {
    Column(
      modifier = Modifier.verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      if (onSearch != null) {
        PenLabMenuItem(label = "Search handwriting", icon = PenLabIcons.Search, onClick = onSearch, iconWell = true)
      }
      PenLabMenuSectionTitle("Share this notebook")
      if (thisPage != null) {
        PenLabMenuItem(
          label = "Share this page",
          subtitle = "Only page $thisPage, as a PDF",
          icon = PenLabIcons.Pdf,
          onClick = onSharePage,
          iconWell = true,
        )
      }
      PenLabMenuItem(
        label = "Export PDF",
        subtitle = if (thisPage == null) "As a PDF: Files, Drive, …" else "All pages or some: Files, Drive, …",
        icon = PenLabIcons.Save,
        onClick = onExportPdf,
        iconWell = true,
      )
      PenLabMenuItem(
        label = "Share",
        subtitle = if (thisPage == null) null else "All pages or some, as one PDF",
        icon = PenLabIcons.Export,
        onClick = onShare,
        iconWell = true,
      )
      PenLabMenuSectionTitle("In class")
      PenLabMenuItem(
        label = "Present mode",
        icon = PenLabIcons.Present,
        onClick = onPresentMode,
        iconWell = true,
      )
      if (projectorActive != null) {
        PenLabMenuItem(
          label = if (projectorActive) "Projector view · on" else "Projector view",
          subtitle = "Only the page on the projector; tools stay here",
          icon = PenLabIcons.Present,
          onClick = onProjectorView,
          iconWell = true,
        )
        PenLabMenuItem(
          label = "Projector paper",
          subtitle = "Tap to change; also used for screen recordings",
          trailingText = projectorPaper.label,
          icon =
            when (projectorPaper) {
              dev.penlab.app.projector.ProjectorPaper.SAME -> PenLabIcons.DeviceTablet
              dev.penlab.app.projector.ProjectorPaper.LIGHT -> PenLabIcons.Sun
              dev.penlab.app.projector.ProjectorPaper.DARK -> PenLabIcons.Moon
            },
          onClick = onProjectorPaper,
          iconWell = true,
        )
      }
      HorizontalDivider(
        color = scheme.outlineVariant,
        thickness = 1.dp,
        modifier = Modifier.padding(vertical = PenLabSpacing.xs),
      )
      PenLabMenuItem(
        label = "Settings",
        icon = PenLabIcons.Settings,
        onClick = onOpenSettings,
        iconWell = true,
      )
      PenLabMenuItem(
        label = "Bug / idea",
        subtitle = "Tell us what broke or what you'd like",
        icon = PenLabIcons.Idea,
        onClick = onReportBugs,
        iconWell = true,
      )
      if (pluginActions.isNotEmpty()) PluginActionGroups(pluginActions)
    }
  }
}

/**
 * Right floating island of the 3-island top chrome:
 * `[ Search | − 100% + | Fullscreen | Page Config ]`.
 */
/** A plugin screen with its own button in the top-right bar (manifest placement `topBar`). */
class ChromePluginButton(val label: String, val icon: ImageBitmap?, val onClick: () -> Unit)

@Composable
fun PageConfigChromePill(
  searchAvailable: Boolean,
  searchOpen: Boolean,
  zoomPercent: () -> Int,
  viewLocked: Boolean,
  viewPanelOpen: Boolean,
  isPaged: Boolean,
  currentPage: () -> Int,
  pageCount: Int,
  pageConfigOpen: Boolean,
  onToggleSearch: () -> Unit,
  onZoomOut: () -> Unit,
  onToggleViewPanel: () -> Unit,
  onZoomIn: () -> Unit,
  onEnterFullScreen: () -> Unit,
  onTogglePageConfig: () -> Unit,
  isPalm: () -> Boolean,
  modifier: Modifier = Modifier,
  pluginButtons: List<ChromePluginButton> = emptyList(),
  /** What fits on this window: see [TopChromeFit]. */
  fit: TopChromeFit = TopChromeFit.FULL,
) {
  val scheme = MaterialTheme.colorScheme
  val zoom = zoomPercent()
  val full = fit == TopChromeFit.FULL
  val dividers = fit != TopChromeFit.NARROW
  val showSearch = searchAvailable && fit != TopChromeFit.NARROW
  val pageNum = currentPage() + 1
  val zoomInteraction = remember { MutableInteractionSource() }
  val pageConfigInteraction = remember { MutableInteractionSource() }

  PenLabChromePill(
    modifier = modifier.heightIn(min = BarHeight),
    isPalm = isPalm,
    contentPadding = PaddingValues(horizontal = PenLabSpacing.xs),
    horizontalArrangement = Arrangement.spacedBy(0.dp),
  ) {
    // Plugin buttons first (e.g. an assistant plugin): one tap from the page instead of a menu.
    for (b in pluginButtons) {
      ChromePillIconButton(icon = IdeaIcon, bitmap = b.icon, contentDescription = b.label, onClick = b.onClick)
    }
    if (pluginButtons.isNotEmpty() && dividers) ChromePillDivider()
    if (showSearch) {
      ChromePillIconButton(
        icon = PenLabIcons.Search,
        contentDescription = "Search handwriting",
        selected = searchOpen,
        onClick = onToggleSearch,
      )
      if (dividers) ChromePillDivider()
    }

    // Inline Zoom Control: −  100%  +  (only the readout on phones: see TopChromeFit)
    if (full) {
      ChromePillIconButton(
        icon = PenLabIcons.Minus,
        contentDescription = "Zoom out",
        onClick = onZoomOut,
        iconSize = PenLabLayout.iconCompact,
      )
    }
    Box(
      modifier =
        Modifier
          .heightIn(min = BarHeight)
          .widthIn(min = PenLabSpacing.touchTarget)
          .insetPillClickable(
            zoomInteraction,
            onToggleViewPanel,
            if (viewPanelOpen) PenLabComponentTokens.toolCellSelectedBg else Color.Transparent,
          )
          .padding(horizontal = 6.dp)
          .semantics {
            contentDescription = "Zoom $zoom percent. Double tap for zoom presets and view locks."
            if (viewPanelOpen) selected = true
          },
      contentAlignment = Alignment.Center,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        if (viewLocked) {
          Icon(
            imageVector = PenLabIcons.Lock,
            contentDescription = null,
            tint = if (viewPanelOpen) scheme.onPrimaryContainer else scheme.primary,
            modifier = Modifier.size(11.dp),
          )
        }
        Text(
          text = "$zoom%",
          color = if (viewPanelOpen) scheme.onPrimaryContainer else scheme.onSurface,
          style = PenLabTextStyles.tabularLabel,
          maxLines = 1,
          softWrap = false,
        )
      }
    }
    if (full) {
      ChromePillIconButton(
        icon = PenLabIcons.Plus,
        contentDescription = "Zoom in",
        onClick = onZoomIn,
        iconSize = PenLabLayout.iconCompact,
      )

      ChromePillDivider()

      ChromePillIconButton(
        icon = PenLabIcons.FullScreen,
        contentDescription = "Full screen",
        onClick = onEnterFullScreen,
      )
    }

    if (dividers) ChromePillDivider()

    // Page Config button (Pages / Paper / Layers) + compact tabular page counter for A4
    Box(
      modifier =
        Modifier
          .heightIn(min = BarHeight)
          .widthIn(min = PenLabSpacing.touchTarget)
          .insetPillClickable(
            pageConfigInteraction,
            onTogglePageConfig,
            if (pageConfigOpen) PenLabComponentTokens.toolCellSelectedBg else Color.Transparent,
          )
          .padding(horizontal = if (isPaged) 10.dp else 11.dp)
          .semantics {
            contentDescription =
              if (isPaged) "Page config, page $pageNum of $pageCount. Double tap for pages, paper and layers."
              else "Page config. Double tap for paper and layers."
            if (pageConfigOpen) selected = true
          },
      contentAlignment = Alignment.Center,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Icon(
          imageVector = PenLabIcons.Pages,
          contentDescription = null,
          tint = if (pageConfigOpen) scheme.onPrimaryContainer else scheme.onSurface,
          modifier = Modifier.size(19.dp),
        )
        if (isPaged) {
          Text(
            text = "$pageNum/$pageCount",
            color = if (pageConfigOpen) scheme.onPrimaryContainer else scheme.onSurface,
            style = PenLabTextStyles.tabularMedium,
            maxLines = 1,
            softWrap = false,
          )
        }
      }
    }
  }
}

/**
 * Anchored popover under [PageConfigChromePill] with a segmented switcher between:
 * - **Pages** (A4 notebooks only), **Paper** (9 styles + spacing + Light/Dark paper toggle), and **Layers**.
 */
@Composable
fun PageConfigPopover(
  isPaged: Boolean,
  isPdfNotebook: Boolean,
  selectedTab: PageConfigTab,
  onSelectTab: (PageConfigTab) -> Unit,
  // Pages tab state
  pageCount: Int,
  currentPage: Int,
  bookmarks: Set<Int>,
  contentVersion: Int,
  thumbnail: (page: Int, widthPx: Int) -> Bitmap?,
  pageAspect: Float,
  onJumpPage: (Int) -> Unit,
  onToggleBookmark: (Int) -> Unit,
  onInsertPage: (at: Int) -> Unit,
  onDeletePage: (Int) -> Unit,
  // Paper tab state
  pageStyle: PageStyle,
  darkPage: Boolean,
  rulingMm: Float,
  onStylePicked: (PageStyle) -> Unit,
  onSpacing: (Float) -> Unit,
  // Layers tab state
  layerNames: List<String>,
  hiddenLayers: Set<Int>,
  currentLayer: Int,
  onSelectLayer: (Int) -> Unit,
  onLayerVisible: (Int, Boolean) -> Unit,
  onRenameLayer: (Int) -> Unit,
  onDeleteLayer: (Int) -> Unit,
  onAddLayer: () -> Unit,
  isPalm: () -> Boolean,
  modifier: Modifier = Modifier,
) {
  val tabs =
    remember(isPaged) {
      if (isPaged) listOf(PageConfigTab.PAGES, PageConfigTab.PAPER, PageConfigTab.LAYERS)
      else listOf(PageConfigTab.PAPER, PageConfigTab.LAYERS)
    }
  val activeTab = if (selectedTab in tabs) selectedTab else tabs.first()
  // One width for every tab (the widest one a notebook has), so the tab strip never jumps when switching.
  val width = if (isPaged) 424.dp else 332.dp

  PenLabPopoverSurface(
    isPalm = isPalm,
    modifier = modifier.width(width).heightIn(max = 616.dp),
    contentPadding = PaddingValues(PenLabSpacing.md),
    verticalArrangement = Arrangement.spacedBy(PenLabSpacing.md),
  ) {
    PenLabSegmentedControl(
      options = tabs,
      selected = activeTab,
      onSelect = onSelectTab,
      label = { it.label },
      icon = { tab ->
        when (tab) {
          PageConfigTab.PAGES -> PenLabIcons.Pages
          PageConfigTab.PAPER -> PenLabIcons.Paper
          PageConfigTab.LAYERS -> PenLabIcons.Layers
        }
      },
    )

    when (activeTab) {
      PageConfigTab.PAGES -> {
        PagesPanelContent(
          count = pageCount,
          currentPage = currentPage,
          bookmarks = bookmarks,
          version = contentVersion,
          thumbnail = thumbnail,
          onJump = onJumpPage,
          onToggleBookmark = onToggleBookmark,
          onInsert = onInsertPage,
          onDelete = onDeletePage,
          showHeading = false,
          pageAspect = pageAspect,
        )
      }
      PageConfigTab.PAPER -> {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          PaperPanelContent(
            style = pageStyle,
            darkPage = darkPage,
            onStylePicked = onStylePicked,
            spacingMm = rulingMm,
            onSpacing = onSpacing,
            isPdfNotebook = isPdfNotebook,
            showPaperModeToggle = true,
          )
        }
      }
      PageConfigTab.LAYERS -> {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayersPanelContent(
            names = layerNames,
            hidden = hiddenLayers,
            current = currentLayer,
            onSelect = onSelectLayer,
            onVisible = onLayerVisible,
            onRename = onRenameLayer,
            onDelete = onDeleteLayer,
            onAdd = onAddLayer,
            showHeading = false,
          )
        }
      }
    }
  }
}

@Composable
private fun ChromePillDivider() {
  Box(
    modifier = Modifier.width(5.dp).height(BarHeight),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier
        .width(1.dp)
        .height(20.dp)
        .background(MaterialTheme.colorScheme.outlineVariant),
    )
  }
}

@Composable
internal fun ChromePillIconButton(
  icon: ImageVector,
  contentDescription: String,
  onClick: () -> Unit,
  iconSize: Dp = PenLabLayout.iconMedium,
  selected: Boolean = false,
  /** A plugin's own icon; drawn instead of [icon] when present. */
  bitmap: ImageBitmap? = null,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val pressScale by animateFloatAsState(
    targetValue = if (pressed) 0.94f else 1f,
    animationSpec = Motion.spring(dampingRatio = 0.85f, stiffness = 700f),
    label = "chromeBtnPress",
  )
  val bg by animateColorAsState(
    targetValue = if (selected) PenLabComponentTokens.toolCellSelectedBg else Color.Transparent,
    animationSpec = Motion.tween(120),
    label = "chromeBtnBg",
  )
  val tint = if (selected) PenLabComponentTokens.toolIconActive else PenLabComponentTokens.toolIconDefault

  Box(
    modifier =
      Modifier
        .size(width = PenLabSpacing.touchTarget, height = BarHeight)
        .clip(CircleShape)
        .clickable(
          interactionSource = interaction,
          indication = ripple(bounded = true, radius = 22.dp),
          role = Role.Button,
          onClick = onClick,
        )
        .semantics {
          this.contentDescription = contentDescription
          if (selected) this.selected = true
        }
        .graphicsLayer {
          scaleX = pressScale
          scaleY = pressScale
        },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier
          .size(PenLabLayout.controlVisual)
          .clip(CircleShape)
          .background(bg),
      contentAlignment = Alignment.Center,
    ) {
      if (bitmap != null) {
        Icon(bitmap = bitmap, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
      } else {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
      }
    }
  }
}
