package dev.penlab.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import dev.penlab.app.ui.theme.PenLabTextStyles
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.search.NoteMatch
import dev.penlab.app.search.SearchGroups
import dev.penlab.app.search.SearchTarget
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabEmptyState
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.components.PenLabMenuItem
import dev.penlab.app.ui.components.PenLabSectionHeader
import dev.penlab.app.ui.theme.FolderPalette
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing

/**
 * The library, one folder at a time: a calm header (search, Import menu, New folder, Settings,
 * New notebook), the folder trail, then at the top level a Continue strip and one shelf per
 * course, or inside a folder its folders and notebooks. The trail goes back up; so does Back.
 * Each card has a visible three-dot menu, and long-press opens the same one.
 */
@Composable
fun LibraryScreen(
  /** Notes are in the app's private storage: offer to keep them in Documents/PenLab (see [StorageBanner]). */
  storageBanner: Boolean,
  onAllowStorage: () -> Unit,
  onDismissStorageBanner: () -> Unit,
  /** Opens the system folder picker; every PDF in it (and its subfolders) is imported. */
  onImportFolder: () -> Unit,
  /** Search across titles, folders, typed text and handwriting (see [LibrarySearchResults]). */
  searchQuery: String,
  onSearchQuery: (String) -> Unit,
  searchResults: SearchGroups,
  /** The results are for the query in the box (false while a newer search is still being made). */
  searchSettled: Boolean,
  /** (notebooks read, notebooks to read) while catching up, else null. */
  searchReading: Pair<Int, Int>?,
  /** Opens the notebook at the page of a typed-text or handwriting match. */
  onOpenNote: (NoteMatch) -> Unit,
  notebooks: List<NotebookInfo>,
  folders: List<String>,
  /** The folder being shown ("" = top level). Kept by the caller so it survives opening a notebook. */
  current: String,
  onFolderChange: (String) -> Unit,
  darkPage: Boolean,
  messages: SnackbarHostState,
  onOpen: (NotebookInfo) -> Unit,
  onCreate: (title: String, folder: String, kind: NotebookKind, style: PageStyle, landscape: Boolean) -> Unit,
  onCreateFolder: (String) -> Unit,
  /** Opens the system file picker for importable files; they are imported into [current]. */
  onImportPdf: () -> Unit,
  /** Labels of the importers that exist (the registry's): the Import menu names these formats. */
  importFormats: List<String> = emptyList(),
  onRenameFolder: (from: String, to: String) -> Unit,
  /** Folder colours by path (see [folderColor] for inheritance). */
  folderColors: Map<String, Int>,
  onFolderColor: (path: String, color: Int?) -> Unit,
  onDeleteFolder: (String) -> Unit,
  onRename: (NotebookInfo, String) -> Unit,
  onMove: (NotebookInfo, String) -> Unit,
  onDelete: (NotebookInfo) -> Unit,
  onExport: (NotebookInfo) -> Unit,
  onShare: (NotebookInfo) -> Unit,
  onTurn: (NotebookInfo) -> Unit,
  onOpenSettings: () -> Unit,
  /** The Welcome sheet is wanted (first run, or opened from Settings); [onWelcomeClosed] ends it for good. */
  showWelcome: Boolean,
  onWelcomeClosed: () -> Unit,
  /** Where a notebook's cover picture is (it may not exist yet). */
  coverFile: (NotebookInfo, Boolean) -> java.io.File,
  /** How notebooks are ordered (Sort button beside the folder trail); folders keep their own order. */
  sort: LibrarySort = DEFAULT_LIBRARY_SORT,
  onSortChange: (LibrarySort) -> Unit = {},
  /** Notebooks as rows (true) or cards (false): the Grid / List switch beside Sort. */
  listView: Boolean = false,
  onListViewChange: (Boolean) -> Unit = {},
  /** Opens the trash (the sidebar's Trash row); null hides the row. */
  onOpenTrash: (() -> Unit)? = null,
  /** Guarded folder roots currently locked (hide counts & previews). */
  lockedRoots: Set<String> = emptySet(),
  /** Guarded folder roots currently unlocked. */
  unlockedRoots: Set<String> = emptySet(),
  /** All configured guarded roots (locked + unlocked); excluded from top-level Continue. */
  guardedRoots: Set<String> = emptySet(),
  /** Guarded roots that have at-rest encryption enabled. */
  encryptedRoots: Set<String> = emptySet(),
  /** Folders discovered in `.keys/` whose key needs a recovery code on this device. */
  recoveryRoots: Set<String> = emptySet(),
  /** True when a folder may have a new lock attached. */
  canLockFolder: (String) -> Boolean = { false },
  onLockFolder: (String) -> Unit = {},
  onRemoveFolderLock: (String) -> Unit = {},
  onLockNow: (String) -> Unit = {},
  onToggleEncryption: (String) -> Unit = {},
  onEnterRecoveryCode: (String) -> Unit = {},
  /** Plugin screens placed in a folder's ⋯ menu and folder header (`placement: "folderMenu"`). */
  folderMenuPlugins: List<dev.penlab.app.plugins.PluginRegistry.Entry<dev.penlab.plugin.PageAction>> = emptyList(),
  onRunFolderPlugin: (folder: String, entry: dev.penlab.app.plugins.PluginRegistry.Entry<dev.penlab.plugin.PageAction>) -> Unit = { _, _ -> },
) {
  var creating by remember { mutableStateOf(false) }
  var creatingFolder by remember { mutableStateOf(false) }
  var renaming by remember { mutableStateOf<NotebookInfo?>(null) }
  var moving by remember { mutableStateOf<NotebookInfo?>(null) }
  var renamingFolder by remember { mutableStateOf<String?>(null) }
  var movingFolder by remember { mutableStateOf<String?>(null) }
  var colouringFolder by remember { mutableStateOf<String?>(null) }

  BackHandler(enabled = current.isNotEmpty()) { onFolderChange(current.substringBeforeLast("/", "")) }

  val subfolders = remember(folders, current) {
    folders.filter { it.substringBeforeLast("/", "") == current && it != current }
  }
  val here = remember(notebooks, current, sort) { sortNotebooks(notebooks.filter { it.folder == current }, sort) }
  // Courses (a term folder opens up into its courses): the sidebar rows and the list's groups.
  val courses = remember(folders, notebooks) { courseEntries(folders, notebooks) }
  // What a tap on a result, or Enter on the first one, does. Showing a folder also clears the search,
  // which would otherwise keep covering the library.
  val openTarget: (SearchTarget) -> Unit = { target ->
    when (target) {
      is SearchTarget.Notebook -> onOpen(target.notebook)
      is SearchTarget.Folder -> {
        onSearchQuery("")
        onFolderChange(target.path)
      }
      is SearchTarget.Note -> onOpenNote(target.match)
    }
  }

  val compactLibrary = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < PenLabLayout.libraryCompactBelow.value
  androidx.compose.runtime.CompositionLocalProvider(LocalCompactLibrary provides compactLibrary) {
  Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
      LibraryHeader(
        current = current,
        searchQuery = searchQuery,
        onSearchQuery = onSearchQuery,
        searchReading = searchReading,
        onSubmitSearch = { searchResults.first()?.let(openTarget) },
        onImportPdf = onImportPdf,
        importFormats = importFormats,
        onImportFolder = onImportFolder,
        onNewFolder = { creatingFolder = true },
        onOpenSettings = onOpenSettings,
        onNewNotebook = { creating = true },
        // An empty library or folder has its own "New notebook" button in the middle; that one is
        // the screen's primary, so this one steps back to the tonal style of its neighbours.
        newNotebookIsPrimary = !(searchQuery.isBlank() && subfolders.isEmpty() && here.isEmpty()),
      )
      // Landscape tablet: the courses sit in a sidebar (one tap to any course); narrower screens keep
      // the folder trail alone, so the notebooks get the width.
      BoxWithConstraints(Modifier.fillMaxSize()) {
      val sidebar = maxWidth >= PenLabLayout.sidebarMinWidth
      Row(Modifier.fillMaxSize()) {
      if (sidebar) {
        LibrarySidebar(
          courses = courses,
          allSelected = current.isEmpty(),
          selected = selectedCourse(courses, current),
          folderColors = folderColors,
          lockedRoots = lockedRoots,
          unlockedRoots = unlockedRoots,
          onAll = { onFolderChange("") },
          onCourse = onFolderChange,
          onNewFolder = { creatingFolder = true },
          onOpenTrash = onOpenTrash,
        )
      }
      Column(Modifier.weight(1f).fillMaxHeight()) {
      // Phone: the folder title shares its row with plugins, Lock, the view switch and Sort, which left it about
      // 20 dp. Inside a folder the controls get their own row under the title; Sort shows only its icon.
      val compactRow = LocalCompactLibrary.current
      val folderControls: @Composable RowScope.() -> Unit = {
        if (searchQuery.isBlank() && current.isNotEmpty()) {
          val activeUnlockedRoot = unlockedRoots.firstOrNull { current == it || current.startsWith("$it/") }
          for (entry in folderMenuPlugins) {
            FilledTonalButton(
              onClick = { onRunFolderPlugin(current, entry) },
              shape = PenLabShapes.pill,
              colors = ButtonDefaults.filledTonalButtonColors(containerColor = PenLabComponentTokens.chipIdleBg, contentColor = MaterialTheme.colorScheme.onSurface),
              border = BorderStroke(PenLabLayout.hairline, MaterialTheme.colorScheme.outline),
              modifier = Modifier.padding(end = PenLabSpacing.xs).heightIn(min = PenLabSpacing.touchTarget),
              contentPadding = PaddingValues(horizontal = PenLabSpacing.md, vertical = PenLabSpacing.xs),
            ) {
              val ownIcon = (entry.capability as? dev.penlab.app.plugins.external.HasExternalIcon)?.externalIcon
              if (ownIcon != null) Icon(ownIcon, contentDescription = null, modifier = Modifier.size(PenLabLayout.iconSmall))
              else Icon(PenLabIcons.Plugin, contentDescription = null, modifier = Modifier.size(PenLabLayout.iconSmall))
              Spacer(Modifier.width(PenLabSpacing.xs))
              Text(entry.capability.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
          }
          if (activeUnlockedRoot != null) {
            FilledTonalButton(
              onClick = { onLockNow(activeUnlockedRoot) },
              shape = PenLabShapes.pill,
              colors = ButtonDefaults.filledTonalButtonColors(containerColor = PenLabComponentTokens.chipIdleBg, contentColor = MaterialTheme.colorScheme.onSurface),
              border = BorderStroke(PenLabLayout.hairline, MaterialTheme.colorScheme.outline),
              modifier = Modifier.padding(end = PenLabSpacing.xs).heightIn(min = PenLabSpacing.touchTarget),
              contentPadding = PaddingValues(horizontal = PenLabSpacing.md, vertical = PenLabSpacing.xs),
            ) {
              Icon(PenLabIcons.Lock, contentDescription = null, modifier = Modifier.size(PenLabLayout.iconSmall))
              Spacer(Modifier.width(PenLabSpacing.xs))
              Text("Lock", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
          }
        }
        if (searchQuery.isBlank() && (here.isNotEmpty() || subfolders.isNotEmpty() || current.isEmpty() && notebooks.isNotEmpty())) {
          ViewSwitch(listView, onListViewChange)
        }
        // Not while searching (results have their own order) and not for a library with nothing to put in order.
        if (searchQuery.isBlank() && showSortControl(notebooks.size)) {
          SortButton(sort, onSortChange, iconOnly = compactRow)
          Spacer(Modifier.width(libraryGutter()))
        }
      }
      // At the top level the title is the short "Notebooks", so the controls fit beside it even on a phone (a row saved).
      if (compactRow && current.isNotEmpty()) {
        FolderTrail(current, folderColors, onGo = onFolderChange)
        Row(Modifier.fillMaxWidth().padding(start = libraryGutter()), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = folderControls)
      } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          FolderTrail(current, folderColors, onGo = onFolderChange, modifier = Modifier.weight(1f))
          folderControls()
        }
      }

      if (storageBanner) StorageBanner(onAllowStorage, onDismissStorageBanner)

      if (searchQuery.isNotBlank()) {
        LibrarySearchResults(searchQuery, searchResults, searchSettled, searchReading, openTarget)
      } else if (subfolders.isEmpty() && here.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          if (current.isEmpty()) EmptyLibraryState(onNewNotebook = { creating = true }, onImportPdf = onImportPdf)
          else EmptyFolderState(current.substringAfterLast("/"), onNewNotebook = { creating = true }, onImportPdf = onImportPdf)
        }
      } else if (listView) {
        LibraryList(
          notebooks = notebooks,
          courses = courses,
          current = current,
          subfolders = subfolders,
          darkPage = darkPage,
          sort = sort,
          folderColors = folderColors,
          coverFile = coverFile,
          onOpen = onOpen,
          onFolderChange = onFolderChange,
          onRename = { renaming = it },
          onMove = { moving = it },
          onDelete = onDelete,
          onExport = onExport,
          onShare = onShare,
          onTurn = onTurn,
          onRenameFolder = { renamingFolder = it },
          onMoveFolder = { movingFolder = it },
          onColorFolder = { colouringFolder = it },
          onDeleteFolder = onDeleteFolder,
          lockedRoots = lockedRoots,
          unlockedRoots = unlockedRoots,
          encryptedRoots = encryptedRoots,
          recoveryRoots = recoveryRoots,
          canLockFolder = canLockFolder,
          onLockFolder = onLockFolder,
          onRemoveFolderLock = onRemoveFolderLock,
          onLockNow = onLockNow,
          onToggleEncryption = onToggleEncryption,
          onEnterRecoveryCode = onEnterRecoveryCode,
          folderMenuPlugins = folderMenuPlugins,
          onRunFolderPlugin = onRunFolderPlugin,
        )
      } else {
        LibraryGrid(
          notebooks = notebooks,
          folders = folders,
          current = current,
          subfolders = subfolders,
          here = here,
          darkPage = darkPage,
          sort = sort,
          folderColors = folderColors,
          coverFile = coverFile,
          onOpen = onOpen,
          onFolderChange = onFolderChange,
          onRename = { renaming = it },
          onMove = { moving = it },
          onDelete = onDelete,
          onExport = onExport,
          onShare = onShare,
          onTurn = onTurn,
          onRenameFolder = { renamingFolder = it },
          onMoveFolder = { movingFolder = it },
          onColorFolder = { colouringFolder = it },
          onDeleteFolder = onDeleteFolder,
          lockedRoots = lockedRoots,
          unlockedRoots = unlockedRoots,
          guardedRoots = guardedRoots,
          encryptedRoots = encryptedRoots,
          recoveryRoots = recoveryRoots,
          canLockFolder = canLockFolder,
          onLockFolder = onLockFolder,
          onRemoveFolderLock = onRemoveFolderLock,
          onLockNow = onLockNow,
          onToggleEncryption = onToggleEncryption,
          onEnterRecoveryCode = onEnterRecoveryCode,
          folderMenuPlugins = folderMenuPlugins,
          onRunFolderPlugin = onRunFolderPlugin,
        )
      }
      }
      }
      }
    }

    SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = PenLabSpacing.lg)) { data ->
      ToolbarMessage(data.visuals.message, data.visuals.actionLabel, onAction = data::performAction)
    }
  }
  } // CompositionLocalProvider

  if (showWelcome) {
    val first = startWritingCreatesNotebook(notebooks.size)
    FirstLaunchSheet(
      startLabel = if (first) "Start writing" else "Done",
      onSkip = onWelcomeClosed,
      onStart = {
        onWelcomeClosed()
        if (first) onCreate("", current, FallbackPaperDefaults.kind, FallbackPaperDefaults.style, FallbackPaperDefaults.landscape)
      },
      onImportPdf = {
        onWelcomeClosed()
        onImportPdf()
      },
    )
  }
  if (creating) {
    NewNotebookDialog(
      folder = current,
      onDismiss = { creating = false },
      onCreate = { title, kind, style, landscape ->
        creating = false
        onCreate(title, current, kind, style, landscape)
      },
    )
  }
  if (creatingFolder) {
    val where = if (current.isEmpty()) "" else " in ${current.substringAfterLast("/")}"
    TextPromptDialog("New folder$where", "Name (e.g. Mechanics)", "", "Create", onDismiss = { creatingFolder = false }) { name ->
      creatingFolder = false
      if (name.isNotBlank()) onCreateFolder(if (current.isEmpty()) name else "$current/$name")
    }
  }
  renamingFolder?.let { folder ->
    TextPromptDialog("Rename folder", "Name", folder.substringAfterLast("/"), "Rename", onDismiss = { renamingFolder = null }) { name ->
      renamingFolder = null
      val parent = folder.substringBeforeLast("/", "")
      if (name.isNotBlank()) onRenameFolder(folder, if (parent.isEmpty()) name else "$parent/$name")
    }
  }
  renaming?.let { notebook ->
    TextPromptDialog("Rename notebook", "Title", notebook.title, "Rename", onDismiss = { renaming = null }) {
      renaming = null
      onRename(notebook, it)
    }
  }
  movingFolder?.let { folder ->
    val name = folder.substringAfterLast("/")
    MoveToFolderDialog(
      itemName = name,
      current = folder.substringBeforeLast("/", ""),
      folders = folders,
      folderColors = folderColors,
      movingFolder = folder,
      onDismiss = { movingFolder = null },
    ) { parent ->
      movingFolder = null
      onRenameFolder(folder, if (parent.isEmpty()) name else "$parent/$name")
    }
  }
  colouringFolder?.let { folder ->
    FolderColorDialog(folder.substringAfterLast("/"), folderColors[folder], onDismiss = { colouringFolder = null }) { color ->
      colouringFolder = null
      onFolderColor(folder, color)
    }
  }
  moving?.let { notebook ->
    MoveToFolderDialog(notebook.title, notebook.folder, folders, folderColors, onDismiss = { moving = null }, onMove = {
      moving = null
      onMove(notebook, it)
    })
  }
}

/** True on a phone-width window: the library tightens its gutters, cards and header (see [PenLabLayout.libraryCompactBelow]). */
internal val LocalCompactLibrary = androidx.compose.runtime.compositionLocalOf { false }

/** The library's side gutter for this window. */
@Composable
internal fun libraryGutter(): androidx.compose.ui.unit.Dp =
  if (LocalCompactLibrary.current) PenLabLayout.libraryGutterCompact else PenLabLayout.libraryGutter

/**
 * Search pill on the left; Import menu, New folder, Settings and the primary New notebook pill on
 * the right. In portrait the search gets its own line so the buttons never get squashed.
 */
@Composable
private fun LibraryHeader(
  current: String,
  searchQuery: String,
  onSearchQuery: (String) -> Unit,
  searchReading: Pair<Int, Int>?,
  onSubmitSearch: () -> Unit,
  onImportPdf: () -> Unit,
  importFormats: List<String>,
  onImportFolder: () -> Unit,
  onNewFolder: () -> Unit,
  onOpenSettings: () -> Unit,
  onNewNotebook: () -> Unit,
  newNotebookIsPrimary: Boolean,
) {
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val narrow = maxWidth < PenLabLayout.sidebarMinWidth
    // Phone: the row (Import, New folder, Settings, New notebook) was about 375 dp wide in 312 dp, so the main
    // button got squeezed and its label cut. Import keeps its icon and menu chevron; New notebook says "New".
    val compact = maxWidth < PenLabLayout.libraryCompactBelow
    val actions: @Composable () -> Unit = {
      val scheme = MaterialTheme.colorScheme
      ImportMenuButton(current, importFormats, onImportPdf, onImportFolder, iconOnly = compact)
      Spacer(Modifier.width(PenLabSpacing.xs))
      PenLabIconButton(
        icon = PenLabIcons.FolderPlus,
        contentDescription = "New folder",
        containerColor = PenLabComponentTokens.chipIdleBg,
        borderColor = scheme.outline,
        onClick = onNewFolder,
        visualSize = PenLabSpacing.touchTarget, // as tall as the Import and New pills beside it
      )
      Spacer(Modifier.width(PenLabSpacing.xs))
      PenLabIconButton(
        icon = PenLabIcons.Settings,
        contentDescription = "Settings",
        containerColor = PenLabComponentTokens.chipIdleBg,
        borderColor = scheme.outline,
        onClick = onOpenSettings,
        visualSize = PenLabSpacing.touchTarget,
      )
      Spacer(Modifier.width(PenLabSpacing.xs))
      val label: @Composable RowScope.() -> Unit = {
        Icon(PenLabIcons.FilePlus, contentDescription = null, modifier = Modifier.size(PenLabLayout.iconMedium))
        Spacer(Modifier.width(PenLabSpacing.sm))
        Text(if (compact) "New" else "New notebook", style = MaterialTheme.typography.labelLarge, maxLines = 1)
      }
      val buttonPadding = PaddingValues(horizontal = if (compact) PenLabSpacing.md else PenLabSpacing.lg, vertical = PenLabSpacing.sm)
      if (newNotebookIsPrimary) {
        Button(
          onClick = onNewNotebook,
          shape = PenLabShapes.pill,
          colors = ButtonDefaults.buttonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary),
          modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
          contentPadding = buttonPadding,
          content = label,
        )
      } else {
        FilledTonalButton(
          onClick = onNewNotebook,
          shape = PenLabShapes.pill,
          colors = ButtonDefaults.filledTonalButtonColors(containerColor = PenLabComponentTokens.chipIdleBg, contentColor = scheme.onSurface),
          border = BorderStroke(PenLabLayout.hairline, scheme.outline),
          modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
          contentPadding = buttonPadding,
          content = label,
        )
      }
    }
    val padding = Modifier.fillMaxWidth().padding(start = libraryGutter(), end = libraryGutter(), top = libraryGutter(), bottom = PenLabSpacing.sm)
    if (narrow) {
      Column(padding) {
        PenLabSearchField(searchQuery, onSearchQuery, Modifier.fillMaxWidth(), searchReading, onSubmitSearch)
        Row(Modifier.fillMaxWidth().padding(top = PenLabSpacing.md), verticalAlignment = Alignment.CenterVertically) {
          Spacer(Modifier.weight(1f))
          actions()
        }
      }
    } else {
      Row(padding, verticalAlignment = Alignment.CenterVertically) {
        PenLabSearchField(searchQuery, onSearchQuery, Modifier.width(PenLabLayout.searchWidthOverSidebar), searchReading, onSubmitSearch)
        Spacer(Modifier.weight(1f))
        actions()
      }
    }
  }
}

/** One "Import" pill that opens a menu: PDF files or a whole folder (see [importMenuEntries]). */
@Composable
private fun ImportMenuButton(current: String, formats: List<String>, onImportPdf: () -> Unit, onImportFolder: () -> Unit, iconOnly: Boolean = false) {
  var open by remember { mutableStateOf(false) }
  val scheme = MaterialTheme.colorScheme
  Box {
    FilledTonalButton(
      onClick = { open = true },
      shape = PenLabShapes.pill,
      colors = ButtonDefaults.filledTonalButtonColors(containerColor = PenLabComponentTokens.chipIdleBg, contentColor = scheme.onSurface),
      border = BorderStroke(PenLabLayout.hairline, scheme.outline), // the pale fill alone is ~1.1:1 on the page
      modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).semantics { contentDescription = "Import" },
      contentPadding = PaddingValues(start = if (iconOnly) PenLabSpacing.md else PenLabSpacing.lg, end = PenLabSpacing.md, top = PenLabSpacing.sm, bottom = PenLabSpacing.sm),
    ) {
      Icon(PenLabIcons.Save, contentDescription = null, modifier = Modifier.size(PenLabLayout.iconMedium))
      if (!iconOnly) {
        Spacer(Modifier.width(PenLabSpacing.sm))
        Text("Import", style = MaterialTheme.typography.labelLarge, maxLines = 1)
      }
      Icon(PenLabIcons.ChevronDown, contentDescription = null, modifier = Modifier.padding(start = PenLabSpacing.xs).size(PenLabLayout.iconSmall))
    }
    LibraryMenu(open, onDismiss = { open = false }) {
      for (entry in importMenuEntries(current, formats)) {
        PenLabMenuItem(
          label = entry.label,
          subtitle = entry.subtitle,
          icon = if (entry.option == ImportOption.PDF_FILES) PenLabIcons.Pdf else PenLabIcons.Folder,
          onClick = {
            open = false
            if (entry.option == ImportOption.PDF_FILES) onImportPdf() else onImportFolder()
          },
          iconWell = true,
        )
      }
    }
  }
}

/**
 * "Notebooks › Mechanics › Lectures": ancestors are tappable, the folder you are in is the big
 * Bricolage title with its colour dot. Scrolled to the end so the active folder is always visible.
 */
@Composable
private fun FolderTrail(current: String, folderColors: Map<String, Int>, onGo: (String) -> Unit, modifier: Modifier = Modifier) {
  val crumbs = remember(current) { breadcrumbs(current) }
  val scheme = MaterialTheme.colorScheme
  val scroll = rememberScrollState()
  LaunchedEffect(current, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  Row(
    modifier.fillMaxWidth().padding(horizontal = libraryGutter()).horizontalScroll(scroll),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    crumbs.forEachIndexed { i, crumb ->
      val last = i == crumbs.lastIndex
      if (last) {
        folderColor(crumb.path, folderColors)?.takeIf { crumb.path.isNotEmpty() }?.let {
          Box(Modifier.size(PenLabLayout.dotLarge).background(Color(it), CircleShape))
          Spacer(Modifier.width(PenLabSpacing.sm))
        }
        Text(
          crumb.label,
          color = scheme.onSurface,
          style = MaterialTheme.typography.headlineSmall,
          maxLines = 1,
          modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).padding(vertical = PenLabSpacing.sm).semantics { heading() },
        )
      } else {
        Box(
          Modifier.clip(PenLabShapes.small).clickable(role = Role.Button) { onGo(crumb.path) }
            .heightIn(min = PenLabSpacing.touchTarget).padding(horizontal = PenLabSpacing.sm),
          contentAlignment = Alignment.Center,
        ) {
          Text(crumb.label, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
        Icon(PenLabIcons.ChevronRight, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = PenLabSpacing.xs).size(PenLabLayout.iconSmall))
      }
    }
  }
}

/**
 * "Sort: Recent" with a chevron; opens a menu of the three orders ([LibrarySort]) with a check on
 * the current one. Quiet text button, so it does not compete with the header's New notebook pill.
 */
/** Below this width the sidebar is hidden (portrait tablet, phone). */

/**
 * The library sidebar: All notebooks, every course with its colour and count (a term's courses
 * under the term's name), Trash, and New folder. The row you are in is marked.
 */
@Composable
private fun LibrarySidebar(
  courses: List<CourseEntry>,
  allSelected: Boolean,
  selected: String?,
  folderColors: Map<String, Int>,
  lockedRoots: Set<String>,
  unlockedRoots: Set<String>,
  onAll: () -> Unit,
  onCourse: (String) -> Unit,
  onNewFolder: () -> Unit,
  onOpenTrash: (() -> Unit)?,
) {
  val scheme = MaterialTheme.colorScheme
  Column(
    Modifier
      .width(PenLabLayout.sidebarWidth)
      .fillMaxHeight()
      .padding(start = libraryGutter(), end = PenLabSpacing.sm, bottom = PenLabSpacing.lg)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    SidebarRow("All notebooks", allSelected, onAll, leading = {
      Icon(PenLabIcons.AllNotebooks, contentDescription = null, tint = if (allSelected) scheme.primary else scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconMedium))
    })
    if (courses.isNotEmpty()) {
      Text(
        COURSES_HEADING,
        color = scheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = PenLabSpacing.md, top = PenLabSpacing.lg, bottom = PenLabSpacing.xs),
      )
    }
    var shownTerm: String? = null
    for (course in courses) {
      // A term gets a small heading once, above its courses; they sit a little in from the edge so a
      // top-level course that sorts after a term is not mistaken for one of its courses.
      if (course.term != shownTerm) {
        shownTerm = course.term
        if (shownTerm != null) {
          Text(
            shownTerm.replace("/", " › "),
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = PenLabSpacing.lg, top = PenLabSpacing.md, bottom = PenLabSpacing.xs),
          )
        }
      }
      val isLocked = course.path in lockedRoots
      val isUnlocked = course.path in unlockedRoots
      SidebarRow(course.name, course.path == selected, { onCourse(course.path) }, trailing = if (isLocked) null else course.count.toString(), indent = if (course.term != null) PenLabSpacing.sm else 0.dp, leading = {
        when {
          isLocked -> Icon(PenLabIcons.Lock, contentDescription = "Locked", tint = folderColor(course.path, folderColors)?.let { Color(it) } ?: scheme.primary, modifier = Modifier.size(PenLabLayout.iconSmall))
          isUnlocked -> Icon(PenLabIcons.LockOpen, contentDescription = "Unlocked", tint = folderColor(course.path, folderColors)?.let { Color(it) } ?: scheme.primary, modifier = Modifier.size(PenLabLayout.iconSmall))
          else -> Box(Modifier.size(PenLabLayout.dotLarge).background(folderColor(course.path, folderColors)?.let { Color(it) } ?: scheme.onSurfaceVariant, CircleShape))
        }
      })
    }
    Spacer(Modifier.height(PenLabSpacing.md))
    if (onOpenTrash != null) {
      SidebarRow("Trash", false, onOpenTrash, leading = {
        Icon(PenLabIcons.Delete, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconMedium))
      })
    }
    SidebarRow("New folder", false, onNewFolder, leading = {
      Icon(PenLabIcons.FolderPlus, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconMedium))
    })
  }
}

@Composable
private fun SidebarRow(label: String, selected: Boolean, onClick: () -> Unit, trailing: String? = null, indent: Dp = 0.dp, leading: @Composable () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Row(
    Modifier
      .padding(start = indent)
      .fillMaxWidth()
      .heightIn(min = PenLabSpacing.touchTarget)
      .clip(PenLabShapes.small)
      .background(if (selected) PenLabComponentTokens.chipSelectedBg else Color.Transparent)
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { this.selected = selected }
      .padding(horizontal = PenLabSpacing.md),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(PenLabLayout.iconMedium), contentAlignment = Alignment.Center) { leading() }
    Spacer(Modifier.width(PenLabSpacing.md))
    Text(
      label,
      color = if (selected) PenLabComponentTokens.chipSelectedContent else scheme.onSurface,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (trailing != null) {
      Spacer(Modifier.width(PenLabSpacing.sm))
      Text(trailing, color = scheme.onSurfaceVariant, style = PenLabTextStyles.tabularMedium, maxLines = 1)
    }
  }
}

/** Grid / List: how the notebooks are shown. Two icon buttons, the chosen one filled. */
@Composable
private fun ViewSwitch(listView: Boolean, onChange: (Boolean) -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Row(
    Modifier.padding(end = PenLabSpacing.sm).clip(PenLabShapes.pill).background(PenLabComponentTokens.chipIdleBg).padding(3.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    for ((isList, icon, label) in listOf(Triple(false, PenLabIcons.GridView, "Grid view"), Triple(true, PenLabIcons.ListView, "List view"))) {
      val on = isList == listView
      Box(
        Modifier
          .size(width = 52.dp, height = PenLabSpacing.touchTarget)
          .clip(PenLabShapes.pill)
          .background(if (on) scheme.surface else Color.Transparent)
          .clickable(role = Role.RadioButton) { onChange(isList) }
          .semantics { contentDescription = label; selected = on },
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = if (on) scheme.primary else scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconMedium))
      }
    }
  }
}

/**
 * The list view: sub-folders as rows, then the notebooks as rows. At the top level every notebook
 * is listed, grouped under its course (see [listGroups]); inside a folder, only that folder's.
 */
@Composable
private fun LibraryList(
  notebooks: List<NotebookInfo>,
  courses: List<CourseEntry>,
  current: String,
  subfolders: List<String>,
  darkPage: Boolean,
  sort: LibrarySort,
  folderColors: Map<String, Int>,
  coverFile: (NotebookInfo, Boolean) -> java.io.File,
  onOpen: (NotebookInfo) -> Unit,
  onFolderChange: (String) -> Unit,
  onRename: (NotebookInfo) -> Unit,
  onMove: (NotebookInfo) -> Unit,
  onDelete: (NotebookInfo) -> Unit,
  onExport: (NotebookInfo) -> Unit,
  onShare: (NotebookInfo) -> Unit,
  onTurn: (NotebookInfo) -> Unit,
  onRenameFolder: (String) -> Unit,
  onMoveFolder: (String) -> Unit,
  onColorFolder: (String) -> Unit,
  onDeleteFolder: (String) -> Unit,
  lockedRoots: Set<String> = emptySet(),
  unlockedRoots: Set<String> = emptySet(),
  encryptedRoots: Set<String> = emptySet(),
  recoveryRoots: Set<String> = emptySet(),
  canLockFolder: (String) -> Boolean = { false },
  onLockFolder: (String) -> Unit = {},
  onRemoveFolderLock: (String) -> Unit = {},
  onLockNow: (String) -> Unit = {},
  onToggleEncryption: (String) -> Unit = {},
  onEnterRecoveryCode: (String) -> Unit = {},
  folderMenuPlugins: List<dev.penlab.app.plugins.PluginRegistry.Entry<dev.penlab.plugin.PageAction>> = emptyList(),
  onRunFolderPlugin: (folder: String, entry: dev.penlab.app.plugins.PluginRegistry.Entry<dev.penlab.plugin.PageAction>) -> Unit = { _, _ -> },
) {
  val scheme = MaterialTheme.colorScheme
  val groups = remember(notebooks, courses, current, sort) { listGroups(notebooks, courses, current, sort) }
  val list = androidx.compose.foundation.lazy.rememberLazyListState()
  var shownSort by remember { mutableStateOf(sort) }
  LaunchedEffect(sort) {
    if (sort != shownSort) {
      shownSort = sort
      list.scrollToItem(0)
    }
  }
  androidx.compose.foundation.lazy.LazyColumn(
    state = list,
    contentPadding = PaddingValues(start = libraryGutter(), end = libraryGutter(), top = PenLabSpacing.sm, bottom = PenLabSpacing.xxl),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    // Inside a folder its sub-folders come first; at the top level the courses are the groups below.
    if (current.isNotEmpty()) {
      items(subfolders.size, key = { "folder:" + subfolders[it] }) { i ->
        val folder = subfolders[i]
        val needsRec = folder in recoveryRoots
        val isLocked = folder in lockedRoots || needsRec
        val isUnlocked = folder in unlockedRoots && !needsRec
        val isEncrypted = folder in encryptedRoots || needsRec
        val lockState = when {
          needsRec -> FolderLockMenuState.NEEDS_RECOVERY
          isLocked -> FolderLockMenuState.LOCKED
          isUnlocked -> FolderLockMenuState.UNLOCKED
          canLockFolder(folder) -> FolderLockMenuState.CAN_LOCK
          else -> FolderLockMenuState.NONE
        }
        FolderListRow(
          name = folder.substringAfterLast("/"),
          count = if (isLocked) 0 else notebooks.count { it.folder == folder || it.folder.startsWith("$folder/") },
          color = folderColor(folder, folderColors),
          onOpen = { if (needsRec) onEnterRecoveryCode(folder) else onFolderChange(folder) },
          onRename = { onRenameFolder(folder) },
          onMove = { onMoveFolder(folder) },
          onColor = { onColorFolder(folder) },
          onDelete = { onDeleteFolder(folder) },
          locked = isLocked,
          unlockedGuard = isUnlocked,
          encrypted = isEncrypted,
          needsRecovery = needsRec,
          lockState = lockState,
          onLockFolder = { onLockFolder(folder) },
          onRemoveLock = { onRemoveFolderLock(folder) },
          onLockNow = { onLockNow(folder) },
          onToggleEncryption = { onToggleEncryption(folder) },
          onEnterRecoveryCode = { onEnterRecoveryCode(folder) },
          folderPlugins = if (needsRec) emptyList() else folderMenuPlugins.map { e ->
            FolderPluginAction(e.capability.label, (e.capability as? dev.penlab.app.plugins.external.HasExternalIcon)?.externalIcon) { onRunFolderPlugin(folder, e) }
          },
        )
      }
    }
    for ((group, members) in groups) {
      if (members.isEmpty()) continue
      if (current.isEmpty()) {
        item(key = "group:" + (group ?: "")) {
          Row(
            Modifier.fillMaxWidth().padding(top = PenLabSpacing.lg, bottom = PenLabSpacing.xs, start = PenLabSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            // The key is the course's path: its name is the header, its term (if any) follows, muted.
            if (group != null) {
              Box(Modifier.size(PenLabLayout.dot).background(folderColor(group, folderColors)?.let { Color(it) } ?: scheme.onSurfaceVariant, CircleShape))
              Spacer(Modifier.width(PenLabSpacing.sm))
            }
            Text(group?.substringAfterLast("/") ?: "Not in a folder", color = scheme.onSurface, style = MaterialTheme.typography.titleSmall)
            val term = group?.substringBeforeLast("/", "")?.ifEmpty { null }
            if (term != null) {
              Spacer(Modifier.width(PenLabSpacing.sm))
              Text(term.replace("/", " › "), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
            Spacer(Modifier.width(PenLabSpacing.sm))
            Text(notebooksLabel(members.size), color = scheme.onSurfaceVariant, style = PenLabTextStyles.tabularMedium)
          }
        }
      }
      items(members.size, key = { "nb:" + members[it].id }) { i ->
        val notebook = members[i]
        // The place is the folder inside the course ("Tutorials"), nothing for a notebook directly in it.
        val place = notebook.folder.removePrefix(group ?: current).trimStart('/').ifEmpty { null }?.replace("/", " › ")
        NotebookListRow(
          notebook = notebook,
          darkPage = darkPage,
          coverFile = coverFile,
          place = place,
          accent = folderColor(notebook.folder, folderColors),
          onOpen = { onOpen(notebook) },
          onRename = { onRename(notebook) },
          onMove = { onMove(notebook) },
          onDelete = { onDelete(notebook) },
          onExport = { onExport(notebook) },
          onShare = { onShare(notebook) },
          onTurn = { onTurn(notebook) },
        )
      }
    }
  }
}

@Composable
private fun SortButton(sort: LibrarySort, onChange: (LibrarySort) -> Unit, iconOnly: Boolean = false) {
  var open by remember { mutableStateOf(false) }
  val scheme = MaterialTheme.colorScheme
  Box {
    TextButton(
      onClick = { open = true },
      modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).semantics { contentDescription = "Sort notebooks, now by ${sort.label}" },
      contentPadding = PaddingValues(start = PenLabSpacing.md, end = PenLabSpacing.sm),
    ) {
      Icon(PenLabIcons.SortAscending, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconMedium))
      if (!iconOnly) {
        Spacer(Modifier.width(PenLabSpacing.sm))
        Text("Sort: ${sort.label}", color = scheme.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1)
      }
      Icon(PenLabIcons.ChevronDown, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.padding(start = PenLabSpacing.xs).size(PenLabLayout.iconSmall))
    }
    LibraryMenu(open, onDismiss = { open = false }) {
      for (option in LibrarySort.entries) {
        val chosen = option == sort
        PenLabMenuItem(
          label = option.label,
          subtitle = option.hint,
          onClick = {
            open = false
            onChange(option)
          },
          modifier = Modifier.semantics { selected = chosen },
          trailingContent = {
            if (chosen) Icon(PenLabIcons.CheckBare, contentDescription = "Chosen", tint = scheme.primary, modifier = Modifier.size(PenLabLayout.iconMedium))
          },
        )
      }
    }
  }
}

@Composable
private fun LibraryGrid(
  notebooks: List<NotebookInfo>,
  folders: List<String>,
  current: String,
  subfolders: List<String>,
  here: List<NotebookInfo>,
  darkPage: Boolean,
  sort: LibrarySort,
  folderColors: Map<String, Int>,
  coverFile: (NotebookInfo, Boolean) -> java.io.File,
  onOpen: (NotebookInfo) -> Unit,
  onFolderChange: (String) -> Unit,
  onRename: (NotebookInfo) -> Unit,
  onMove: (NotebookInfo) -> Unit,
  onDelete: (NotebookInfo) -> Unit,
  onExport: (NotebookInfo) -> Unit,
  onShare: (NotebookInfo) -> Unit,
  onTurn: (NotebookInfo) -> Unit,
  onRenameFolder: (String) -> Unit,
  onMoveFolder: (String) -> Unit,
  onColorFolder: (String) -> Unit,
  onDeleteFolder: (String) -> Unit,
  lockedRoots: Set<String> = emptySet(),
  unlockedRoots: Set<String> = emptySet(),
  guardedRoots: Set<String> = emptySet(),
  encryptedRoots: Set<String> = emptySet(),
  recoveryRoots: Set<String> = emptySet(),
  canLockFolder: (String) -> Boolean = { false },
  onLockFolder: (String) -> Unit = {},
  onRemoveFolderLock: (String) -> Unit = {},
  onLockNow: (String) -> Unit = {},
  onToggleEncryption: (String) -> Unit = {},
  onEnterRecoveryCode: (String) -> Unit = {},
  folderMenuPlugins: List<dev.penlab.app.plugins.PluginRegistry.Entry<dev.penlab.plugin.PageAction>> = emptyList(),
  onRunFolderPlugin: (folder: String, entry: dev.penlab.app.plugins.PluginRegistry.Entry<dev.penlab.plugin.PageAction>) -> Unit = { _, _ -> },
) {
  val continueEligible = remember(notebooks, guardedRoots) {
    if (guardedRoots.isEmpty()) notebooks
    else notebooks.filter { nb -> guardedRoots.none { r -> nb.folder == r || nb.folder.startsWith("$r/") } }
  }
  val recent = remember(continueEligible, current) { continueNotebooks(continueEligible, current) }
  // The loose notebooks below skip what Continue already shows (a notebook is listed once).
  val loose = remember(here, recent) { withoutContinue(here, recent) }
  // A term folder opens up into its courses (see courseFolders).
  val shelves = remember(folders, notebooks, current) { if (current.isEmpty()) courseFolders(folders, notebooks) else emptyList() }
  // Section headings only when there is more than one section to tell apart, and never one that
  // repeats the page title (see sectionHeadings).
  val headings = sectionHeadings(recent.isNotEmpty(), subfolders.isNotEmpty(), loose.isNotEmpty(), current)
  val full: GridSpan = { GridItemSpan(maxLineSpan) }
  // A new sort starts at the top. The grid keeps the first visible card in place by its key, so
  // after "Kind" added a heading above that card the heading sat just out of view.
  val grid = rememberLazyGridState()
  var shownSort by remember { mutableStateOf(sort) }
  LaunchedEffect(sort) {
    if (sort != shownSort) {
      shownSort = sort
      grid.scrollToItem(0)
    }
  }

  LazyVerticalGrid(
    state = grid,
    columns = GridCells.Adaptive(minSize = if (LocalCompactLibrary.current) PenLabLayout.cardMinWidthCompact else PenLabLayout.cardMinWidth),
    contentPadding = PaddingValues(start = libraryGutter(), end = libraryGutter(), top = PenLabSpacing.sm, bottom = PenLabSpacing.xxl),
    horizontalArrangement = Arrangement.spacedBy(if (LocalCompactLibrary.current) PenLabSpacing.md else PenLabSpacing.xl),
    verticalArrangement = Arrangement.spacedBy(PenLabSpacing.lg),
  ) {
    // Continue: the notebooks touched last, wherever they are, at the top level.
    if (recent.isNotEmpty()) {
      item(key = "continue", span = full, contentType = "continue") {
        Column {
          if (headings.continueStrip) PenLabSectionHeader(CONTINUE_HEADING, topPadding = PenLabSpacing.xs)
          Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.xl)) {
            for (notebook in recent) {
              NotebookCard(
                notebook, darkPage, coverFile,
                onOpen = { onOpen(notebook) }, onRename = { onRename(notebook) }, onMove = { onMove(notebook) },
                onDelete = { onDelete(notebook) }, onExport = { onExport(notebook) }, onShare = { onShare(notebook) }, onTurn = { onTurn(notebook) },
                modifier = Modifier.width(PenLabLayout.continueCardWidth),
                place = notebook.folder.substringAfterLast("/").ifEmpty { null },
                accent = folderColor(notebook.folder, folderColors),
                uniformAspect = PenLabLayout.canvasAspect,
              )
            }
          }
        }
      }
    }
    if (headings.folders) {
      item(key = "folders-heading", span = full, contentType = "heading") {
        PenLabSectionHeader(if (current.isEmpty()) COURSES_HEADING else FOLDERS_HEADING, topPadding = PenLabSpacing.xs)
      }
    }
    // Course shelves: at the top level each folder is a row of its notebooks, newest first;
    // the folder name (or Open) opens the folder. Inside a folder, its folders are cards.
    if (current.isEmpty()) {
      items(shelves, key = { "shelf:$it" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "shelf" }) { folder ->
        val needsRec = folder in recoveryRoots
        val isLocked = folder in lockedRoots || needsRec
        val isUnlocked = folder in unlockedRoots && !needsRec
        val isEncrypted = folder in encryptedRoots || needsRec
        val lockState = when {
          needsRec -> FolderLockMenuState.NEEDS_RECOVERY
          isLocked -> FolderLockMenuState.LOCKED
          isUnlocked -> FolderLockMenuState.UNLOCKED
          canLockFolder(folder) -> FolderLockMenuState.CAN_LOCK
          else -> FolderLockMenuState.NONE
        }
        val inside = if (isLocked) emptyList() else sortNotebooks(notebooks.filter { it.folder == folder || it.folder.startsWith("$folder/") }, sort)
        val onShelf = withoutContinue(inside, recent)
        CourseShelf(
          name = folder.substringAfterLast("/"),
          parent = folder.substringBeforeLast("/", "").replace("/", " › "),
          count = inside.size,
          color = folderColor(folder, folderColors),
          onOpenFolder = { if (needsRec) onEnterRecoveryCode(folder) else onFolderChange(folder) },
          onRename = { onRenameFolder(folder) },
          onMove = { onMoveFolder(folder) },
          onColor = { onColorFolder(folder) },
          onDelete = { onDeleteFolder(folder) },
          allUnderContinue = onShelf.isEmpty() && inside.isNotEmpty(),
          locked = isLocked,
          unlockedGuard = isUnlocked,
          encrypted = isEncrypted,
          needsRecovery = needsRec,
          lockState = lockState,
          onLockFolder = { onLockFolder(folder) },
          onRemoveLock = { onRemoveFolderLock(folder) },
          onLockNow = { onLockNow(folder) },
          onToggleEncryption = { onToggleEncryption(folder) },
          onEnterRecoveryCode = { onEnterRecoveryCode(folder) },
          folderPlugins = if (needsRec) emptyList() else folderMenuPlugins.map { e ->
            FolderPluginAction(e.capability.label, (e.capability as? dev.penlab.app.plugins.external.HasExternalIcon)?.externalIcon) { onRunFolderPlugin(folder, e) }
          },
        ) {
          for (notebook in onShelf.take(SHELF_LIMIT)) {
            NotebookCard(
              notebook, darkPage, coverFile,
              onOpen = { onOpen(notebook) }, onRename = { onRename(notebook) }, onMove = { onMove(notebook) },
              onDelete = { onDelete(notebook) }, onExport = { onExport(notebook) }, onShare = { onShare(notebook) }, onTurn = { onTurn(notebook) },
              modifier = Modifier.width(PenLabLayout.shelfCardWidth),
              place = notebook.folder.removePrefix(folder).removePrefix("/").substringAfterLast("/").ifEmpty { null },
            )
          }
        }
      }
    } else {
      items(subfolders, key = { "folder:$it" }, contentType = { "folder" }) { folder ->
        val needsRec = folder in recoveryRoots
        val isLocked = folder in lockedRoots || needsRec
        val isUnlocked = folder in unlockedRoots && !needsRec
        val isEncrypted = folder in encryptedRoots || needsRec
        val lockState = when {
          needsRec -> FolderLockMenuState.NEEDS_RECOVERY
          isLocked -> FolderLockMenuState.LOCKED
          isUnlocked -> FolderLockMenuState.UNLOCKED
          canLockFolder(folder) -> FolderLockMenuState.CAN_LOCK
          else -> FolderLockMenuState.NONE
        }
        FolderCard(
          name = folder.substringAfterLast("/"),
          count = if (isLocked) 0 else notebooks.count { it.folder == folder || it.folder.startsWith("$folder/") },
          color = folderColor(folder, folderColors),
          onOpen = { if (needsRec) onEnterRecoveryCode(folder) else onFolderChange(folder) },
          onRename = { onRenameFolder(folder) },
          onMove = { onMoveFolder(folder) },
          onColor = { onColorFolder(folder) },
          onDelete = { onDeleteFolder(folder) },
          locked = isLocked,
          unlockedGuard = isUnlocked,
          encrypted = isEncrypted,
          needsRecovery = needsRec,
          lockState = lockState,
          onLockFolder = { onLockFolder(folder) },
          onRemoveLock = { onRemoveFolderLock(folder) },
          onLockNow = { onLockNow(folder) },
          onToggleEncryption = { onToggleEncryption(folder) },
          onEnterRecoveryCode = { onEnterRecoveryCode(folder) },
          folderPlugins = if (needsRec) emptyList() else folderMenuPlugins.map { e ->
            FolderPluginAction(e.capability.label, (e.capability as? dev.penlab.app.plugins.external.HasExternalIcon)?.externalIcon) { onRunFolderPlugin(folder, e) }
          },
        )
      }
    }
    // Loose notebooks after the folders. Sorted by Kind with several kinds present, each kind gets
    // its own heading (instead of the single "Notebooks" one) so the groups can be told apart.
    val kindGroups = if (sort == LibrarySort.KIND) notebookGroups(loose).takeIf { it.size > 1 } else null
    if (kindGroups == null && headings.notebooks) {
      item(key = "notebooks-heading", span = full, contentType = "heading") {
        PenLabSectionHeader(NOTEBOOKS_HEADING, topPadding = PenLabSpacing.xs)
      }
    }
    for ((group, members) in kindGroups ?: listOf(null to loose)) {
      if (group != null) {
        item(key = "kind-heading:${group.name}", span = full, contentType = "heading") {
          PenLabSectionHeader(group.heading, topPadding = PenLabSpacing.xs)
        }
      }
      items(members, key = { it.id }, contentType = { "notebook" }) { notebook ->
        NotebookCard(
          notebook, darkPage, coverFile,
          onOpen = { onOpen(notebook) }, onRename = { onRename(notebook) }, onMove = { onMove(notebook) },
          onDelete = { onDelete(notebook) }, onExport = { onExport(notebook) }, onShare = { onShare(notebook) }, onTurn = { onTurn(notebook) },
        )
      }
    }
  }
}

private const val SHELF_LIMIT = 12
private typealias GridSpan = androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan

/** Nothing in the library at all: invite a first notebook or a PDF. */
@Composable
internal fun EmptyLibraryState(onNewNotebook: () -> Unit, onImportPdf: () -> Unit) {
  PenLabEmptyState(
    icon = PenLabIcons.FilePlus,
    title = "Your library is empty",
    description = "Start your first notebook or import a PDF exam sheet. Make a folder for each subject to keep them tidy.",
    primaryActionLabel = "New notebook",
    primaryActionIcon = PenLabIcons.FilePlus,
    onPrimaryAction = onNewNotebook,
    secondaryActionLabel = "Import PDF",
    onSecondaryAction = onImportPdf,
  )
}

/** A folder with nothing in it yet. */
@Composable
internal fun EmptyFolderState(folderName: String, onNewNotebook: () -> Unit, onImportPdf: () -> Unit) {
  PenLabEmptyState(
    icon = PenLabIcons.Folder,
    title = "This folder is empty",
    description = "Add a notebook to “$folderName”, or import PDFs straight into it.",
    primaryActionLabel = "New notebook",
    primaryActionIcon = PenLabIcons.FilePlus,
    onPrimaryAction = onNewNotebook,
    secondaryActionLabel = "Import PDF",
    onSecondaryAction = onImportPdf,
  )
}

/** A folder's colour: its own, or the nearest parent's, or none. */
fun folderColor(path: String, colors: Map<String, Int>): Int? {
  var p = path
  while (true) {
    colors[p]?.let { return it }
    if (!p.contains('/')) return null
    p = p.substringBeforeLast('/')
  }
}

/**
 * Pick a folder's colour. Tapping a swatch applies it at once; "No colour" is one more choice in
 * the row, not a button, so it only looks chosen when it is the current state. The current choice
 * has a ring and a check, never fill alone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderColorDialog(name: String, current: Int?, onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val edge = LocalPenLabColors.current.swatchEdge
  val lightCheck = if (LocalPenLabColors.current.isDark) scheme.onSurface else scheme.surface
  val darkCheck = if (LocalPenLabColors.current.isDark) scheme.surface else scheme.onSurface
  PenLabDialog(
    title = "Colour for “$name”",
    onDismiss = onDismiss,
    primaryLabel = "Done",
    onPrimaryClick = onDismiss,
    secondaryLabel = null,
    onSecondaryClick = null,
    subtitle = "Folders inside take this colour unless they have their own.",
  ) {
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.sm), verticalArrangement = Arrangement.spacedBy(PenLabSpacing.sm)) {
      FolderColorSwatch(null, selected = current == null, description = "No colour", edge = edge, checkTint = scheme.onSurface) { onPick(null) }
      for (c in FolderPalette) {
        val swatch = Color(c)
        FolderColorSwatch(
          swatch,
          selected = c == current,
          description = "Colour ${FolderPalette.indexOf(c) + 1}",
          edge = edge,
          checkTint = swatchCheckTint(swatch, lightCheck, darkCheck),
        ) { onPick(c) }
      }
    }
  }
}

/** One round colour choice (48dp target): a ring and a check mark when chosen; [color] null is "No colour" (an empty circle with a cross). */
@Composable
private fun FolderColorSwatch(color: Color?, selected: Boolean, description: String, edge: Color, checkTint: Color, onClick: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Box(
    Modifier.size(PenLabSpacing.touchTarget).clip(CircleShape)
      .then(if (selected) Modifier.border(PenLabLayout.ringSelected, scheme.primary, CircleShape) else Modifier)
      .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
      .semantics { contentDescription = description + if (selected) ", chosen" else "" },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier.size(PenLabLayout.swatchSize).clip(CircleShape).background(color ?: Color.Transparent).border(PenLabLayout.hairline, edge, CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      when {
        selected -> Icon(PenLabIcons.CheckBare, contentDescription = null, tint = checkTint, modifier = Modifier.size(PenLabLayout.iconMedium))
        color == null -> Icon(PenLabIcons.Close, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconMedium))
      }
    }
  }
}

/** One text field. Used for rename and new folder. */
@Composable
private fun TextPromptDialog(
  title: String,
  label: String,
  initial: String,
  confirm: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var value by remember { mutableStateOf(initial) }
  PenLabDialog(
    title = title,
    onDismiss = onDismiss,
    primaryLabel = confirm,
    primaryEnabled = canConfirmNamedInput(value),
    onPrimaryClick = { onConfirm(value.trim()) },
  ) {
    PenLabTextField(value, { value = it }, label)
  }
}

@Composable
internal fun PenLabTextField(
  value: String,
  onChange: (String) -> Unit,
  label: String?,
  minLines: Int = 1,
  placeholder: String? = null,
  contentDescription: String = label ?: placeholder.orEmpty(),
  modifier: Modifier = Modifier.fillMaxWidth(),
) {
  val focus = LocalFocusManager.current
  OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = label?.let { { Text(it) } },
    placeholder = placeholder?.let { { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
    singleLine = minLines == 1,
    minLines = minLines,
    // Done puts the keyboard away instead of leaving it over the rest of the dialog (a
    // several-line field keeps Enter for new lines).
    keyboardOptions = if (minLines == 1) KeyboardOptions(imeAction = ImeAction.Done) else KeyboardOptions.Default,
    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
    shape = PenLabShapes.small,
    colors =
      OutlinedTextFieldDefaults.colors(
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        cursorColor = MaterialTheme.colorScheme.primary,
      ),
    modifier = modifier.semantics { if (contentDescription.isNotEmpty()) this.contentDescription = contentDescription },
  )
}

/**
 * A calm, dismissible note above the notebooks: without "All files access" the notes sit in the
 * app's private storage and vanish if the app is uninstalled. Shown until allowed or dismissed
 * (dismissal lasts for the session; there is no dialog).
 */
@Composable
private fun StorageBanner(onAllow: () -> Unit, onDismiss: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().padding(horizontal = libraryGutter(), vertical = PenLabSpacing.xs)
      .clip(PenLabShapes.medium).background(PenLabComponentTokens.chipIdleBg).padding(start = PenLabSpacing.lg, end = PenLabSpacing.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      "Keep your notes safe: store them in Documents/PenLab so they survive reinstalling the app.",
      Modifier.weight(1f).padding(vertical = PenLabSpacing.md),
      color = scheme.onSurface,
      style = MaterialTheme.typography.bodyMedium,
    )
    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget)) {
      Text("Not now", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
    TextButton(onClick = onAllow, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget)) {
      Text("Allow", color = scheme.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
  }
}
