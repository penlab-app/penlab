package dev.penlab.app.ui.store

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.penlab.app.plugins.catalog.CatalogAction
import dev.penlab.app.plugins.catalog.CatalogChecks
import dev.penlab.app.plugins.catalog.CatalogController
import dev.penlab.app.plugins.catalog.CatalogController.ListState
import dev.penlab.app.plugins.catalog.CatalogDebug
import dev.penlab.app.plugins.catalog.CatalogPlugin
import dev.penlab.app.plugins.catalog.CatalogStore
import dev.penlab.app.plugins.catalog.CatalogStore.Button
import dev.penlab.app.plugins.external.PluginRow
import dev.penlab.app.ui.Motion
import dev.penlab.app.ui.PenLabIcons
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.TitleFont
import dev.penlab.app.ui.theme.softShadow

/**
 * "Get plugins": the PenLab plugins collection as one large sheet over the dimmed page (design pick 3), opened from
 * Settings › Plugins and from the More panel. Browse: categories with a search on the left (pick 2; a row of chips in
 * a narrow window), cards on the right (picks 7 + 8 as one card). A tap on a card opens the plugin's page (pick 4 with
 * pick 5's tiles and chips). One install button everywhere, with every step shown on it (pick 10), and a select mode
 * to install several at once. Every name, line and paragraph comes from the catalog at run time; nothing about any
 * plugin is written here. Colours are the theme's tokens only, so the Blueprint and Copper looks both apply.
 *
 * Navigation is two levels inside the one dialog: browse and a plugin's page. System Back and the page's back button
 * return to browse; Back in select mode leaves it; Back on browse closes the sheet. The page is kept by package name,
 * so a refresh or an install in progress does not throw the reader out of it.
 */
@Composable
fun PluginCatalogSheet(
  catalog: CatalogController,
  /** The plugins PenLab found on the device: switched on or off, and whether their settings can be opened. */
  pluginRows: List<PluginRow>,
  /** The existing "Install a plugin from a file" picker; kept as the second way in. */
  onInstallFromFile: (() -> Unit)?,
  /** Checks for a newer PenLab (offered when the catalog is in a newer format); null hides it. */
  onCheckUpdates: (() -> Unit)?,
  /** Opens an installed plugin's own settings screen; null when it cannot be opened from here. */
  onPluginSettings: ((String) -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  LaunchedEffect(Unit) { catalog.refresh() }

  var openPackage by rememberSaveable { mutableStateOf<String?>(null) }
  var query by rememberSaveable { mutableStateOf("") }
  var category by rememberSaveable { mutableStateOf<String?>(null) }
  var selecting by rememberSaveable { mutableStateOf(false) }
  var selected by remember { mutableStateOf(emptySet<String>()) }
  var preview by remember { mutableStateOf(false) }
  val listState = rememberLazyListState()

  val loaded = catalog.list as? ListState.Loaded
  val plugins = loaded?.plugins.orEmpty()
  val openPlugin = openPackage?.let { pkg -> plugins.firstOrNull { it.packageName == pkg } }
  // The plugin left the list (a refresh without it): back to browse rather than an empty page.
  LaunchedEffect(openPackage, loaded) { if (openPackage != null && loaded != null && openPlugin == null) openPackage = null }

  val density = LocalDensity.current
  val pictures = remember(catalog, density) { with(density) { StorePictures(catalog, PICTURE_ICON.roundToPx(), SHOT_HEIGHT.roundToPx()) } }

  fun stateOf(plugin: CatalogPlugin, index: Int): StoreItemState =
    if (preview) previewState(plugin, index) else liveState(catalog, plugin, pluginRows, onPluginSettings != null)

  val progress: () -> Float = { if (preview) PREVIEW_PROGRESS else catalog.progress }

  fun act(plugin: CatalogPlugin, state: StoreItemState) {
    if (preview) return
    when (state.button(plugin)) {
      Button.Get, is Button.Update, Button.Retry -> catalog.install(plugin)
      Button.Downloading -> catalog.cancel()
      Button.Settings -> onPluginSettings?.invoke(plugin.packageName)
      Button.Open -> catalog.open(plugin)
      // No screen of its own: its row in Settings › Plugins (under this sheet) is where it is switched or removed.
      Button.Manage -> onDismiss()
      Button.Checking, Button.Installing -> Unit
    }
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    BackHandler(enabled = openPlugin != null || selecting) {
      if (openPlugin != null) openPackage = null else {
        selecting = false
        selected = emptySet()
      }
    }
    Surface(
      modifier =
        Modifier
          .imePadding()
          .padding(horizontal = PenLabSpacing.xl, vertical = PenLabSpacing.lg)
          .widthIn(max = SHEET_MAX_WIDTH)
          .heightIn(max = SHEET_MAX_HEIGHT)
          .fillMaxWidth()
          // One size for browse and page, so moving between them does not resize the window.
          .fillMaxHeight()
          .softShadow(PenLabShapes.extraLarge, elevation = PenLabLayout.dialogElevation),
      shape = PenLabShapes.extraLarge,
      color = PenLabComponentTokens.dialogBg,
      contentColor = scheme.onSurface,
      tonalElevation = 0.dp,
    ) {
      // Measured once here (never inside the cards): narrow or wide, and how many columns.
      BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = maxWidth.value < CatalogStore.NARROW_SHEET_DP
        val gridWidth = if (narrow) maxWidth else maxWidth - SIDEBAR_WIDTH - PenLabLayout.hairline
        val columns = CatalogStore.columns((gridWidth - PenLabSpacing.lg * 2).value, GRID_GAP.value)
        AnimatedContent(
          targetState = openPlugin,
          contentKey = { it?.packageName },
          transitionSpec = { sharedAxis(forward = targetState != null) },
          label = "storePage",
        ) { plugin ->
          if (plugin == null) {
            Browse(
              catalog = catalog,
              plugins = plugins,
              narrow = narrow,
              columns = columns,
              listState = listState,
              query = query,
              onQueryChange = { query = it },
              category = CatalogStore.validCategory(plugins, category),
              onCategory = { category = it },
              selecting = selecting,
              onSelecting = { on ->
                selecting = on
                if (!on) selected = emptySet()
              },
              isSelected = { pkg -> pkg in selected },
              onToggle = { pkg -> selected = if (pkg in selected) selected - pkg else selected + pkg },
              selectedCount = selected.size,
              onInstallSelected = {
                val chosen = plugins.filter { it.packageName in selected }
                selecting = false
                selected = emptySet()
                catalog.installAll(chosen)
              },
              stateOf = ::stateOf,
              progress = progress,
              pictures = pictures,
              preview = preview,
              onPreview = { preview = it },
              onOpen = { openPackage = it.packageName },
              onAct = ::act,
              onInstallFromFile = onInstallFromFile,
              onCheckUpdates = onCheckUpdates,
              onDismiss = onDismiss,
            )
          } else {
            StoreDetail(
              plugin = plugin,
              state = stateOf(plugin, plugins.indexOf(plugin)),
              pictures = pictures,
              publisher = catalog.publisher(plugin),
              narrow = narrow,
              progress = progress,
              onAction = { act(plugin, stateOf(plugin, plugins.indexOf(plugin))) },
              onCancel = { if (!preview) catalog.cancel() },
              onBack = { openPackage = null },
              onDismiss = onDismiss,
            )
          }
        }
      }
    }
  }

  catalog.permissionFor?.let { plugin ->
    val several = (catalog.batch?.total ?: 0) > 1
    PenLabDialog(
      title = "Allow PenLab to install plugins",
      onDismiss = catalog::dismissPermission,
      primaryLabel = "Open Android settings",
      onPrimaryClick = catalog::openInstallPermission,
    ) {
      Text(
        "Android asks once before an app may install other apps. On the next screen, switch on " +
          "“Allow from this source” for PenLab, then come back: " +
          (if (several) "the plugins you picked download and install from there." else "“${plugin.name}” downloads and installs from there."),
        color = scheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
      )
    }
  }
}

/** The browse view: header, sidebar or chips, then the grid or the state that replaces it, and the select bar. */
@Composable
private fun Browse(
  catalog: CatalogController,
  plugins: List<CatalogPlugin>,
  narrow: Boolean,
  columns: Int,
  listState: androidx.compose.foundation.lazy.LazyListState,
  query: String,
  onQueryChange: (String) -> Unit,
  category: String?,
  onCategory: (String?) -> Unit,
  selecting: Boolean,
  onSelecting: (Boolean) -> Unit,
  isSelected: (String) -> Boolean,
  onToggle: (String) -> Unit,
  selectedCount: Int,
  onInstallSelected: () -> Unit,
  stateOf: (CatalogPlugin, Int) -> StoreItemState,
  progress: () -> Float,
  pictures: StorePictures,
  preview: Boolean,
  onPreview: (Boolean) -> Unit,
  onOpen: (CatalogPlugin) -> Unit,
  onAct: (CatalogPlugin, StoreItemState) -> Unit,
  onInstallFromFile: (() -> Unit)?,
  onCheckUpdates: (() -> Unit)?,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val list = catalog.list
  val loaded = list as? ListState.Loaded
  // Counts only once a list is in: "All 0" beside the skeleton or an error would read as an empty store.
  val categories = if (loaded != null && plugins.isNotEmpty()) CatalogStore.categories(plugins, query) else emptyList()
  val visible = CatalogStore.visible(plugins, category, query)
  val batch = catalog.batch
  // Catalog position by package: the state preview's faces follow it, without a list search per card.
  val indexOf = remember(plugins) { plugins.withIndex().associate { (i, p) -> p.packageName to i } }
  val canSelect = loaded != null && !preview && batch == null && catalog.busy == null &&
    plugins.withIndex().count { (i, p) -> stateOf(p, i).selectable } >= 2

  Column(Modifier.fillMaxSize()) {
    StoreHeader(
      count = loaded?.plugins?.size,
      selecting = selecting,
      canSelect = canSelect || selecting,
      onSelecting = onSelecting,
      onDismiss = onDismiss,
    )
    HorizontalDivider(color = scheme.outlineVariant, thickness = PenLabLayout.hairline)
    Row(Modifier.fillMaxWidth().weight(1f)) {
      if (!narrow) {
        StoreSidebar(categories, category, onCategory, query, onQueryChange, onInstallFromFile, Modifier.width(SIDEBAR_WIDTH).fillMaxHeight())
        VerticalDivider(color = scheme.outlineVariant, thickness = PenLabLayout.hairline)
      }
      Box(Modifier.weight(1f).fillMaxHeight()) {
        Column(Modifier.fillMaxSize()) {
          if (narrow) StoreNarrowFilters(categories, category, onCategory, query, onQueryChange)
          Box(Modifier.weight(1f)) {
            BrowseBody(
              list = list,
              visible = visible,
              columns = columns,
              listState = listState,
              query = query,
              category = category,
              onClearSearch = {
                onQueryChange("")
                onCategory(null)
              },
              card = { plugin, modifier ->
                val state = stateOf(plugin, indexOf[plugin.packageName] ?: 0)
                StoreCard(
                  plugin = plugin,
                  state = state,
                  pictures = pictures,
                  progress = progress,
                  selecting = selecting,
                  isSelected = { isSelected(plugin.packageName) },
                  onToggle = { onToggle(plugin.packageName) },
                  onOpenPage = { onOpen(plugin) },
                  onAction = { onAct(plugin, state) },
                  onCancel = { if (!preview) catalog.cancel() },
                  modifier = modifier,
                )
              },
              footer = {
                StoreFooter(
                  needNewerPenLab = loaded?.needNewerPenLab ?: 0,
                  testIndex = catalog.testIndex,
                  onTestIndexChanged = catalog::refresh,
                  previewOn = preview,
                  onPreviewChange = onPreview,
                )
              },
              onRetry = catalog::refresh,
              onCheckUpdates = onCheckUpdates,
              onInstallFromFile = onInstallFromFile,
              bottomPadding = if (selecting || batch != null) SELECT_BAR_SPACE else 0.dp,
            )
          }
        }
        SlideUp(visible = selecting || batch != null, modifier = Modifier.align(Alignment.BottomCenter)) {
          SelectBar(
            batch = batch,
            nameOf = { pkg -> plugins.firstOrNull { it.packageName == pkg }?.name ?: pkg },
            selectedCount = selectedCount,
            onInstall = onInstallSelected,
            onCancelSelect = { onSelecting(false) },
            onStop = catalog::stopBatch,
            onDone = catalog::dismissBatch,
          )
        }
      }
    }
  }
}

@Composable
private fun BrowseBody(
  list: ListState,
  visible: List<CatalogPlugin>,
  columns: Int,
  listState: androidx.compose.foundation.lazy.LazyListState,
  query: String,
  category: String?,
  onClearSearch: () -> Unit,
  card: @Composable (CatalogPlugin, Modifier) -> Unit,
  footer: @Composable () -> Unit,
  onRetry: () -> Unit,
  onCheckUpdates: (() -> Unit)?,
  onInstallFromFile: (() -> Unit)?,
  bottomPadding: androidx.compose.ui.unit.Dp,
) {
  when (list) {
    ListState.Loading -> StoreSkeleton(columns)
    ListState.NotPublished ->
      WithFooter(footer) { StoreMessage("No plugins published yet", "The PenLab plugins collection has no list yet.", "Try again", onRetry, onInstallFromFile, columns) }
    is ListState.Unavailable ->
      WithFooter(footer) {
        StoreMessage(
          "Can't reach the plugin list",
          // The reason is the network library's own wording (addresses, ports, milliseconds): useful when testing a
          // list, noise for everyone else, so only debug builds show it.
          "Check the connection and try again." +
            if (CatalogDebug.AVAILABLE) " ${list.reason.replaceFirstChar { it.uppercase() }.trimEnd('.')}." else "",
          "Try again",
          onRetry,
          onInstallFromFile,
          columns,
        )
      }
    ListState.NeedsNewerPenLab ->
      WithFooter(footer) {
        StoreMessage(
          "Update PenLab to see plugins",
          "The plugin list is in a newer format than this version of PenLab reads.",
          if (onCheckUpdates != null) "Check for updates" else "Try again",
          onCheckUpdates ?: onRetry,
          onInstallFromFile,
          columns,
        )
      }
    is ListState.Loaded ->
      when {
        list.plugins.isEmpty() ->
          WithFooter(footer) {
            StoreMessage(
              "No plugins for this PenLab yet",
              if (list.needNewerPenLab > 0) "The collection's plugins need a newer PenLab. Settings › Updates checks for one." else "The collection is empty for now.",
              "Try again",
              onRetry,
              onInstallFromFile,
              columns,
            )
          }
        visible.isEmpty() -> StoreNoResults(query, category, onClearSearch)
        else -> StoreGrid(visible, columns, listState, card, header = null, footer = footer, bottomPadding = bottomPadding)
      }
  }
}

/** A message state with the footer under it, scrolling together when the sheet is short (keyboard up). */
@Composable
private fun WithFooter(footer: @Composable () -> Unit, content: @Composable () -> Unit) {
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    content()
    Box(Modifier.padding(horizontal = PenLabSpacing.lg)) { footer() }
  }
}

@Composable
private fun StoreHeader(count: Int?, selecting: Boolean, canSelect: Boolean, onSelecting: (Boolean) -> Unit, onDismiss: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().padding(start = PenLabSpacing.xl, end = PenLabSpacing.md, top = PenLabSpacing.md, bottom = PenLabSpacing.sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      if (selecting) "Pick plugins to install" else "Get plugins",
      color = scheme.onSurface,
      style = MaterialTheme.typography.headlineSmall.copy(fontFamily = TitleFont),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.semantics { heading() },
    )
    if (count != null && count > 0 && !selecting) {
      Spacer(Modifier.width(PenLabSpacing.md))
      Text(if (count == 1) "1 plugin" else "$count plugins", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
    Spacer(Modifier.weight(1f))
    if (canSelect) {
      TextButton(onClick = { onSelecting(!selecting) }, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget)) {
        Text(if (selecting) "Cancel" else "Select", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
      }
    }
    PenLabIconButton(icon = PenLabIcons.Close, contentDescription = "Close Get plugins", onClick = onDismiss)
  }
}

/** Slides [content] up from the bottom edge, critically damped through [Motion]. */
@Composable
private fun SlideUp(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
  AnimatedVisibility(
    visible = visible,
    modifier = modifier,
    enter = slideInVertically(Motion.spring(dampingRatio = 1f, stiffness = 600f)) { it } + fadeIn(Motion.tween(120)),
    exit = slideOutVertically(Motion.spring(dampingRatio = 1f, stiffness = 600f)) { it } + fadeOut(Motion.tween(90)),
  ) {
    content()
  }
}

/**
 * Select mode's bar at the bottom: "Install 3 plugins" while picking; then which one is installing (with Stop); then
 * one summary at the end. Announced politely by TalkBack as it changes.
 */
@Composable
private fun SelectBar(
  batch: CatalogController.Batch?,
  nameOf: (String) -> String,
  selectedCount: Int,
  onInstall: () -> Unit,
  onCancelSelect: () -> Unit,
  onStop: () -> Unit,
  onDone: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val compactBar = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600
  Row(
    Modifier
      .padding(PenLabSpacing.lg)
      .widthIn(max = SELECT_BAR_MAX)
      .fillMaxWidth()
      .softShadow(PenLabShapes.pill, elevation = 8.dp)
      .background(PenLabComponentTokens.panelBg, PenLabShapes.pill)
      .padding(start = PenLabSpacing.xl, end = PenLabSpacing.sm, top = PenLabSpacing.xs, bottom = PenLabSpacing.xs)
      .semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Polite },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val (line, action, onAction) =
      when {
        batch?.summary != null -> Triple(batch.summary, "Done", onDone)
        batch != null ->
          Triple(
            "Installing ${(batch.done + 1).coerceAtMost(batch.total)} of ${batch.total}" + (batch.current?.let { " · ${nameOf(it)}" } ?: ""),
            "Stop",
            onStop,
          )
        selectedCount == 0 -> Triple("Tap the plugins to install", "Cancel", onCancelSelect)
        else -> Triple(if (selectedCount == 1) "1 plugin picked" else "$selectedCount plugins picked", null, {})
      }
    Text(line, color = scheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    if (action != null) {
      TextButton(onClick = onAction, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget)) {
        Text(action, color = scheme.primary, style = MaterialTheme.typography.labelLarge)
      }
    } else {
      TextButton(onClick = onCancelSelect, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget)) {
        Text("Cancel", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
      }
      Spacer(Modifier.width(PenLabSpacing.xs))
      StoreActionButton(
        button = Button.Get,
        description = if (selectedCount == 1) "Install 1 plugin" else "Install $selectedCount plugins",
        progress = { 0f },
        onClick = onInstall,
        // Phone: Cancel plus a 168 dp button left the "N plugins picked" line no width at all; there the button
        // says just "Install" (the line beside it gives the count; TalkBack still hears the full description).
        modifier = if (compactBar) Modifier else Modifier.widthIn(min = INSTALL_SELECTED_MIN),
        label = if (compactBar) "Install" else if (selectedCount == 1) "Install 1 plugin" else "Install $selectedCount plugins",
      )
    }
  }
}

/** What a plugin's card shows, from the controller and the plugin rows. */
private fun liveState(catalog: CatalogController, plugin: CatalogPlugin, rows: List<PluginRow>, canOpenSettings: Boolean): StoreItemState {
  val pkg = plugin.packageName
  val installed = catalog.installed[pkg]
  val action = CatalogChecks.action(installed?.versionCode, plugin.versionCode, installed?.hasLauncher == true)
  val busy = catalog.busy
  val row = rows.firstOrNull { it.packageName == pkg }
  return StoreItemState(
    action = action,
    step = busy?.takeIf { it.packageName == pkg }?.step,
    note = catalog.notes[pkg],
    installedVersionName = installed?.versionName,
    switchedOff = action != CatalogAction.INSTALL && row != null && !row.switchOn,
    hasSettings = canOpenSettings && row?.canOpenSettings == true,
    otherBusy = busy != null && busy.packageName != pkg,
  )
}

/**
 * Debug builds' state preview: every face of the card at once, on the real plugins, without installing anything, so
 * each install step can be looked at (and photographed) without timing taps on a real install.
 */
private fun previewState(plugin: CatalogPlugin, index: Int): StoreItemState {
  val faces = 8
  fun s(action: CatalogAction, step: dev.penlab.app.plugins.catalog.InstallStep? = null, note: CatalogController.Note? = null, settings: Boolean = false, off: Boolean = false) =
    StoreItemState(action, step, note, installedVersionName = if (action == CatalogAction.UPDATE) "1.0.30" else plugin.versionName, switchedOff = off, hasSettings = settings, otherBusy = false)
  return when (index % faces) {
    0 -> s(CatalogAction.INSTALL)
    1 -> s(CatalogAction.INSTALL, dev.penlab.app.plugins.catalog.InstallStep.Downloading)
    2 -> s(CatalogAction.INSTALL, dev.penlab.app.plugins.catalog.InstallStep.Checking(passed = 2))
    3 -> s(CatalogAction.INSTALL, dev.penlab.app.plugins.catalog.InstallStep.WithAndroid)
    4 -> s(CatalogAction.UPDATE)
    5 -> s(CatalogAction.INSTALLED, settings = true)
    6 -> s(CatalogAction.INSTALL, note = CatalogController.Note("The download does not match the plugin list's fingerprint (SHA-256), so it was not installed.", CatalogController.NoteKind.ERROR))
    else -> s(CatalogAction.INSTALLED, off = true)
  }
}

/**
 * Material's shared X axis, small: the page slides in a little from the side it belongs to while the other fades.
 * Critically damped, through [Motion], so "Remove animations" and the speed setting apply.
 */
private fun AnimatedContentTransitionScope<CatalogPlugin?>.sharedAxis(forward: Boolean): ContentTransform {
  val slide = Motion.spring<IntOffset>(dampingRatio = 1f, stiffness = 600f)
  val dir = if (forward) 1 else -1
  return (slideInHorizontally(slide) { dir * it / 12 } + fadeIn(Motion.tween(160, delayMillis = 40))) togetherWith
    (slideOutHorizontally(slide) { -dir * it / 12 } + fadeOut(Motion.tween(90)))
}

/** The sheet over the page: wide enough for sidebar + three cards on the Tab S9 in landscape. */
private val SHEET_MAX_WIDTH = 1160.dp
private val SHEET_MAX_HEIGHT = 900.dp

/** Pixel size icons are decoded to (the largest place one is drawn: the page's header). */
private val PICTURE_ICON = 96.dp

/** Space kept under the grid's last row while the select bar covers it. */
private val SELECT_BAR_SPACE = 88.dp
private val SELECT_BAR_MAX = 640.dp
private val INSTALL_SELECTED_MIN = 168.dp

/** The download fraction the state preview shows. */
private const val PREVIEW_PROGRESS = 0.42f
