package dev.penlab.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.penlab.app.demo.DemoHooks
import dev.penlab.app.ink.InkCanvasView
import dev.penlab.app.ink.InkColors
import dev.penlab.app.ink.ViewMemory
import dev.penlab.app.ink.InkStroke
import dev.penlab.app.ink.InkTool
import dev.penlab.app.ink.PageLayout
import dev.penlab.app.ink.notebookStrokes
import dev.penlab.app.ink.PageStore
import dev.penlab.app.ink.PageSnapshot
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.ink.PdfBackground
import dev.penlab.app.notes.LibraryLocation
import dev.penlab.app.notes.LibraryMigration
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.notes.NotebookStore
import dev.penlab.app.notes.TrashedNotebook
import dev.penlab.app.notes.cleanFolder
import dev.penlab.app.notes.IncomingPdf
import dev.penlab.app.notes.syncNotebookMetadata
import dev.penlab.app.notes.turnNotebookInfo
import dev.penlab.app.notes.turnContent
import dev.penlab.app.notes.TurnRecord
import dev.penlab.app.ui.BarHeight
import dev.penlab.app.ui.laserAfterTap
import dev.penlab.app.ui.laserAvailable
import dev.penlab.app.ui.nextLaserOn
import dev.penlab.app.ui.rememberScreenRecording
import dev.penlab.app.ui.withLaserCell
import dev.penlab.app.ui.FileChromePill
import dev.penlab.app.ui.ImportFailure
import dev.penlab.app.ui.importFailureMessage
import dev.penlab.app.ui.FileOptionsPopover
import dev.penlab.app.ui.FileQuickMenuPopover
import dev.penlab.app.ui.MORE_CELL
import dev.penlab.app.ui.MenuAction
import dev.penlab.app.ui.MoreToolsPanel
import dev.penlab.app.ui.MoveToFolderDialog
import dev.penlab.app.ui.PageConfigChromePill
import dev.penlab.app.ui.PageConfigPopover
import dev.penlab.app.ui.PageConfigTab
import dev.penlab.app.ui.ToolbarConfig
import dev.penlab.app.ui.ToolbarItem
import dev.penlab.app.ui.stepZoomIn
import dev.penlab.app.ui.stepZoomOut
import dev.penlab.app.ui.TextBoxDialog
import dev.penlab.app.ink.PageItem
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.result.PickVisualMediaRequest
import dev.penlab.app.ui.IdeaIcon
import dev.penlab.app.ui.RecordLectureButton
import dev.penlab.app.ui.RecordingPill
import dev.penlab.app.ui.RequestDialog
import dev.penlab.app.ui.SearchPanel
import dev.penlab.app.ui.SearchStepper
import dev.penlab.app.ui.FIRST_LAUNCH_DONE_KEY
import dev.penlab.app.ui.FirstLaunchAction
import dev.penlab.app.ui.LOOK_PREFS
import dev.penlab.app.ui.SettingsSheet
import dev.penlab.app.ui.TrashDialog
import dev.penlab.app.ui.restoredMessage
import dev.penlab.app.ui.firstLaunchAction
import dev.penlab.app.ui.resolveCanvasDarkPage
import dev.penlab.app.ui.systemBarsOverDarkSurface
import dev.penlab.app.search.HandwritingIndex
import dev.penlab.app.ui.FULLSCREEN_EXIT_ALPHA
import dev.penlab.app.ui.PRESENT_HINT_MESSAGE
import dev.penlab.app.ui.PRESENT_HINT_MS
import dev.penlab.app.ui.PenLabIcons
import dev.penlab.app.ui.BackAction
import dev.penlab.app.ui.ScreenChrome
import dev.penlab.app.ui.backAction
import dev.penlab.app.ui.A4_PORTRAIT_ASPECT
import dev.penlab.app.ui.thumbnailAspect
import dev.penlab.app.ui.SelectionPluginAction
import dev.penlab.app.ui.components.PenLabChromePill
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.ignorePalm
import dev.penlab.app.ui.placeSelectionBar
import dev.penlab.app.ui.presentPillAlpha
import dev.penlab.app.ui.shouldShowFloatingPastePill
import kotlinx.coroutines.delay
import dev.penlab.app.ui.FullScreenIcon
import androidx.compose.ui.draw.alpha
import dev.penlab.app.ui.FullScreenExitIcon
import dev.penlab.app.ui.CORNER_BUTTON_ALPHA
import dev.penlab.app.ui.CloseIcon
import dev.penlab.app.ui.PenToolsIcon
import dev.penlab.app.ui.PresentIcon
import dev.penlab.app.search.LibrarySearch
import dev.penlab.app.search.SearchGroups
import androidx.core.view.doOnLayout
import android.graphics.RectF
import dev.penlab.app.notes.RequestList
import java.io.File
import dev.penlab.app.plugins.AppExportSource
import dev.penlab.app.plugins.BuiltInPlugins
import dev.penlab.app.plugins.PluginItemMaterialiser
import dev.penlab.app.plugins.PluginRegistry
import dev.penlab.app.plugins.external.ConsentStep
import dev.penlab.app.plugins.external.ExternalMedia
import dev.penlab.app.plugins.external.ExternalPageAction
import dev.penlab.app.plugins.external.ExternalPluginManager
import dev.penlab.app.plugins.external.HasExternalIcon
import dev.penlab.app.plugins.external.MediaPlacement
import dev.penlab.app.plugins.host.MediaHost
import dev.penlab.app.plugins.host.MediaPages
import dev.penlab.app.plugins.host.MediaPluginRef
import dev.penlab.app.plugins.host.MediaSession
import dev.penlab.app.plugins.host.MediaSessions
import dev.penlab.app.plugins.host.MediaStartRoute
import dev.penlab.app.plugins.host.HostedPlugin
import dev.penlab.app.plugins.host.PluginStatusHost
import dev.penlab.app.plugins.external.ExternalPlugin
import dev.penlab.app.ui.StatusChip
import dev.penlab.app.plugins.external.ExternalScreen
import dev.penlab.app.plugins.external.PluginConsent
import dev.penlab.app.plugins.external.PrefsConsentStore
import dev.penlab.app.plugins.external.ScreenLaunch
import dev.penlab.app.plugins.external.StagedScreen
import androidx.lifecycle.lifecycleScope
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.plugin.ImportSource
import dev.penlab.plugin.PageAction
import dev.penlab.plugin.PageRef
import android.util.Log
import androidx.compose.runtime.LaunchedEffect
import dev.penlab.app.ui.LibraryScreen
import dev.penlab.app.ink.handwritingLikeStrokes
import dev.penlab.app.ui.PAPER_CELL
import dev.penlab.app.ui.INSTRUMENTS_CELL
import dev.penlab.app.ui.InstrumentsPanel
import dev.penlab.app.ui.PaperPanel
import dev.penlab.app.ui.PasteMenu
import dev.penlab.app.ui.PdfCropDialog
import dev.penlab.app.ui.SelectionActions
import dev.penlab.app.ui.ToolOptionsPanel
import dev.penlab.app.ui.PenRingChoices
import dev.penlab.app.ui.PenRingsMenu
import dev.penlab.app.ui.panelControlsNearBottom
import dev.penlab.app.ui.ToolSettings
import dev.penlab.app.ui.ToolDock
import dev.penlab.app.ui.Motion
import dev.penlab.app.ui.ColorWheel
import dev.penlab.app.ui.DockedToolbar
import dev.penlab.app.ui.DockItem
import dev.penlab.app.ui.ToolDemoState
import dev.penlab.app.ui.ToolDemos
import dev.penlab.app.ui.hoveredCell
import dev.penlab.app.ui.LAYERS_CELL
import dev.penlab.app.ui.LayersPanel
import dev.penlab.app.ui.RenameDialog
import dev.penlab.app.ui.DockSide
import dev.penlab.app.ui.DockInsets
import dev.penlab.app.ui.RailWidth
import dev.penlab.app.ui.BarHeight
import dev.penlab.app.ui.SELECTION_BAR_GAP_DP
import dev.penlab.app.ui.ResultPreviewControls
import dev.penlab.app.ui.ToolbarMessage
import dev.penlab.app.ui.presentCornerPillMarginsDp
import dev.penlab.app.ui.topChromeHorizontalPaddingDp
import dev.penlab.app.ui.topRowLeftOccupiedDp
import dev.penlab.app.ui.ViewPanel
import dev.penlab.app.ui.ViewSettings
import dev.penlab.app.ui.theme.Accent
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabTheme
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  /** Where the library lives (Documents/PenLab with "All files access", else private); the one source of truth. */
  private val location by lazy { LibraryLocation.forApp(this) }
  private val folderKeyRing by lazy {
    dev.penlab.app.security.FolderKeyRing(
      privateKeysDir = File(filesDir, "folder-keys"),
      sharedKeysDirProvider = { File(location.root, ".keys") },
      masterKey = dev.penlab.app.security.AndroidKeystoreMasterKey(),
    )
  }
  private val libraryCrypto by lazy {
    dev.penlab.app.security.LibraryCrypto(folderKeyRing) { folderGuards }
  }
  private val notebooks by lazy { NotebookStore(location, libraryCrypto) }

  /** The library is still in private storage (no "All files access"): the library shows a banner, unless dismissed. */
  private var needsStorageAccess by mutableStateOf(false)
  private var storageBannerDismissed by mutableStateOf(false)

  /** A move into Documents/PenLab is running, or was tried (and failed) this session: not repeated until the next launch. */
  private var migrating = false

  /**
   * The built-in plugins (PDF import and export, ...). Every call into a plugin goes through this
   * registry, which switches a crashing plugin off and tells the user in the snackbar.
   */
  private val plugins by lazy { PluginRegistry(BuiltInPlugins.all()) { message -> main.post { exportMessage = message } } }

  /**
   * Plugin apps found on the device (docs/plugin-bridge.md): rescanned on resume, when a package changes and
   * when Settings opens, and swapped into [plugins] when switched on.
   */
  private val externalPlugins by lazy { ExternalPluginManager(applicationContext, plugins, PluginConsent(PrefsConsentStore(applicationContext)), io) }

  /** A plugin screen that was started and has not answered yet (one at a time). [notebook] is null for a library `folderMenu` launch. */
  private class PendingScreen(val entry: PluginRegistry.Entry<PageAction>, val screen: ExternalScreen, val notebook: OpenNotebook?, val selectionEmpty: Boolean, val staged: StagedScreen, val selectionBoundsMm: RectF, val sourceStrokes: List<dev.penlab.app.ink.InkStroke> = emptyList())

  /**
   * The plugin screen that is open, if any. While one is open, fingers pan the page even on the selection
   * (InkCanvasView.pluginRunning), as they do while a plugin action runs: a screen such as an AI panel works on the
   * selection, and a big selected drawing would otherwise take the finger and block panning.
   */
  private var pendingScreen: PendingScreen? = null
    set(value) {
      field?.notebook?.canvas?.let { it.pluginRunning = runningWork?.pending?.notebook?.canvas === it }
      field = value
      value?.notebook?.canvas?.pluginRunning = true
    }

  /**
   * A screen's work PenLab waits for in the background (the screen closed with a "working" result, see
   * [dev.penlab.sdk.PenLabBridge.FEATURE_BACKGROUND_WORK]); one at a time. [pending] is the screen's context, kept until the result is placed.
   */
  private class RunningWork(val task: String, val pending: PendingScreen, val pill: dev.penlab.app.ui.BackgroundWork) {
    @Volatile var stopped = false
  }

  private var runningWorkState = mutableStateOf<RunningWork?>(null)

  /** Like [pendingScreen]: while the work runs, fingers on the selection pan the page instead of dragging what the plugin works on. */
  private var runningWork: RunningWork?
    get() = runningWorkState.value
    set(value) {
      // A screen opened meanwhile on the same page keeps it in that state.
      runningWorkState.value?.pending?.notebook?.canvas?.let { it.pluginRunning = pendingScreen?.notebook?.canvas === it }
      runningWorkState.value = value
      value?.pending?.notebook?.canvas?.pluginRunning = true
    }

  private val screenResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result -> onScreenResult(result.resultCode, result.data) }

  /** The plugin's recording start activity ([startMedia]): started for a result only so it can check the caller; nothing to read back. */
  private val mediaStartResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { awaitingOwnResult = false }

  /** Rescans for plugin apps when one is installed, updated or removed while PenLab is on screen (a manifest receiver is blocked since Android 8). */
  private val packageReceiver =
    object : android.content.BroadcastReceiver() {
      override fun onReceive(context: android.content.Context, intent: Intent) = externalPlugins.rescan()
    }

  /** A plugin action is running (one at a time), and the text a finished one wants shown. */
  private var pluginBusy = false
  private var pluginText by mutableStateOf<String?>(null)
  private var runningPluginJob: kotlinx.coroutines.Job? = null
  private var runningPluginCancel: (() -> Unit)? = null
  private var pluginCancelAction by mutableStateOf<(() -> Unit)?>(null)
  private var pdfCropRequest by mutableStateOf<Pair<OpenNotebook, Uri>?>(null)

  // ---- Media (lecture recording plugins, docs/plugin-bridge.md "Media") ----------------------------------------------
  // The state lives in MediaHost.sessions (process-wide: the plugin's calls arrive on binder threads); this is the screen's view of it.

  /** The live recording, for the pill (a new object on every pause, resume, start and stop; Compose state). */
  private var mediaSession by mutableStateOf<MediaSession?>(null)

  // ---- Plugin statuses (the top-bar chips, docs/plugins/bridge.md "Showing an ongoing state") --------------------------
  // The statuses live in PluginStatusHost (process-wide: plugins report on binder threads, even before this screen exists).
  /** Bumped whenever a plugin's status changes, so the chips are read again. */
  private var statusRevision by mutableIntStateOf(0)
  private val statusRedraw = dev.penlab.app.plugins.host.CoalescedSignal({ main.post(it) }) { statusRevision++ }
  /** One redraw per burst of changes; none for a status from a plugin that is not on (it is kept, not shown). */
  private val onStatusChanged: (String?) -> Unit = { pluginId -> if (pluginId == null || plugins.isEnabled(pluginId)) statusRedraw.signal() }

  /** The last playback report whose glow is on the page, and whether it was playing (to follow the ink again on Play). */
  private var shownPlayback: MediaSessions.Playback? = null
  private val mediaPlaybackStale = Runnable { MediaHost.sessions.clearPlayback() }

  /** What the media host asks of the screen: who may call (read on every call). */
  private val mediaHosted by lazy { MediaHost.Installed(hosted = { plugins.mediaPlugins().map { MediaPluginRef(it.plugin.id, it.capability.packageName) } }) }
  private val io = Executors.newSingleThreadExecutor()
  private val main = Handler(Looper.getMainLooper())
  private val saveNow = Runnable { save() }

  /** The library's contents, newest first. Loaded off the main thread. */
  private var library by mutableStateOf<List<NotebookInfo>>(emptyList())

  /** What changed since [library] was read; [newest] asks it. */
  private val latestInfos = dev.penlab.app.notes.LatestInfos()

  /** The notebook as it is now: open, changed a moment ago, or as in [info], which may come from an older [library]. */
  private fun newest(info: NotebookInfo): NotebookInfo = open?.info?.takeIf { it.id == info.id } ?: latestInfos.of(info.id) ?: info

  /** [info] is how its notebook is from now on: known at once, on the disk a moment later. */
  private fun keepInfo(info: NotebookInfo) {
    latestInfos.changed(info)
    io.execute { writeKept(info) }
  }

  /** The same from the file thread, written before it returns. */
  private fun writeInfo(info: NotebookInfo) {
    latestInfos.changed(info)
    writeKept(info)
  }

  private fun writeKept(info: NotebookInfo) {
    if (notebooks.write(info)) latestInfos.written(info)
    // Storage full: the pages are tried again too (PageStore), and pages without their count would be hidden.
    else main.postDelayed({ io.execute { latestInfos.of(info.id)?.takeIf { it in latestInfos.waiting() }?.let(::writeKept) } }, 5_000L)
  }

  /** The first read of the library has finished: before it, an empty [library] only means "not loaded yet". */
  private var libraryLoaded by mutableStateOf(false)

  /** The Welcome sheet was seen (or skipped, or not needed); persisted as `first_launch_done` in the `look` prefs. */
  private var firstLaunchDone by mutableStateOf(false)

  /** Settings > "Welcome guide": show the sheet whatever the first-run rules say. */
  private var welcomeRequested by mutableStateOf(false)

  /** Settings > Storage > Trash: the trash manager is open. [trashItems] is null until the trash has been read. */
  private var trashOpen by mutableStateOf(false)
  private var trashItems by mutableStateOf<List<TrashedNotebook>?>(null)
  private var trashMessage by mutableStateOf<String?>(null)

  private fun markFirstLaunchDone() {
    firstLaunchDone = true
    getSharedPreferences(LOOK_PREFS, MODE_PRIVATE).edit().putBoolean(FIRST_LAUNCH_DONE_KEY, true).apply()
  }

  /**
   * Notebook tabs: the last three notebooks opened, newest first, kept across
   * restarts. The others show as tabs on the top bar; a tap saves this one and opens that one.
   */
  private val tabPrefs by lazy { getSharedPreferences("tabs", MODE_PRIVATE) }
  private var tabs by mutableStateOf<List<String>>(emptyList())
  private var folders by mutableStateOf<List<String>>(emptyList())
  private var folderColors by mutableStateOf<Map<String, Int>>(emptyMap())

  /** The folder the library shows; kept here so closing a notebook returns to its folder. */
  private var libraryFolder by mutableStateOf("")

  // ---- Locked folders (security/FolderGuards.kt, FolderGuardSession.kt) ----
  private val folderGuardStore by lazy {
    dev.penlab.app.security.FolderGuardStore(File(filesDir, "folder-guards.json")) {
      File(File(location.root, ".keys"), "locks.json")
    }
  }
  private var folderGuards by mutableStateOf(dev.penlab.app.security.FolderGuards())
  private val folderGuardSession = dev.penlab.app.security.FolderGuardSession { android.os.SystemClock.elapsedRealtime() }
  private val idleLockCheck = Runnable { enforceIdleLocks() }
  /** True while PenLab is waiting on one of its own system pickers/choosers so `onStop` doesn't lock & close an open notebook. */
  private var awaitingOwnResult = false
  /** Bumped whenever lock/unlock state changes so library visibility recomposes immediately. */
  private var guardRevision by mutableIntStateOf(0)
  /** True when the user tries to lock or unlock a folder on a device without a PIN/biometric screen lock. */
  private var noDeviceLockDialog by mutableStateOf(false)
  private var activeBiometricSignal: android.os.CancellationSignal? = null
  /** Encrypted folders discovered in `.keys/` that need a recovery code on this device. */
  private var pendingRecoveries by mutableStateOf<List<dev.penlab.app.security.PendingRecovery>>(emptyList())
  /** Folder awaiting user confirmation before creating an encryption key. */
  private var confirmEncryptFolder by mutableStateOf<String?>(null)
  /** Newly created encryption key + one-time recovery code that MUST be confirmed before any file is encrypted. */
  private class PendingEncryptionSetup(
    val folder: String,
    val created: dev.penlab.app.security.CreatedFolderKey,
  )
  private var pendingEncryptionSetup by mutableStateOf<PendingEncryptionSetup?>(null)
  /** Locked folder roots currently running an encryption/decryption migration (blocks opening/mutating them). */
  private var migratingRoots by mutableStateOf<Set<String>>(emptySet())
  /** Individual notebook IDs currently migrating across an encryption boundary. */
  private var migratingNotebookIds by mutableStateOf<Set<String>>(emptySet())
  /** Folder for which the user is currently entering a recovery code. */
  private var enterRecoveryFor by mutableStateOf<dev.penlab.app.security.PendingRecovery?>(null)
  private var recoveryBusy by mutableStateOf(false)
  private var recoveryError by mutableStateOf<String?>(null)

  /** The notebook on screen, or null for the library. Setting it also (un)binds the notebook to the media host (lecture recording). */
  private var openState by mutableStateOf<OpenNotebook?>(null)
  private var open: OpenNotebook?
    get() = openState
    set(value) {
      val old = openState
      openState = value
      if (old !== value) onOpenChanged(old, value)
    }

  /** Serializes portrait/landscape turns against concurrent opens and metadata updates (main thread). */
  private val turningIds = HashSet<String>()
  private var openGeneration = 0L
  private var pendingOpenAfterTurnId: String? = null

  /** Projector view: shows only the page on a cabled projector or monitor (see projector/). */
  private val projector by lazy { dev.penlab.app.projector.ProjectorController(this) }

  private lateinit var viewSettings: ViewSettings
  private lateinit var toolbarConfig: ToolbarConfig
  private lateinit var toolDock: ToolDock

  // Tool demos on hover (ui/ToolDemos.kt): fed from the hover and touch hooks below, drawn by the dock.
  private val toolDemos = ToolDemoState { delayMs, block ->
    val r = Runnable(block)
    main.postDelayed(r, delayMs)
    ({ main.removeCallbacks(r) })
  }
  private var demoDownX = 0f
  private var demoDownY = 0f
  private var touchSlop = 0

  // Library-wide search (titles, folders, typed text, handwriting): the words, the matches, and how far catching up has got.
  private val librarySearch by lazy { LibrarySearch(notebooks, resources.displayMetrics.xdpi / 25.4f) }
  private var libraryQuery by mutableStateOf("")
  private var libraryResults by mutableStateOf(SearchGroups.NONE)
  private var libraryResultsQuery by mutableStateOf("")
  private var libraryReading by mutableStateOf<Pair<Int, Int>?>(null)

  private fun searchLibrary() {
    val q = libraryQuery
    val searchableBooks = dev.penlab.app.security.FolderGuardRules.searchableNotebooks(library, folderGuards, folderGuardSession)
    val searchableFolders = dev.penlab.app.security.FolderGuardRules.searchableFolders(folders, folderGuards, folderGuardSession)
    librarySearch.search(q, searchableBooks, searchableFolders) { results ->
      if (libraryQuery == q) {
        libraryResultsQuery = q
        libraryResults = results
      }
    }
  }

  /** The notebook whose finished PDF is waiting for the user to pick where it goes. */
  private var exporting: NotebookInfo? = null

  /**
   * The finished PDF (in the cache) waiting for a destination. The PDF is built first, while
   * PenLab is on screen, and only then is the folder picker opened: a picker in front used to
   * let Android freeze the app mid-export, which left a 0-byte file behind.
   */
  private var exportFile: File? = null

  /** Set to a file name to open the "save as" picker; the composition launches it and clears this. */
  private var saveRequest by mutableStateOf<String?>(null)

  /** The export being written keeps the dark page (light ink on charcoal) instead of white paper. */
  private var exportDark = false

  /** The running list of bugs and ideas (requests.md, readable over USB). */
  private val requests by lazy { RequestList(File(getExternalFilesDir(null), "requests.md")) }

  /** Where the bug/idea form was opened from, or null when it is closed. */
  private var reportingFrom by mutableStateOf<String?>(null)

  // ---- Updates and plugin APKs (update/Updates.kt) ----
  /** What the last update check or download said, shown under "Check for updates". */
  private var updateStatus by mutableStateOf<String?>(null)
  /** A newer release found by the last check, waiting for "Install the update". */
  private var newerRelease by mutableStateOf<dev.penlab.app.update.Updates.Release?>(null)
  private val appVersionName: String by lazy { runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?" }

  /** "PenLab 0.1.2 is available" waiting to be shown as a message with an Install action (null = nothing to say). */
  private var updateNotice by mutableStateOf<String?>(null)
  /** True while an automatic check is on the network, so quick resumes do not start a second one. */
  private var autoCheckRunning = false

  /**
   * The Settings button: checks now and always reports the outcome in the Updates row.
   * [checkForUpdatesQuietly] is the daily automatic version.
   */
  private fun checkForUpdates() {
    updateStatus = "Checking…"
    newerRelease = null
    Thread {
      val result = runCatching { dev.penlab.app.update.Updates.fetchLatest() }
      runOnUiThread {
        val release = result.getOrNull()
        updateStatus = when {
          result.isFailure -> "Couldn't check (no internet?). PenLab $appVersionName"
          release == null -> "No updates published yet. PenLab $appVersionName"
          dev.penlab.app.update.Updates.isNewer(release, appVersionName) -> "${release.tag} is available (you have $appVersionName)".also { newerRelease = release }
          else -> "Up to date: PenLab $appVersionName"
        }
      }
    }.start()
  }

  /**
   * The once-a-day check, run when PenLab comes to the front (so a tablet that sleeps on a desk is
   * still checked). Quiet on purpose: no status text, no error when offline; only a newer release
   * shows anything, as one message with an Install action. The network call runs on its own thread,
   * so writing is never held up. A failed attempt is not counted, so the next resume tries again.
   */
  private fun checkForUpdatesQuietly() {
    if (!viewSettings.autoUpdateCheck || autoCheckRunning) return
    if (!dev.penlab.app.update.Updates.shouldAutoCheck(System.currentTimeMillis(), viewSettings.lastAutoUpdateCheckMs)) return
    autoCheckRunning = true
    Thread {
      val result = runCatching { dev.penlab.app.update.Updates.fetchLatest() }
      runOnUiThread {
        autoCheckRunning = false
        if (result.isFailure) return@runOnUiThread
        viewSettings.lastAutoUpdateCheckMs = System.currentTimeMillis()
        val release = result.getOrNull() ?: return@runOnUiThread
        if (!dev.penlab.app.update.Updates.isNewer(release, appVersionName)) return@runOnUiThread
        // Keep the Updates row in step (it then offers "Install the update"), unless it already knows this one.
        if (newerRelease?.tag != release.tag) {
          newerRelease = release
          updateStatus = "${release.tag} is available (you have $appVersionName)"
        }
        if (dev.penlab.app.update.Updates.shouldAnnounce(release.tag, viewSettings.lastAnnouncedUpdateTag)) {
          viewSettings.lastAnnouncedUpdateTag = release.tag
          updateNotice = "PenLab ${release.version} is available"
        }
      }
    }.start()
  }

  /** The update download running, if any: a second tap on "Install the update" meanwhile does nothing. */
  private val updateDownload = dev.penlab.app.update.Updates.SingleFlight()

  private fun installUpdate() {
    val release = newerRelease ?: return
    if (!updateDownload.tryStart()) return
    updateStatus = "Downloading ${release.tag}…"
    Thread {
      val apk = java.io.File(dev.penlab.app.update.Updates.apkDir(this), "penlab-${release.version}.apk")
      val ok = runCatching {
        // Always download afresh: a file left by an earlier attempt may be a different build of the same
        // version (0.1.3's APK was re-signed on 8 Dec), and Android then refuses it as "package conflicts".
        apk.delete()
        dev.penlab.app.update.Updates.download(release.apkUrl, apk) { p -> runOnUiThread { updateStatus = "Downloading ${release.tag}… ${(p * 100).toInt()}%" } }
      }.isSuccess && apk.isFile
      runOnUiThread {
        // Let go only here, after the APK is handed over: a tap in between would delete it for a new download.
        updateDownload.finish()
        if (!ok) {
          updateStatus = "Download failed. Try again."
          return@runOnUiThread
        }
        save() // the installer stops PenLab: keep the open page first
        updateStatus =
          if (dev.penlab.app.update.Updates.install(this, apk)) "Installing ${release.tag}…"
          else "Allow “Install unknown apps” for PenLab, then come back: the install continues.".also { apkAwaitingPermission = apk }
      }
    }.start()
  }

  /** An APK whose install is waiting for "Install unknown apps" to be allowed (continued in onResume). */
  private var apkAwaitingPermission: java.io.File? = null

  /** "Install a plugin from a file": the picked .apk is copied to cache/apks and handed to Android's installer. */
  private val pluginApkPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    awaitingOwnResult = false
    if (uri == null) return@registerForActivityResult
    io.execute {
      val apk = java.io.File(dev.penlab.app.update.Updates.apkDir(this), "plugin.apk")
      val copied = runCatching { contentResolver.openInputStream(uri)!!.use { input -> apk.outputStream().use { input.copyTo(it) } } }.isSuccess
      runOnUiThread {
        if (!copied) {
          android.widget.Toast.makeText(this, "Couldn't read that file.", android.widget.Toast.LENGTH_SHORT).show()
        } else if (!dev.penlab.app.update.Updates.install(this, apk)) {
          apkAwaitingPermission = apk
          android.widget.Toast.makeText(this, "Allow “Install unknown apps” for PenLab, then come back: the install continues.", android.widget.Toast.LENGTH_LONG).show()
        }
      }
    }
  }

  /**
   * "Get plugins" (plugins/catalog): the catalog list and the install running from it. Android's screens it
   * needs (install prompt, "Install unknown apps", a plugin's own screen) open through launchForOwnResult, so
   * locked folders do not lock while the user is there. A plugin whose certificate is not the one the catalog
   * lists is kept off; for the others Settings asks PenLab's usual one-time consent (CatalogController).
   */
  private val catalog by lazy {
    dev.penlab.app.plugins.catalog.CatalogController(
      this,
      launch = { intent ->
        runCatching { launchForOwnResult { startActivity(intent) } }.onFailure { Log.w("PluginCatalog", "Could not open $intent", it) }
      },
      onInstalled = { pkg, signerOk, _ ->
        if (!signerOk) externalPlugins.holdOff(pkg)
        externalPlugins.rescan()
      },
    )
  }

  /** Shown when an export finishes or fails. */
  private var exportMessage by mutableStateOf<String?>(null)

  /**
   * An open notebook: its own canvas (a fresh one per notebook, so nothing carries over) and
   * where it saves. [pages] is null for the stress test, which must never touch real notes.
   */
  private class OpenNotebook(
    initialInfo: NotebookInfo,
    val canvas: InkCanvasView,
    val pages: PageStore?,
    val pdf: PdfBackground? = null,
    val search: HandwritingIndex? = null,
  ) {
    /** Observable metadata so live rename/move/page updates reflect immediately in top chrome. */
    var info by mutableStateOf(initialInfo)

    /** False until the saved strokes are on the canvas; saving before that would overwrite them. */
    var loaded = false

    /** Something was written, erased or changed since the last save. */
    var dirty = false

    /** Where the page was panned and zoomed to at the last save (or at opening). */
    var savedView: FloatArray? = null

    /** Edited since it was opened: its library cover is redrawn on closing. */
    var editedThisVisit = false
  }

  private val canvas: InkCanvasView?
    get() = open?.canvas

  // Remembers the first time a pen is used (it turns "Draw with finger" off by default).
  override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
    if (::viewSettings.isInitialized) viewSettings.noteMotionEvent(ev)
    if (toolDemos.enabled && toolDemoTouch(ev)) return true
    return super.dispatchTouchEvent(ev)
  }

  override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
    if (::viewSettings.isInitialized) viewSettings.noteMotionEvent(ev) // pen hover arrives here
    if (toolDemos.enabled && ev.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
      when (ev.actionMasked) {
        MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> toolDemos.hover(demoCellAt(ev.x, ev.y))
        MotionEvent.ACTION_HOVER_EXIT -> toolDemos.penLeft()
      }
    }
    return super.dispatchGenericMotionEvent(ev)
  }

  /** The toolbar cell under a window point, for the tool demos (none while the corner wheel is folded). */
  private fun demoCellAt(x: Float, y: Float): Int? {
    if (!::toolDock.isInitialized) return null
    val dock = toolDock
    if (dock.dragging || (dock.side.isCorner && !dock.wheelOpen)) return null
    return hoveredCell(x, y, dock.cellCenters, dock.cellReachPx)
  }

  /**
   * Tool demos and touch: any touch closes the card; a finger held on a tool opens it. True when
   * [ev] (the lift that ends such a long press) was replaced by a cancel, so the tool is not picked.
   */
  private fun toolDemoTouch(ev: MotionEvent): Boolean {
    when (ev.actionMasked) {
      MotionEvent.ACTION_DOWN ->
        if (ev.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER) {
          demoDownX = ev.x
          demoDownY = ev.y
          toolDemos.fingerDown(demoCellAt(ev.x, ev.y))
        } else {
          toolDemos.dismiss()
        }
      MotionEvent.ACTION_MOVE ->
        if (toolDemos.fingerHolding) {
          val far = kotlin.math.hypot(ev.x - demoDownX, ev.y - demoDownY) > touchSlop
          toolDemos.fingerMoved(demoCellAt(ev.x, ev.y), far)
        }
      MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> toolDemos.dismiss()
      MotionEvent.ACTION_UP ->
        if (toolDemos.fingerUp()) {
          val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
          super.dispatchTouchEvent(cancel)
          cancel.recycle()
          return true
        }
    }
    return false
  }

  override fun onUserInteraction() {
    super.onUserInteraction()
    val activeRoot = open?.info?.folder?.let(folderGuards::guardRootOf)
      ?: folderGuards.guardRootOf(libraryFolder)
    if (activeRoot != null && folderGuardSession.isUnlocked(activeRoot)) {
      folderGuardSession.touch(activeRoot)
      scheduleIdleCheck()
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    MediaHost.install(mediaHosted)
    MediaHost.sessions.listener = { main.post(::onMediaChanged) }
    mediaSession = MediaHost.sessions.session
    PluginStatusHost.listener = onStatusChanged
    Accent.load(this)
    // Draw behind the status and navigation bars with icon contrast matching the active UI theme.
    val initialBars =
      if (Accent.isDark) SystemBarStyle.dark(Color.TRANSPARENT)
      else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = initialBars, navigationBarStyle = initialBars)
    requestHighestRefreshRate()
    viewSettings = ViewSettings(this)
    toolbarConfig = ToolbarConfig(this)
    toolDock = ToolDock(this)
    touchSlop = android.view.ViewConfiguration.get(this).scaledTouchSlop
    Motion.load(this)
    firstLaunchDone = getSharedPreferences(LOOK_PREFS, MODE_PRIVATE).getBoolean(FIRST_LAUNCH_DONE_KEY, false)
    folderGuards = folderGuardStore.load()
    tabs = tabPrefs.getString("ids", null)?.split(",")?.filter { it.isNotEmpty() }.orEmpty()
    val toolSettings = ToolSettings(this)
    DemoHooks.attach(this) { canvas } // debug builds only: the tool-demo player (a no-op in release)
    setContent {
      PenLabTheme {
        val isDarkTheme = LocalPenLabColors.current.isDark
        // The icon colour follows what is behind the bars: the app theme in the library, the paper
        // (white for a PDF) while a notebook is open.
        val notebookPaperDark = open?.let { resolveCanvasDarkPage(Accent.pageThemeMode, isPdfNotebook = it.pdf != null) }
        val barsOverDark = systemBarsOverDarkSurface(isDarkTheme, notebookOpen = notebookPaperDark != null, paperIsDark = notebookPaperDark == true)
        DisposableEffect(barsOverDark) {
          val bars =
            if (barsOverDark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
          enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
          onDispose {}
        }
        val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
          awaitingOwnResult = false
          Log.i("Export", "picker returned $uri")
          val info = exporting
          val file = exportFile
          exporting = null
          exportFile = null
          if (uri != null && info != null && file != null) saveExport(info, file, uri) else file?.delete()
        }
        LaunchedEffect(saveRequest) {
          saveRequest?.let {
            Log.i("Export", "opening save picker for $it")
            saveRequest = null
            launchForOwnResult { savePdf.launch(it) }
          }
        }
        var askExport by remember { mutableStateOf<ExportQuestion?>(null) }
        // The page on screen and only that one ([onlyThisPage]) needs no question about pages: it is done once per student.
        val startExport: (NotebookInfo, Boolean, Boolean) -> Unit = { info, share, onlyThisPage ->
          val target = open?.info?.takeIf { it.id == info.id } ?: info
          if (!dev.penlab.app.security.FolderGuardRules.canShareOrExport(target.folder, folderGuards, folderGuardSession)) {
            exportMessage = "Unlock this folder first."
          } else {
            save()
            // PDF notebooks are light on screen and export light; a dark note asks which look to keep.
            val askLook = target.pdfPages.isEmpty() && Accent.isDarkPage
            val current = open?.takeIf { it.info.id == target.id }?.canvas?.takeIf { it.pageLayout != null }?.currentPage
            val pageCount = if (target.kind == NotebookKind.A4) target.pageCount else 1 // an endless canvas has no pages
            val pages = current?.takeIf { onlyThisPage }?.let { listOf(it) }
            if (askLook || (pages == null && pageCount > 1)) askExport = ExportQuestion(target, share, askLook, pages, pageCount, current)
            else buildExport(target, false, share, pages)
          }
        }
        askExport?.let { ask ->
          val info = ask.info
          dev.penlab.app.ui.ExportLookDialog(
            paper = dev.penlab.app.ui.ExportPaper(info.pageStyle, info.pageWidthMm, info.pageHeightMm, info.rulingMm),
            askLook = ask.askLook,
            share = ask.share,
            pageCount = if (ask.pages == null) ask.pageCount else 1,
            currentPage = ask.currentPage,
            pictures = { widthPx -> pagePictures(info, dark = ask.askLook, widthPx) },
            onPick = { dark, pages ->
              askExport = null
              buildExport(info, dark, ask.share, ask.pages ?: pages)
            },
            onDismiss = { askExport = null },
          )
        }
        if (noDeviceLockDialog) {
          PenLabDialog(
            title = "Screen lock required",
            onDismiss = { noDeviceLockDialog = false },
            primaryLabel = "Open Settings",
            onPrimaryClick = {
              noDeviceLockDialog = false
              runCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { noDeviceLockDialog = false },
          ) {
            androidx.compose.material3.Text(
              text = "Set up a fingerprint or device PIN in Android Settings before locking or unlocking a folder.",
              color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
              style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            )
          }
        }
        confirmEncryptFolder?.let { folder ->
          val name = folder.substringAfterLast('/')
          PenLabDialog(
            title = "Encrypt “$name”?",
            onDismiss = { confirmEncryptFolder = null },
            primaryLabel = "Continue",
            onPrimaryClick = {
              confirmEncryptFolder = null
              prepareFolderEncryption(folder)
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { confirmEncryptFolder = null },
          ) {
            androidx.compose.material3.Text(
              text = "All notebooks, search indexes, and images in “$name” will be encrypted on disk (AES-256-GCM) so a USB copy of Documents/PenLab cannot be read.\n\nNext, you will get a 24-character recovery code. You must save and confirm it before any files are encrypted.",
              color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
              style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            )
          }
        }
        pendingEncryptionSetup?.let { setup ->
          val name = setup.folder.substringAfterLast('/')
          val code = setup.created.recoveryCode
          val expectedLastGroup = code.substringAfterLast('-')
          val clipboard = getSystemService(android.content.ClipboardManager::class.java)
          var savedChecked by remember(setup.created.guardId) { mutableStateOf(false) }
          var lastGroupInput by remember(setup.created.guardId) { mutableStateOf("") }
          val confirmed = savedChecked && lastGroupInput.trim().equals(expectedLastGroup, ignoreCase = true)
          val cancelSetup: () -> Unit = {
            pendingEncryptionSetup = null
            updateSecureFlag()
            io.execute { folderKeyRing.removeKeyIfUnused(setup.created.guardId, location.root) }
          }
          PenLabDialog(
            title = "Save recovery code",
            onDismiss = cancelSetup,
            primaryLabel = "Encrypt folder",
            primaryEnabled = confirmed,
            onPrimaryClick = {
              pendingEncryptionSetup = null
              updateSecureFlag()
              runFolderEncryptionMigration(setup.folder, setup.created)
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = cancelSetup,
          ) {
            androidx.compose.foundation.layout.Column {
              androidx.compose.material3.Text(
                text = "Save this code before encrypting “$name” — it will not be shown again, and no files have been encrypted yet:",
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
              )
              androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(10.dp))
              androidx.compose.material3.Surface(
                color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
              ) {
                androidx.compose.material3.Text(
                  text = code,
                  color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                  style = androidx.compose.material3.MaterialTheme.typography.titleMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                  modifier = androidx.compose.ui.Modifier.padding(12.dp),
                )
              }
              androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(8.dp))
              androidx.compose.material3.OutlinedButton(
                onClick = {
                  clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("PenLab recovery code", code))
                  exportMessage = "Recovery code copied to clipboard"
                },
              ) {
                androidx.compose.material3.Text("Copy code")
              }
              androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(8.dp))
              androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
              ) {
                androidx.compose.material3.Checkbox(
                  checked = savedChecked,
                  onCheckedChange = { savedChecked = it },
                )
                androidx.compose.material3.Text(
                  text = "I have saved this recovery code safely",
                  color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                  style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                )
              }
              androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(6.dp))
              androidx.compose.material3.OutlinedTextField(
                value = lastGroupInput,
                onValueChange = { lastGroupInput = it },
                singleLine = true,
                label = { androidx.compose.material3.Text("Type the last 4 characters to confirm") },
                placeholder = { androidx.compose.material3.Text("XXXX") },
                modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
              )
            }
          }
        }
        enterRecoveryFor?.let { pending ->
          val name = pending.folder.substringAfterLast('/')
          var codeInput by remember(pending.guardId) { mutableStateOf("") }
          PenLabDialog(
            title = "Recover “$name”",
            onDismiss = { if (!recoveryBusy) { enterRecoveryFor = null; recoveryError = null } },
            primaryLabel = if (recoveryBusy) "Verifying…" else "Recover",
            onPrimaryClick = {
              if (!recoveryBusy && codeInput.isNotBlank()) submitRecoveryCode(pending, codeInput)
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { if (!recoveryBusy) { enterRecoveryFor = null; recoveryError = null } },
          ) {
            androidx.compose.foundation.layout.Column {
              androidx.compose.material3.Text(
                text = "Enter the 24-character recovery code for “$name”. Hyphens and spaces are optional.",
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
              )
              androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(10.dp))
              androidx.compose.material3.OutlinedTextField(
                value = codeInput,
                onValueChange = { codeInput = it; recoveryError = null },
                enabled = !recoveryBusy,
                singleLine = true,
                placeholder = { androidx.compose.material3.Text("XXXX-XXXX-XXXX-XXXX-XXXX-XXXX") },
                modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
              )
              recoveryError?.let { err ->
                androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(8.dp))
                androidx.compose.material3.Text(
                  text = err,
                  color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                  style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                )
              }
            }
          }
        }
        pluginText?.let { text ->
          PenLabDialog(
            title = "Plugin result",
            onDismiss = { pluginText = null },
            primaryLabel = "Done",
            onPrimaryClick = { pluginText = null },
            secondaryLabel = null,
            onSecondaryClick = null,
          ) {
            androidx.compose.material3.Text(
              text = text,
              color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
              style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            )
          }
        }
        reportingFrom?.let { where ->
          val existing = remember(where) { requests.read() }
          RequestDialog(
            where = where,
            existing = existing,
            onDismiss = { reportingFrom = null },
            onSave = { kind, text ->
              io.execute { requests.add(kind, where, text) }
              reportingFrom = null
              shareReport(kind, where, text)
            },
          )
        }
        var settingsOpen by remember { mutableStateOf(false) }
        // Settings opened from the More panel's "Get plugins" starts with the catalog open on top of it.
        var catalogAtStart by remember { mutableStateOf(false) }
        if (settingsOpen) {
          SettingsSheet(
            viewSettings = viewSettings,
            toolbarConfig = toolbarConfig,
            toolDock = toolDock,
            storageShared = !needsStorageAccess,
            onAllowStorage = ::requestStorageAccess,
            onDismiss = {
              settingsOpen = false
              catalogAtStart = false
            },
            pluginRows = externalPlugins.rows,
            catalog = catalog,
            openCatalogAtStart = catalogAtStart,
            onPluginsShown = externalPlugins::rescan,
            onPluginEnabled = externalPlugins::setEnabled,
            onPluginConsent = externalPlugins::accept,
            onPluginRetry = externalPlugins::retry,
            onPluginSettings = { pkg -> plugins.plugins.filterIsInstance<ExternalPlugin>().firstOrNull { it.packageName == pkg }?.let { openPluginSettings(it.id) } },
            onInstallPlugin = { launchForOwnResult { pluginApkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) } },
            // A plugin is its own app: Android asks to confirm; the list rescans in onResume.
            onUninstallPlugin = { pkg -> runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:$pkg"))) } },
            appVersion = appVersionName,
            updateStatus = updateStatus,
            onCheckUpdates = ::checkForUpdates,
            onInstallUpdate = if (newerRelease != null) ::installUpdate else null,
            onOpenTrash = { settingsOpen = false; openTrash() },
            // The guide lives on the library screen, so it is only offered there.
            onWelcomeGuide = if (open == null) ({ settingsOpen = false; welcomeRequested = true }) else null,
            onReport = {
              settingsOpen = false
              reportingFrom =
                open?.info?.let { "settings › ${it.title}" }
                  ?: if (libraryFolder.isEmpty()) "library" else "library › $libraryFolder"
            },
          )
        }
        if (trashOpen) {
          TrashDialog(
            items = trashItems,
            message = trashMessage,
            nowMs = System.currentTimeMillis(),
            onRestore = ::restoreFromTrash,
            onDeleteForever = ::deleteFromTrash,
            onEmptyTrash = ::emptyTrash,
            onDismiss = { trashOpen = false },
          )
        }
        val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
          awaitingOwnResult = false
          val notebook = open
          if (uri != null && notebook != null) importImage(uri, notebook)
        }
        val pickPdfFromCanvas = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
          awaitingOwnResult = false
          val notebook = open
          if (uri != null && notebook != null) pdfCropRequest = notebook to uri
        }
        val current = open
        if (current == null) {
          val messages = remember { SnackbarHostState() }
          val scope = rememberCoroutineScope()
          // Exports started from the library menu report here (the notebook screen has its own).
          LaunchedEffect(exportMessage) { showExportMessage(exportMessage, messages) { exportMessage = null } }
          UpdateNoticeEffect(updateNotice, messages, onInstall = ::installUpdate, onShown = { updateNotice = null })
          val pickPdfs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            awaitingOwnResult = false
            importPdfs(uris, libraryFolder) { failures ->
              if (failures.isNotEmpty()) scope.launch { messages.showSnackbar(importFailureMessage(failures)) }
            }
          }
          // While the library is on screen, read any unlocked notebook whose handwriting isn't read yet.
          LaunchedEffect(library, folderGuards, guardRevision) {
            val searchable = dev.penlab.app.security.FolderGuardRules.searchableNotebooks(library, folderGuards, folderGuardSession)
            librarySearch.catchUp(searchable) { done, total ->
              libraryReading = if (total == 0) null else done to total
              if (libraryQuery.isNotBlank()) searchLibrary() // newly read notebooks may match
            }
          }
          val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            awaitingOwnResult = false
            if (tree != null) {
              scope.launch { messages.showSnackbar("Importing the folder… notebooks appear as they are read.") }
              importFolder(tree, libraryFolder) { imported, skipped, failed ->
                val parts = listOfNotNull(
                  "$imported imported",
                  if (skipped > 0) "$skipped already here" else null,
                  if (failed > 0) "$failed couldn't be read" else null,
                )
                scope.launch { messages.showSnackbar("Folder import: " + parts.joinToString(", ")) }
              }
            }
          }
          // Welcome sheet: a genuine first run (library read, no notebooks) or asked for in Settings.
          val welcomeAction = firstLaunchAction(
            done = firstLaunchDone,
            libraryLoaded = libraryLoaded,
            notebookCount = library.size,
            notebookOpen = open != null,
            requested = welcomeRequested,
          )
          // A returning user (notebooks, flag never set) is recorded once so deleting everything later shows no welcome.
          LaunchedEffect(welcomeAction) { if (welcomeAction == FirstLaunchAction.MARK_DONE) markFirstLaunchDone() }
          val visibleNotebooks = remember(library, folderGuards, guardRevision) {
            dev.penlab.app.security.FolderGuardRules.visibleNotebooks(library, folderGuards, folderGuardSession)
          }
          val visibleFolders = remember(folders, folderGuards, guardRevision) {
            dev.penlab.app.security.FolderGuardRules.visibleFolders(folders, folderGuards, folderGuardSession)
          }
          val unlockedRoots = remember(folderGuards, guardRevision) { folderGuardSession.unlockedRoots() }
          val lockedRoots = remember(folderGuards, unlockedRoots) { folderGuards.lockedRoots - unlockedRoots }
          val recoveryRootSet = remember(pendingRecoveries) { pendingRecoveries.mapTo(HashSet()) { it.folder } }
          val folderMenuEntries = remember(externalPlugins.version) { plugins.folderMenuActions() }
          LibraryScreen(
            storageBanner = needsStorageAccess && !storageBannerDismissed,
            onAllowStorage = ::requestStorageAccess,
            onDismissStorageBanner = { storageBannerDismissed = true },
            onImportFolder = { launchForOwnResult { pickFolder.launch(null) } },
            searchQuery = libraryQuery,
            onSearchQuery = {
              libraryQuery = it
              searchLibrary()
            },
            searchResults = libraryResults,
            searchSettled = libraryResultsQuery == libraryQuery,
            searchReading = libraryReading,
            onOpenNote = { match ->
              val spot = match.line.spot
              openNotebook(match.notebook, jumpTo = RectF(spot.left, spot.top, spot.right, spot.bottom))
            },
            notebooks = visibleNotebooks,
            folders = visibleFolders,
            current = libraryFolder,
            onFolderChange = { target -> navigateLibraryFolder(target) },
            darkPage = Accent.isDarkPage,
            messages = messages,
            onOpen = ::openNotebook,
            onCreate = { title, folder, kind, style, landscape ->
              requireUnlocked(folder) { createNotebook(title, folder, kind, style, landscape) }
            },
            onCreateFolder = { path ->
              requireUnlocked(path) { inBackground { notebooks.createFolder(path) } }
            },
            onImportPdf = { launchForOwnResult { pickPdfs.launch(arrayOf(*plugins.importMimeTypes().toTypedArray(), "*/*")) } },
            importFormats = plugins.importers().map { it.capability.label },
            onRenameFolder = { from, to -> renameFolderGuarded(from, to) },
            folderColors = folderColors,
            onFolderColor = { path, color ->
              requireUnlocked(path) { inBackground { notebooks.setFolderColor(path, color) } }
            },
            onDeleteFolder = { path ->
              requireUnlocked(path) {
                // The folder's own colour (not an inherited one), read now: it is dropped with the folder.
                val ownColor = folderColors[path]
                val name = path.substringAfterLast("/")
                inBackground {
                  if (notebooks.deleteFolder(path)) {
                    if (folderGuards.isGuardRoot(path)) {
                      val removedGuardId = folderGuards.encryptionGuardIdFor(path)
                      val next = folderGuards.withRemoved(path)
                      folderGuardStore.save(next)
                      folderGuardSession.lock(path)
                      if (removedGuardId != null) {
                        folderKeyRing.removeKeyIfUnused(removedGuardId, location.root)
                      }
                      main.post {
                        folderGuards = next
                        guardRevision++
                        updateSecureFlag()
                      }
                    }
                    main.post {
                      scope.launch {
                        messages.currentSnackbarData?.dismiss()
                        val result = messages.showSnackbar("Deleted folder “$name”", actionLabel = "Undo", duration = SnackbarDuration.Long)
                        if (result == SnackbarResult.ActionPerformed) inBackground { notebooks.restoreFolder(path, ownColor) }
                      }
                    }
                  } else {
                    main.post {
                      scope.launch { messages.showSnackbar("“$name” isn't empty. Move or delete what's inside first.") }
                    }
                  }
                }
              }
            },
            onRename = { info, title ->
              requireUnlocked(info.folder) { updateInfo(newest(info).copy(title = title.trim().ifEmpty { info.title })) }
            },
            onMove = { info, folder ->
              moveNotebookGuarded(info, folder, reopenIfClosed = false)
            },
            onExport = { startExport(it, false, false) },
            onShare = { startExport(it, true, false) },
            onTurn = ::turnNotebook,
            coverFile = { info, dark -> coverFileFor(info, dark) },
            sort = viewSettings.librarySort,
            onSortChange = viewSettings::setLibrarySort,
            listView = viewSettings.libraryList,
            onListViewChange = viewSettings::setLibraryList,
            onOpenTrash = ::openTrash,
            onOpenSettings = { settingsOpen = true },
            showWelcome = welcomeAction == FirstLaunchAction.SHOW,
            onWelcomeClosed = {
              welcomeRequested = false
              markFirstLaunchDone()
            },
            onDelete = { info ->
              requireUnlocked(info.folder) {
                deleteNotebook(info)
                scope.launch {
                  messages.currentSnackbarData?.dismiss()
                  val result = messages.showSnackbar("Deleted “${info.title}”", actionLabel = "Undo", duration = SnackbarDuration.Long)
                  if (result == SnackbarResult.ActionPerformed) restoreNotebook(info)
                }
              }
            },
            lockedRoots = lockedRoots,
            unlockedRoots = unlockedRoots,
            guardedRoots = folderGuards.lockedRoots + recoveryRootSet,
            encryptedRoots = folderGuards.encryptedGuardIds.keys,
            recoveryRoots = recoveryRootSet,
            canLockFolder = { folderGuards.canLock(it) && it !in recoveryRootSet },
            onLockFolder = ::lockFolder,
            onRemoveFolderLock = ::removeFolderLock,
            onLockNow = { root -> lockFolderNow(root) },
            onToggleEncryption = ::toggleFolderEncryption,
            onEnterRecoveryCode = ::promptRecoveryForFolder,
            folderMenuPlugins = folderMenuEntries,
            onRunFolderPlugin = ::launchFolderScreen,
          )
        } else {
          BackHandler { closeNotebook() }
          val effectiveDarkPage = resolveCanvasDarkPage(Accent.pageThemeMode, isPdfNotebook = current.pdf != null)
          LaunchedEffect(current.canvas, effectiveDarkPage) {
            current.canvas.setDarkPage(effectiveDarkPage)
          }
          // The canvas, not the notebook: the open notebook can be opened again (a plugin's result), with a new canvas. By its id the
          // old one stayed on the screen, and what was written on it was never saved.
          key(current.canvas) {
            val recentNotebooks =
              remember(current.info, tabs, library, folderGuards) {
                val safeLibrary = dev.penlab.app.security.FolderGuardRules.continueAndRecentCandidates(library, folderGuards)
                buildList {
                  add(current.info)
                  val seen = hashSetOf(current.info.id)
                  for (id in tabs) {
                    if (seen.add(id)) safeLibrary.firstOrNull { it.id == id }?.let(::add)
                  }
                  for (info in safeLibrary) {
                    if (size >= MAX_RECENT_FILES) break
                    if (seen.add(info.id)) add(info)
                  }
                }
              }
            NoteScreen(
              canvas = current.canvas,
              darkPage = effectiveDarkPage,
              isPdfNotebook = current.pdf != null,
              notebookInfo = current.info,
              viewSettings = viewSettings,
              toolSettings = toolSettings,
              toolbarConfig = toolbarConfig,
              dock = toolDock,
              recentNotebooks = recentNotebooks,
              folders = folders,
              folderColors = folderColors,
              folderColorFor = { folder -> dev.penlab.app.ui.folderColor(folder, folderColors) },
              onBack = ::closeNotebook,
              onSwitchNotebook = ::switchTo,
              onRenameNotebook = ::renameOpenNotebook,
              onMoveNotebook = ::moveOpenNotebook,
              onTurnNotebook = if (current.info.kind == NotebookKind.A4 && current.info.pdfPages.isEmpty()) ::turnOpenNotebook else null,
              onExport = { startExport(current.info, false, false) },
              onShare = { startExport(current.info, true, false) },
              onSharePage = { startExport(current.info, true, true) },
              onOpenSettings = { settingsOpen = true },
              onGetPlugins = {
                catalogAtStart = true
                settingsOpen = true
              },
              onReport = { where -> reportingFrom = where },
              onInsertImage = { launchForOwnResult { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
              onAddFromPdf = { launchForOwnResult { pickPdfFromCanvas.launch(arrayOf("application/pdf")) } },
              // Reading externalPlugins.version here makes the menus redraw after a rescan swaps plugins.
              pluginActions = { selectionEmpty -> externalPlugins.version.let { plugins.pageActions(selectionEmpty) } },
              moreMenuActions = { externalPlugins.version.let { plugins.moreMenuActions() } },
              topBarActions = { externalPlugins.version.let { plugins.topBarActions() } },
              onPluginAction = ::runPluginAction,
              mediaEntries = { externalPlugins.version.let { plugins.mediaPlugins() } },
              mediaSession = mediaSession,
              backgroundWork = runningWork?.pill,
              onStopBackgroundWork = ::stopBackgroundWork,
              onMediaStart = ::startMedia,
              onMediaControl = ::controlMedia,
              // Reading both counters makes the chips redraw on a status change and when plugins are switched on or off.
              pluginStatuses = statusRevision.let { externalPlugins.version.let { statusChips() } },
              onStatusAction = ::statusAction,
              onStatusOpen = ::openStatusScreen,
              onStatusSettings = ::openPluginSettings,
              exportMessage = exportMessage,
              onExportMessageShown = { exportMessage = null },
              updateNotice = updateNotice,
              onInstallUpdate = ::installUpdate,
              onUpdateNoticeShown = { updateNotice = null },
              onCancelPlugin = pluginCancelAction,
              onPageEdited = ::scheduleSave,
              search = current.search,
              projector = projector,
              toolDemos = toolDemos,
            )
            val cropRequest = pdfCropRequest
            if (cropRequest != null && cropRequest.first === current) {
              PdfCropDialog(
                uri = cropRequest.second,
                pictures = dev.penlab.app.security.NotebookPictures(notebooks.imagesDir(current.info), notebooks.cryptoFor(current.info)),
                darkPage = effectiveDarkPage,
                onPlaced = { fileName, adaptToDarkPaper ->
                  pdfCropRequest = null
                  if (open === current) current.canvas.addImage(fileName, adaptToDarkPaper)
                },
                onDismiss = { pdfCropRequest = null },
              )
            }
          }
        }
      }
    }
    if (!openStressTestIfRequested()) {
      io.execute {
        notebooks.migrateSinglePage()
        refreshLibrary()
      }
      handleIncomingPdf(intent, restored = savedInstanceState != null) // queued after the migration (one io thread)
    }
  }

  override fun onDestroy() {
    // Nobody is left to stamp ink or show the pill: PenLab's side of a recording ends here. (The plugin's recorder goes on, unmarked.)
    MediaHost.sessions.listener = {}
    MediaHost.uninstall(mediaHosted)
    // A new activity (rotation) may already have installed its own listener.
    if (PluginStatusHost.listener === onStatusChanged) PluginStatusHost.listener = null
    MediaHost.sessions.endLocally()
    MediaHost.sessions.clearPlayback()
    main.removeCallbacks(mediaPlaybackStale)
    main.removeCallbacks(mediaAlive)
    cancelIdleCheck()
    cancelRunningPlugin()
    super.onDestroy()
  }

  /** A notebook opened or closed: recordings that start now belong to the new one, and its ink is stamped. */
  private fun onOpenChanged(old: OpenNotebook?, new: OpenNotebook?) {
    updateSecureFlag()
    old?.let { MediaHost.sessions.unbindNotebook(it.info.id) }
    if (new == null) return
    val sessions = MediaHost.sessions
    val id = new.info.id
    sessions.bindNotebook(MediaSessions.NotebookBinding(id, new.info.recordings) { list -> main.post { recordingsChanged(new, list) } })
    // Stamped at pen-up only, from a cached snapshot (see MediaSessions.markFor).
    new.canvas.mediaMarkNow = { took -> sessions.markFor(id, took) }
    new.canvas.onMediaSeek = { index, positionMs -> seekMedia(new, index, positionMs) }
    shownPlayback = null
  }

  /** The notebook's recordings list grew (a plugin started a recording): kept in its info and written to notebook.properties now (index stability). */
  private fun recordingsChanged(notebook: OpenNotebook, list: List<String>) {
    if (notebook.info.recordings == list) return
    notebook.info = notebook.info.copy(recordings = list)
    val info = notebook.info
    keepInfo(info)
  }

  /** Something in [MediaHost.sessions] changed (main thread): refresh the pill, and the glow on the page. */
  private fun onMediaChanged() {
    val sessions = MediaHost.sessions
    mediaSession = sessions.session
    main.removeCallbacks(mediaAlive)
    if (mediaSession != null) main.postDelayed(mediaAlive, MEDIA_ALIVE_MS)
    val playback = sessions.playback
    if (playback === shownPlayback) return
    val previous = shownPlayback
    shownPlayback = playback
    val canvas = open?.canvas
    main.removeCallbacks(mediaPlaybackStale)
    if (playback == null) {
      canvas?.hidePlayback()
      return
    }
    if (playback.playing && previous?.playing != true) canvas?.followPlayback()
    canvas?.showPlayback(playback.recordingIndex, playback.positionMs)
    // The player stopped reporting (closed, or died): the glow goes after a while.
    main.postDelayed(mediaPlaybackStale, MediaSessions.PLAYBACK_STALE_MS)
  }

  /** While a recording is live: is its plugin still there ([MediaSessions.tick])? Otherwise the time would count on over nothing. */
  private val mediaAlive =
    object : Runnable {
      override fun run() {
        val gone = MediaHost.sessions.tick()
        if (gone == null) {
          if (MediaHost.sessions.session != null) main.postDelayed(this, MEDIA_ALIVE_MS)
          return
        }
        val name = plugins.mediaPlugins().firstOrNull { it.plugin.id == gone.pluginId }?.capability?.label ?: "The recorder"
        exportMessage = "“$name” $RECORDER_GONE, so the recording has probably ended. What it recorded until then is kept: open Recordings to save it."
      }
    }

  /**
   * A media plugin to talk to: the one that records right now, else the first that is on. Null when none is on (marked ink is then plain ink).
   */
  private fun mediaPluginFor(): PluginRegistry.Entry<ExternalMedia>? {
    val entries = plugins.mediaPlugins()
    val live = MediaHost.sessions.session?.pluginId
    return entries.firstOrNull { it.plugin.id == live } ?: entries.firstOrNull()
  }

  /**
   * One call into a media plugin ([ExternalMedia.command] or [ExternalMedia.seek]) off the main thread, under the registry's crash
   * isolation. A message from the plugin is shown. If the plugin cannot be reached (or crashed), a live recording of it is ended here
   * so the pill never sticks; [endsSession] says that a failure of this very call must do so too (Stop).
   */
  private fun mediaCall(entry: PluginRegistry.Entry<ExternalMedia>, endsSession: Boolean = false, block: suspend (ExternalMedia) -> String?) {
    val live = MediaHost.sessions.session?.takeIf { it.pluginId == entry.plugin.id }
    lifecycleScope.launch {
      when (val call = plugins.guarded(entry.plugin) { block(entry.capability) }) {
        is PluginRegistry.Call.Ok -> {
          call.value?.let { exportMessage = it }
          // Stop was answered. A plugin that restarted meanwhile knows of no recording and reports no end, so end it here.
          if (endsSession) live?.let { main.postDelayed({ MediaHost.sessions.endLocally(it) }, STOP_REPORT_MS) }
        }
        is PluginRegistry.Call.Failed -> {
          if (MediaHost.sessions.session?.pluginId == entry.plugin.id && (endsSession || call.pluginDisabled)) MediaHost.sessions.endLocally()
          if (!call.pluginDisabled) exportMessage = "“${entry.capability.label}” could not be reached."
        }
      }
    }
  }

  /**
   * "Record lecture". A plugin that declares a `startActivity` gets that activity opened (in front, so Android lets it start its
   * microphone service); any other plugin, and a launch that fails, gets `media:command start` over the binder.
   */
  private fun startMedia(entry: PluginRegistry.Entry<ExternalMedia>) {
    if (MediaHost.sessions.session != null) return // one recording at a time
    val page = mediaPage(dev.penlab.sdk.PenLabBridge.MEDIA_START)
    when (val route = MediaStartRoute.choose(entry.capability.startActivityClass, page)) {
      MediaStartRoute.Binder -> mediaCall(entry) { it.command(dev.penlab.sdk.PenLabBridge.MEDIA_START, page) }
      MediaStartRoute.NoNotebook -> exportMessage = "Open a notebook first, then record."
      is MediaStartRoute.Activity -> {
        val intent = ScreenLaunch.mediaStart(ComponentName(entry.capability.packageName, route.className), entry.capability.decl.id, page!!, dev.penlab.sdk.ScreenTheme(Accent.isDark, Accent.theme.accent.toArgb(), page.darkPage))
        try {
          // For a result (the plugin checks who called it), with no animation: the activity is transparent and closes at once. The answer is not used.
          launchForOwnResult {
            mediaStartResult.launch(intent, androidx.core.app.ActivityOptionsCompat.makeCustomAnimation(this, 0, 0))
          }
        } catch (e: Exception) {
          Log.w("Plugins", "Could not open ${route.className}; starting over the binder", e)
          mediaCall(entry) { it.command(dev.penlab.sdk.PenLabBridge.MEDIA_START, page) }
        }
      }
    }
  }

  /** The `page` a recording control carries: the open notebook (see [MediaPages.forCommand]). Read on the main thread. */
  private fun mediaPage(command: String): dev.penlab.sdk.PageInfo? {
    val notebook = open ?: return null
    val ref = pageRefOf(notebook)
    val darkPage = resolveCanvasDarkPage(Accent.pageThemeMode, isPdfNotebook = notebook.pdf != null)
    val current = dev.penlab.sdk.PageInfo(ref.notebookId, ref.pageIndex, ref.widthMm, ref.heightMm, darkPage)
    return MediaPages.forCommand(command, current, MediaHost.sessions.session?.notebookId)
  }

  private fun controlMedia(command: String) {
    val live = MediaHost.sessions.session ?: return
    val entry = plugins.mediaPlugins().firstOrNull { it.plugin.id == live.pluginId }
    if (entry == null) {
      MediaHost.sessions.endLocally() // the plugin was switched off: nothing can stop it from here
      return
    }
    val page = mediaPage(command)
    mediaCall(entry, endsSession = command == dev.penlab.sdk.PenLabBridge.MEDIA_STOP) { it.command(command, page) }
  }

  /** A finger tapped ink with a mark: with a media plugin on and the recording known, ask the plugin to play from a moment before it. */
  private fun seekMedia(notebook: OpenNotebook, recordingIndex: Int, positionMs: Long): Boolean {
    val ref = notebook.info.recordings.getOrNull(recordingIndex) ?: return false
    val entry = mediaPluginFor() ?: return false
    notebook.canvas.followPlayback()
    MediaHost.sessions.noteSeek(recordingIndex) // the plugin reports this index back while it plays, whatever it makes of the ref
    mediaCall(entry) { it.seek(ref, MediaSessions.seekPosition(positionMs), recordingIndex) }
    return true
  }

  /** The plugin apps that are on: the only ones whose status chips are shown. */
  private fun hostedExternalPlugins(): List<ExternalPlugin> = plugins.plugins.filterIsInstance<ExternalPlugin>()

  /** The chips to draw now: statuses of plugins that are on, with what their time and gear can open. */
  private fun statusChips(): List<StatusChip> {
    val external = hostedExternalPlugins()
    return PluginStatusHost.visible(external.map { HostedPlugin(it.id, it.packageName) }).mapNotNull { shown ->
      val plugin = external.firstOrNull { it.id == shown.pluginId } ?: return@mapNotNull null
      StatusChip(
        pluginId = plugin.id,
        pluginName = plugin.name,
        status = shown.status,
        canOpen = shown.status.open?.let { plugins.screen(plugin.id, it) } != null,
        hasSettings = plugin.settingsScreen?.let { plugins.screen(plugin.id, it) } != null,
      )
    }
  }

  /**
   * A button on a status chip: the plugin's service gets `penlab:status-action` and changes its state (it then sends a new status).
   * Not through the registry's crash isolation on purpose: a slow answer must not switch a recorder off in the middle of a recording,
   * and its notification still controls it. A plugin that died loses its chip by itself (PluginStatusHost watches its process).
   */
  private fun statusAction(pluginId: String, action: String) {
    val plugin = hostedExternalPlugins().firstOrNull { it.id == pluginId } ?: return
    lifecycleScope.launch {
      val message =
        try {
          plugin.statusAction(action)
        } catch (e: kotlinx.coroutines.CancellationException) {
          throw e
        } catch (e: Exception) {
          // Unreachable, too slow, or a malformed answer: say so, and leave the plugin on (see above).
          Log.w("Plugins", "Status action $action of $pluginId failed", e)
          "“${plugin.name}” did not answer."
        }
      message?.let { exportMessage = it }
    }
  }

  /** The chip's time: opens the screen the status names (`open`), with the open notebook like any of the plugin's screens. */
  private fun openStatusScreen(pluginId: String) {
    val screenId = PluginStatusHost.visible(hostedExternalPlugins().map { HostedPlugin(it.id, it.packageName) }).firstOrNull { it.pluginId == pluginId }?.status?.open ?: return
    plugins.screen(pluginId, screenId)?.let(::runPluginAction)
  }

  /**
   * Opens a plugin's settings screen (manifest `settings`): from its row in Settings › Plugins and the gear on its status chip. Always
   * without a notebook (settings are the plugin's, not a page's; Settings is also reached from the library) and without any of the
   * screen's inputs, so opening settings never hands over notebook names or pages. Its answer, if any, places nothing.
   */
  private fun openPluginSettings(pluginId: String) {
    val plugin = hostedExternalPlugins().firstOrNull { it.id == pluginId } ?: return
    val entry = plugin.settingsScreen?.let { plugins.screen(pluginId, it) } ?: return
    val screen = entry.capability as? ExternalScreen ?: return
    if (pluginBusy || pendingScreen != null) return
    pluginBusy = true
    val theme = dev.penlab.sdk.ScreenTheme(Accent.isDark, Accent.theme.accent.toArgb(), Accent.isDarkPage)
    io.execute {
      val staged =
        try {
          ScreenLaunch.stage(applicationContext, screen, PageRef("", -1, 0f, 0f), Accent.isDarkPage, dev.penlab.plugin.Selection.empty(), externalPlugins.ioRoot, theme, dev.penlab.app.plugins.external.ScreenData(title = "", folder = ""))
        } catch (e: Exception) {
          Log.e("Plugins", "Could not prepare ${screen.label}", e)
          main.post {
            pluginBusy = false
            exportMessage = "“${screen.label}” could not be opened."
          }
          return@execute
        }
      main.post {
        pluginBusy = false
        pendingScreen = PendingScreen(entry, screen, null, true, staged, RectF())
        try {
          screenResult.launch(allowTouchesOutside(staged.intent))
        } catch (e: Exception) {
          pendingScreen = null
          staged.session.delete()
          plugins.disable(entry.plugin, e)
        }
      }
    }
  }

  override fun onStart() {
    super.onStart()
    projector.start()
    dev.penlab.app.plugins.host.PageCaptureHost.screenOpen = true
    val filter = android.content.IntentFilter().apply {
      addAction(Intent.ACTION_PACKAGE_ADDED)
      addAction(Intent.ACTION_PACKAGE_REMOVED)
      addAction(Intent.ACTION_PACKAGE_REPLACED)
      addDataScheme("package")
    }
    androidx.core.content.ContextCompat.registerReceiver(this, packageReceiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
  }


  override fun onResume() {
    super.onResume()
    awaitingOwnResult = false
    Motion.refreshSystem(this)
    enforceIdleLocks()
    scheduleIdleCheck()
    updateSecureFlag()
    checkStorage()
    externalPlugins.rescan()
    checkForUpdatesQuietly()
    catalog.onResume()
    // Back from "Install unknown apps": carry on with the APK that was waiting for it.
    val waiting = apkAwaitingPermission
    if (waiting != null && packageManager.canRequestPackageInstalls()) {
      apkAwaitingPermission = null
      if (waiting.exists()) dev.penlab.app.update.Updates.install(this, waiting)
    }
  }

  /**
   * Re-reads "All files access" (it is granted on a Settings page, so this runs on every resume),
   * and when notes can live in Documents/PenLab, moves any private ones there. Not while a
   * notebook is open: its files are already in use at the old place, so this waits for closing.
   */
  private fun checkStorage() {
    if (open != null) return
    if (location.refresh()) io.execute { refreshLibrary(reloadGuards = true) }
    needsStorageAccess = !location.isShared
    if (!location.isShared || migrating) return
    migrating = true
    io.execute {
      if (!LibraryMigration.pending(location.privateLibrary)) {
        LibraryMigration.moveKeys(location.privateLibrary, location.root) // moved before keys were moved too
        main.post { migrating = false }
        return@execute
      }
      val result = LibraryMigration.run(location.privateLibrary, location.root)
      refreshLibrary(reloadGuards = true)
      main.post {
        // After a failure `migrating` stays true: no nagging, the next launch tries again.
        migrating = result.error != null
        val notes = if (result.moved == 1) "1 notebook" else "${result.moved} notebooks"
        val trashed = if (result.trashedMoved == 1) "1 trashed notebook" else "${result.trashedMoved} trashed notebooks"
        exportMessage = when {
          result.error == null && result.moved == 0 && result.trashedMoved > 0 && result.renamed > 0 ->
            "Moved $trashed to Documents/PenLab. ${result.renamed} kept as a separate copy because a different notebook with the same id was already there."
          result.error == null && result.moved == 0 && result.trashedMoved > 0 ->
            "Moved $trashed to Documents/PenLab."
          result.error == null && result.renamed > 0 ->
            "Moved $notes to Documents/PenLab. ${result.renamed} kept as a separate copy because a different notebook with the same id was already there."
          result.error == null -> "Moved $notes to Documents/PenLab."
          result.moved > 0 -> "Moved $notes to Documents/PenLab, then stopped (${result.error}). The rest are untouched in the app's private storage; PenLab will try again next time."
          else -> "Couldn't move your notebooks to Documents/PenLab (${result.error}). They are untouched in the app's private storage; PenLab will try again next time."
        }
      }
    }
  }

  /** Opens the system page where "All files access" is switched on for PenLab. */
  private fun requestStorageAccess() {
    try {
      startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
    } catch (e: ActivityNotFoundException) {
      try {
        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
      } catch (e2: ActivityNotFoundException) {
        exportMessage = "Couldn't open the settings page. Turn on \"All files access\" for PenLab in the system settings."
      }
    }
  }

  private fun refreshLibrary(reloadGuards: Boolean = false) {
    val reloadedGuards = if (reloadGuards) folderGuardStore.load() else null
    val recoveries = folderKeyRing.discoverPendingRecoveries()
    val onDisk = latestInfos.onDisk()
    val list = notebooks.list()
    val folderList = (notebooks.folders() + recoveries.map { it.folder }).distinct().sorted()
    val colors = notebooks.folderColors()
    main.post {
      if (reloadedGuards != null && reloadedGuards != folderGuards) {
        folderGuards = reloadedGuards
        guardRevision++
        updateSecureFlag()
        enforceIdleLocks()
      }
      pendingRecoveries = recoveries
      library = latestInfos.over(list, onDisk)
      libraryLoaded = true
      folders = folderList
      folderColors = colors
      backfillCovers()
    }
  }

  /** Runs [work] on the file thread, then refreshes the library. */
  private fun inBackground(work: () -> Unit) {
    io.execute {
      work()
      refreshLibrary()
    }
  }

  private fun createNotebook(title: String, folder: String, kind: NotebookKind, style: PageStyle, landscape: Boolean = false) {
    io.execute {
      val made = notebooks.create(title, folder, kind, style)
      // Landscape: the same A4 sheet turned sideways.
      val info = if (landscape) made.copy(pageWidthMm = 297f, pageHeightMm = 210f) else made
      if (info != made) writeInfo(info)
      refreshLibrary()
      main.post { openNotebook(info) }
    }
  }

  /**
   * Makes a notebook from each picked file (a PDF, or whatever an importer plugin reads), named
   * after the file, in [folder]. [onDone] gets the files that could not be read.
   */
  private fun importPdfs(uris: List<Uri>, folder: String, onDone: (failed: List<ImportFailure>) -> Unit) {
    if (uris.isEmpty()) return
    io.execute {
      val failed = ArrayList<ImportFailure>()
      for (uri in uris) {
        val name = displayName(uri) ?: "Imported"
        val tried = ArrayList<String>()
        if (importFile(uri, name, folder, tried) == null) failed += ImportFailure(name, tried)
      }
      refreshLibrary()
      main.post { onDone(failed) }
    }
  }

  /** Marks an intent whose PDF has been taken, so the same intent is never imported twice. */
  private val handledExtra = "dev.penlab.app.PDF_HANDLED"

  /**
   * "Open with PenLab" / "Share to PenLab" for a PDF (Files, WhatsApp, Drive): imports it into a
   * new notebook, through the same importer plugins as the library's Import, and opens it.
   * The intent is consumed first (marked, and stripped of its file), so a second delivery of the
   * same intent (the tablet turning, the app restored) does nothing. [restored] is true when the
   * activity is being recreated: its intent was already dealt with.
   */
  private fun handleIncomingPdf(incoming: Intent?, restored: Boolean = false) {
    incoming ?: return
    val stream = if (incoming.action == Intent.ACTION_SEND) androidx.core.content.IntentCompat.getParcelableExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java) else null
    val uri = IncomingPdf.pick(
      incoming.action,
      incoming.type,
      incoming.data,
      stream,
      handled = restored || incoming.getBooleanExtra(handledExtra, false),
      fromHistory = incoming.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0,
    ) ?: return
    if (uri.scheme != "content" && uri.scheme != "file") return
    // Consume it before doing anything slow.
    incoming.putExtra(handledExtra, true)
    incoming.data = null
    incoming.removeExtra(Intent.EXTRA_STREAM)
    // Keep read access only when the sender offered it as persistable (some file pickers do);
    // otherwise the import below reads the file right now, while the temporary grant is valid.
    if (incoming.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0) {
      try {
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      } catch (e: SecurityException) {
        Log.i("Import", "No persistable access to $uri; reading it now instead")
      } catch (e: IllegalArgumentException) {
        Log.i("Import", "Not a persistable uri: $uri")
      }
    }
    val folder = libraryFolder
    io.execute {
      val name = IncomingPdf.fileName(displayName(uri))
      val tried = ArrayList<String>()
      val info = importFile(uri, name, folder, tried)
      if (info == null) {
        main.post { exportMessage = importFailureMessage(listOf(ImportFailure(name, tried))) }
      } else {
        refreshLibrary()
        main.post { openNotebook(info) }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIncomingPdf(intent)
  }

  /**
   * Imports one file into [folder] (on the io thread) with the importer for its type (a PDF, or a
   * plugin's format). If no importer claims the file's type, the built-in importers get a try.
   * Null if it couldn't be read; [tried] then holds the labels of the importers that were asked.
   * The library cover is drawn here, before the library lists the notebook, so its card is never blank.
   */
  private fun importFile(uri: Uri, fileName: String, folder: String, tried: MutableList<String> = ArrayList()): NotebookInfo? {
    val name = notebookTitle(fileName)
    return try {
      val mime = mimeOf(fileName, contentResolver.getType(uri))
      // By type or extension; a file nobody claims is tried with the built-in importers only (never sent to a plugin app).
      val candidates = plugins.importersFor(mime, fileName).ifEmpty { plugins.builtInImporters() }
      for (entry in candidates) {
        tried += entry.capability.label
        val work = File(cacheDir, "imports/${java.util.UUID.randomUUID()}").apply { mkdirs() }
        try {
          val source = ImportSource(fileName, mime, { contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException(fileName) }, work, name)
          val imported = (plugins.guardedBlocking(entry.plugin) { entry.capability.import(source) } as? PluginRegistry.Call.Ok)?.value ?: continue
          return notebooks.createFromImport(imported, folder)?.also { writeCover(it) }
        } finally {
          work.deleteRecursively()
        }
      }
      null
    } catch (e: Exception) {
      Log.e("Import", "Could not import $fileName", e)
      null
    } catch (e: OutOfMemoryError) {
      Log.e("Import", "$fileName is too large for an encrypted folder", e)
      null
    }
  }

  /** A file's MIME type: from its name's extension (as before, a ".pdf" is a PDF), else what the provider reported. */
  private fun mimeOf(fileName: String, reported: String?): String =
    android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
      ?: reported
      ?: "application/octet-stream"

  /**
   * Imports every PDF in a folder the user picked, and in its subfolders, recreating the folders
   * inside [into].
   * A file whose notebook (same title, same folder) is already in the library is skipped, so
   * importing the same folder again only adds what is new. [onDone] gets (imported, skipped, failed).
   */
  private fun importFolder(tree: Uri, into: String, onDone: (Int, Int, Int) -> Unit) {
    io.execute {
      var imported = 0
      var skipped = 0
      var failed = 0
      val existing = notebooks.list().map { it.folder to it.title }.toHashSet()
      fun walk(documentId: String, folder: String) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        val entries = ArrayList<Triple<String, String, String>>()
        contentResolver.query(children, columns, null, null, null)?.use { c ->
          while (c.moveToNext()) entries += Triple(c.getString(0), c.getString(1), c.getString(2))
        }
        for ((id, name, mime) in entries.sortedBy { it.second.lowercase() }) {
          when {
            mime == DocumentsContract.Document.MIME_TYPE_DIR -> {
              if (name.startsWith("_") || name.startsWith(".")) continue // staging folders, hidden folders
              val sub = if (folder.isEmpty()) name else "$folder/$name"
              notebooks.createFolder(sub)
              walk(id, sub)
            }
            plugins.importersFor(mimeOf(name, mime), name).isNotEmpty() -> {
              if ((folder to notebookTitle(name)) in existing) {
                skipped++
                continue
              }
              val made = importFile(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, folder)
              if (made == null) failed++ else imported++
              if (imported % 5 == 0) refreshLibrary() // show progress as notebooks appear
            }
          }
        }
      }
      val rootId = DocumentsContract.getTreeDocumentId(tree)
      val rootName = contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, rootId), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
      // Picking a folder imports what is inside it (with its subfolders) into [into].
      walk(rootId, into)
      Log.i("Import", "Folder ${rootName ?: tree}: $imported imported, $skipped skipped, $failed failed")
      refreshLibrary()
      main.post { onDone(imported, skipped, failed) }
    }
  }

  /** "Lecture 1.pdf" -> "Lecture 1". */
  private fun notebookTitle(fileName: String): String =
    fileName.substringBeforeLast('.').trim().ifBlank { "Imported" }

  private fun displayName(uri: Uri): String? =
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) cursor.getString(0) else null
    }

  private fun updateInfo(info: NotebookInfo) {
    keepInfo(info)
    io.execute { refreshLibrary() }
  }

  private fun deleteNotebook(info: NotebookInfo) {
    if (pendingOpenAfterTurnId == info.id) pendingOpenAfterTurnId = null
    io.execute {
      notebooks.delete(info)
      refreshLibrary()
    }
  }

  private fun restoreNotebook(info: NotebookInfo) {
    io.execute {
      notebooks.restore(info)
      refreshLibrary()
    }
  }

  // ---- Trash manager (Settings > Storage > Trash). All file work on the io thread; results posted back. ----

  private fun openTrash() {
    trashMessage = null
    trashItems = null // "Reading the trash…" until the list arrives
    trashOpen = true
    io.execute {
      val items = visibleTrash()
      main.post { trashItems = items }
    }
  }

  /** What the trash shows: nothing from a folder that is locked now. */
  private fun visibleTrash() = dev.penlab.app.security.FolderGuardRules.visibleTrashed(notebooks.trashed(), folderGuards, folderGuardSession)

  /** Puts a trashed notebook back (its own folder if it still exists, else the top level) and says where it went. */
  private fun restoreFromTrash(item: TrashedNotebook) {
    if (!takeOffTrashList(item)) return
    io.execute {
      val result = notebooks.restoreFromTrash(item.info.id)
      refreshLibrary()
      val items = visibleTrash()
      main.post {
        trashItems = items
        trashMessage =
          if (result != null) restoredMessage(result.info.title, result.info.folder, result.folderWasMissing)
          else "Couldn’t restore “${item.info.title}”."
      }
    }
  }

  /**
   * Removes the row at once (main thread), so a second tap on the same row cannot queue a second
   * restore or delete (which would fail and overwrite the success message). False if it was already gone.
   */
  private fun takeOffTrashList(item: TrashedNotebook): Boolean {
    val list = trashItems ?: return false
    if (list.none { it.info.id == item.info.id }) return false
    trashItems = list.filter { it.info.id != item.info.id }
    return true
  }

  private fun deleteFromTrash(item: TrashedNotebook) {
    if (!takeOffTrashList(item)) return
    io.execute {
      val ok = notebooks.deleteForever(item.info.id)
      dev.penlab.app.ui.Covers.forget(item.info.id)
      val items = visibleTrash()
      main.post {
        trashItems = items
        trashMessage = if (ok) "Deleted “${item.info.title}” for good." else "Couldn’t delete “${item.info.title}”."
      }
    }
  }

  private fun emptyTrash() {
    val ids = trashItems.orEmpty().map { it.info.id }
    io.execute {
      // What a locked folder keeps to itself was not in the question, so it is not deleted either.
      val hidden = notebooks.trashed().mapTo(HashSet()) { it.info.id } - visibleTrash().mapTo(HashSet()) { it.info.id }
      notebooks.emptyTrash(keep = hidden)
      ids.forEach(dev.penlab.app.ui.Covers::forget)
      val items = visibleTrash()
      main.post {
        trashItems = items
        trashMessage = when {
          items.isNotEmpty() -> "Some notebooks couldn’t be removed."
          hidden.isNotEmpty() -> "Empty, except for what is in locked folders."
          else -> "The trash is empty."
        }
      }
    }
  }

  /**
   * Writes [info] as a PDF to [uri] (a file the user chose, e.g. in Google Drive). Uses the open
   * canvas's strokes if it is this notebook, otherwise loads them from disk first.
   */
  /**
   * Step 1 of an export or share: builds the PDF into a cache file while PenLab is on screen.
   * Step 2 (afterwards) is the "save as" picker, or the share sheet when [share] is true.
   */
  private fun buildExport(info: NotebookInfo, dark: Boolean, share: Boolean, pages: List<Int>?) {
    if (!dev.penlab.app.security.FolderGuardRules.canShareOrExport(info.folder, folderGuards, folderGuardSession)) {
      exportMessage = "Unlock this folder first."
      return
    }
    val title = dev.penlab.app.export.exportTitle(info.title, pages)
    Log.i("Export", "build: $title share=$share dark=$dark")
    exportMessage = "Preparing “$title” as PDF… stay in PenLab until it's ready"
    val dir = File(cacheDir, "exports").apply { mkdirs() }
    // Pages sent one after the other: an app may still be reading the one before, so only older files go.
    val old = System.currentTimeMillis() - EXPORT_KEEP_MS
    dir.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
    val file = File(dir, title.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Notebook" } + ".pdf")
    renderPdf(info, file, dark, pages) { ok ->
      Log.i("Export", "built ok=$ok size=${file.length()} share=$share")
      if (!ok) {
        file.delete()
        exportMessage = "Export failed"
      } else if (share) {
        exportMessage = null // takes "Preparing…" down
        sharePdf(info, file, title)
      } else {
        exportMessage = null // takes "Preparing…" down
        exporting = info
        exportFile = file
        saveRequest = "$title.pdf"
      }
    }
  }

  /** Draws the notebook into [file] on the worker thread; [done] runs on the main thread. */
  private fun renderPdf(info: NotebookInfo, file: File, dark: Boolean, pages: List<Int>? = null, done: (Boolean) -> Unit) {
    val write: (List<InkStroke>, PageStyle, List<PageItem>) -> Unit = { strokes, style, items ->
      io.execute {
        val ok =
          try {
            val exporter = plugins.exporter("application/pdf")
            val unitsPerMm = if (info.kind == NotebookKind.A4) PageLayout.UNITS_PER_MM else resources.displayMetrics.xdpi / 25.4f
            val nbCrypto = notebooks.cryptoFor(info)
            val rawPdf = notebooks.pdfFile(info)
            val (readablePdf, tempPdf) = if (rawPdf.exists()) libraryCrypto.prepareReadablePdf(info.id, rawPdf, File(cacheDir, "dec-pdf")) else (rawPdf to false)
            try {
              val source = AppExportSource(info, strokes, items, style, readablePdf, notebooks.imagesDir(info), dark, unitsPerMm, nbCrypto, pages)
              val written =
                exporter != null &&
                  file.outputStream().use { out -> plugins.guardedBlocking(exporter.plugin) { exporter.capability.export(source, out) } } is PluginRegistry.Call.Ok
              written && file.length() > 0
            } finally {
              if (tempPdf) readablePdf.delete()
            }
          } catch (e: Throwable) {
            Log.e("Export", "PDF export failed", e)
            false
          }
        main.post { done(ok) }
      }
    }
    withExportContent(info, failed = { done(false) }, write)
  }

  /** Small pictures of [info]'s pages, open or not, for choosing which to share. */
  private fun pagePictures(info: NotebookInfo, dark: Boolean, widthPx: Int): dev.penlab.app.export.PagePictures {
    val pictures = dev.penlab.app.export.PagePictures(info, dark, widthPx)
    withExportContent(info) { strokes, style, items ->
      io.execute {
        val painter = dev.penlab.app.ink.ItemPainter(notebooks.imagesDir(info), notebooks.cryptoFor(info))
        val raw = notebooks.pdfFile(info)
        val (pdf, copy) =
          try {
            if (raw.exists()) libraryCrypto.prepareReadablePdf(info.id, raw, File(cacheDir, "dec-pdf")) else (null to false)
          } catch (e: Exception) {
            Log.w("Export", "no PDF for the page pictures", e)
            null to false
          }
        pictures.show(dev.penlab.app.export.PageContent(strokes, items, style, pdf, copy, painter))
      }
    }
    return pictures
  }

  /** See [dev.penlab.app.security.NotebookCrypto.encryptLeftovers]; nothing to do in a folder that is not encrypted. */
  private fun encryptLeftovers(info: NotebookInfo) {
    val crypto = notebooks.cryptoFor(info)?.takeIf { it.encrypts } ?: return
    io.execute {
      if (isMigratingFolder(info.folder) || info.id in migratingNotebookIds) return@execute
      val done = crypto.encryptLeftovers(notebooks.notebookDir(info)) ?: return@execute
      if (done.filesMigrated > 0 || !done.ok) Log.i("Crypto", "encrypted ${done.filesMigrated} files left readable, error=${done.error}")
    }
  }

  /** What an export of [info] draws: as on screen when it is open, else as saved. Hidden layers stay out, like out of sight. */
  private fun withExportContent(info: NotebookInfo, failed: () -> Unit = {}, write: (List<InkStroke>, PageStyle, List<PageItem>) -> Unit) {
    val openNow = open?.takeIf { it.info.id == info.id && it.loaded }
    if (openNow != null) {
      val snapshot = openNow.canvas.snapshot()
      val hidden = openNow.canvas.layers.hidden
      write(snapshot.strokes.filter { it.layer !in hidden }, snapshot.pageStyle, snapshot.items)
    } else {
      val store = notebooks.pageStore(info)
      store.onUnreadable = { failed() } // never an empty PDF in place of notes that could not be read
      store.onDecryptionFailed = { failed() }
      store.load { page -> write(page?.strokes.orEmpty().filter { it.layer !in info.hiddenLayers }, page?.pageStyle ?: info.pageStyle, page?.items.orEmpty()) }
    }
  }

  private fun cancelRunningPlugin() {
    val job = runningPluginJob
    val cancelIpc = runningPluginCancel
    runningPluginJob = null
    runningPluginCancel = null
    pluginCancelAction = null
    job?.cancel()
    if (cancelIpc != null) io.execute { cancelIpc() }
  }

  /**
   * Runs a plugin's page action on the open notebook: gives it the selection (read here, on the
   * main thread), shows "Running..." while it works off the main thread, then places its items or
   * shows its text or message. One action at a time. A crash is reported by the registry. A plugin
   * app's *screen* is not run but opened for a result ([launchScreen]).
   */
  private fun runPluginAction(entry: PluginRegistry.Entry<PageAction>) {
    val notebook = open ?: return
    if (pluginBusy || pendingScreen != null) return
    pluginBusy = true
    val canvas = notebook.canvas
    val selection = canvas.pluginSelection()
    // The handwriting the result is made from, kept by identity: the selection may change while the plugin works.
    val sourceStrokes = canvas.selectedStrokes()
    val page = pageRefOf(notebook)
    val label = entry.capability.label
    val screen = entry.capability as? ExternalScreen
    if (screen != null) {
      launchScreen(entry, screen, notebook, selection, sourceStrokes, page)
      return
    }
    exportMessage = "Running “$label”…"
    // Fingers pan the page while the plugin works, even on the selection (see InkCanvasView.pluginRunning).
    canvas.pluginRunning = true
    val sourceBoundsMm = RectF(selection.boundsMm)
    runningPluginCancel = { (entry.capability as? ExternalPageAction)?.cancel() }
    pluginCancelAction = ::cancelRunningPlugin
    runningPluginJob =
      lifecycleScope.launch {
        try {
          val outcome = plugins.runAction(entry, selection, page)
          handleOutcome(outcome, notebook, selection.isEmpty, label, sourceBoundsMm, sourceStrokes)
        } catch (_: kotlinx.coroutines.CancellationException) {
          exportMessage = "Cancelled “$label”."
        } finally {
          pluginBusy = false
          canvas.pluginRunning = false
          runningPluginJob = null
          runningPluginCancel = null
          pluginCancelAction = null
        }
      }
  }

  /** The notebook's current page as plugins are told about it (size in mm; an endless canvas uses the screen's). Main thread. */
  private fun pageRefOf(notebook: OpenNotebook): PageRef {
    val info = notebook.info
    val canvas = notebook.canvas
    val mmWide = if (info.kind == NotebookKind.A4) info.pageWidthMm else canvas.width / (resources.displayMetrics.xdpi / 25.4f)
    val mmHigh = if (info.kind == NotebookKind.A4) info.pageHeightMm else canvas.height / (resources.displayMetrics.xdpi / 25.4f)
    return PageRef(info.id, canvas.currentPage, mmWide, mmHigh)
  }

  /** What to do with the outcome of a plugin action or screen (main thread). */
  private fun handleOutcome(
    outcome: PluginRegistry.ActionOutcome,
    notebook: OpenNotebook?,
    selectionWasEmpty: Boolean,
    label: String,
    selectionBoundsMm: RectF? = null,
    sourceStrokes: List<dev.penlab.app.ink.InkStroke> = emptyList(),
  ) {
    when (outcome) {
      is PluginRegistry.ActionOutcome.Place -> {
        if (notebook == null) {
          exportMessage = null
          return
        }
        // Pictures are written to the notebook's images/ off the main thread, then everything is placed as one undo step.
        val pictures = notebook.canvas.picturesDir
        val nbCrypto = notebooks.cryptoFor(notebook.info)
        io.execute {
          val staged = PluginItemMaterialiser.stage(outcome.items, pictures, nbCrypto)
          main.post {
            exportMessage = null // takes "Running…" down
            if (open === notebook) notebook.canvas.placePluginItems(staged, outcome.strokes, selectionWasEmpty, selectionBoundsMm, sourceStrokes, outcome.replacesSelection)
          }
        }
      }
      is PluginRegistry.ActionOutcome.ShowText -> { exportMessage = null; pluginText = outcome.text }
      is PluginRegistry.ActionOutcome.ShowMessage -> exportMessage = outcome.message
      is PluginRegistry.ActionOutcome.Rename -> {
        exportMessage = null
        if (notebook != null && open === notebook) renameOpenNotebook(outcome.title)
      }
      is PluginRegistry.ActionOutcome.OpenNotebook -> {
        exportMessage = null
        handleOpenNotebookOutcome(outcome)
      }
      PluginRegistry.ActionOutcome.Nothing -> exportMessage = null
      // A crash already told the user (the plugin is switched off); a device failure did not.
      is PluginRegistry.ActionOutcome.Failed -> if (!outcome.pluginDisabled) exportMessage = "“$label” could not finish."
    }
  }

  /**
   * Opens a plugin app's screen for a result. The selection is written to cache/plugin-io off the main
   * thread and shared by URI grant (ScreenLaunch); the answer arrives in [onScreenResult].
   */
  private fun launchScreen(entry: PluginRegistry.Entry<PageAction>, screen: ExternalScreen, notebook: OpenNotebook, selection: dev.penlab.plugin.Selection, sourceStrokes: List<dev.penlab.app.ink.InkStroke>, page: PageRef) {
    val darkPage = resolveCanvasDarkPage(Accent.pageThemeMode, isPdfNotebook = notebook.pdf != null)
    // Read on the main thread: Accent is Compose state.
    val theme = dev.penlab.sdk.ScreenTheme(Accent.isDark, Accent.theme.accent.toArgb(), darkPage)
    // What the screen asked for in its manifest "inputs": the canvas is read here (main thread), the pictures are drawn and written on
    // the worker below. Paper colours, so a plugin reading the page sees dark ink on white whatever the screen theme.
    val canvas = notebook.canvas
    val wantNotebook = dev.penlab.sdk.PenLabBridge.INPUT_NOTEBOOK in screen.inputs
    val written = if (wantNotebook) canvas.pagesForBackground(dev.penlab.sdk.PenLabBridge.MAX_NOTEBOOK_PAGES, dev.penlab.sdk.PenLabBridge.NOTEBOOK_PAGE_WIDTH_PX) else null
    val folderRoot = folderGuards.folderRootFor(notebook.info.folder)
    val folderNotebooksJson =
      if (dev.penlab.sdk.PenLabBridge.INPUT_FOLDER_NOTEBOOKS in screen.inputs) {
        val scoped = dev.penlab.app.security.FolderGuardRules.notebooksForFolderInput(library, folderGuards, folderGuardSession, folderRoot)
        ScreenLaunch.buildFolderNotebooksJson(scoped, folderRoot)
      } else null
    val data =
      dev.penlab.app.plugins.external.ScreenData(
        title = notebook.info.title,
        folder = notebook.info.folder,
        pageImage = if (dev.penlab.sdk.PenLabBridge.INPUT_PAGE in screen.inputs) canvas.pagePicture(widthPx = dev.penlab.sdk.PenLabBridge.PAGE_IMAGE_WIDTH_PX) else null,
        notebookPages = written?.first.orEmpty(),
        notebookDraw = written?.second,
        folderRoot = folderRoot,
        folderNotebooksJson = folderNotebooksJson,
        backgroundWork = runningWork == null && screen.canHandOverWork,
      )
    io.execute {
      val staged =
        try {
          ScreenLaunch.stage(applicationContext, screen, page, darkPage, selection, externalPlugins.ioRoot, theme, data)
        } catch (e: Exception) {
          Log.e("Plugins", "Could not prepare ${screen.label}", e)
          main.post {
            pluginBusy = false
            exportMessage = "“${screen.label}” could not be opened."
          }
          return@execute
        }
      main.post {
        pluginBusy = false
        pendingScreen = PendingScreen(entry, screen, notebook, selection.isEmpty, staged, RectF(selection.boundsMm), sourceStrokes)
        try {
          screenResult.launch(allowTouchesOutside(staged.intent))
        } catch (e: Exception) {
          // The plugin app is gone or refuses to open: it counts as a crash (switched off, one message).
          pendingScreen = null
          staged.session.delete()
          plugins.disable(entry.plugin, e)
        }
      }
    }
  }

  /**
   * Launches a `folderMenu` plugin screen from the library for [folder].
   * If [folder] is locked, unlocks it first; on cancel, nothing launches.
   */
  private fun launchFolderScreen(folder: String, entry: PluginRegistry.Entry<PageAction>) {
    val screen = entry.capability as? ExternalScreen ?: return
    if (pluginBusy || pendingScreen != null) return
    requireUnlocked(folder) {
      if (pluginBusy || pendingScreen != null) return@requireUnlocked
      pluginBusy = true
      val cleanTarget = cleanFolder(folder)
      val folderRoot = folderGuards.folderRootFor(cleanTarget)
      val theme = dev.penlab.sdk.ScreenTheme(Accent.isDark, Accent.theme.accent.toArgb(), Accent.isDarkPage)
      val folderNotebooksJson =
        if (dev.penlab.sdk.PenLabBridge.INPUT_FOLDER_NOTEBOOKS in screen.inputs) {
          val scoped = dev.penlab.app.security.FolderGuardRules.notebooksForFolderInput(library, folderGuards, folderGuardSession, folderRoot)
          ScreenLaunch.buildFolderNotebooksJson(scoped, folderRoot)
        } else null
      val page = PageRef("", -1, 0f, 0f)
      val data = dev.penlab.app.plugins.external.ScreenData(
        title = "",
        folder = cleanTarget,
        folderRoot = folderRoot,
        folderNotebooksJson = folderNotebooksJson,
      )
      io.execute {
        val staged =
          try {
            ScreenLaunch.stage(applicationContext, screen, page, Accent.isDarkPage, dev.penlab.plugin.Selection.empty(), externalPlugins.ioRoot, theme, data)
          } catch (e: Exception) {
            Log.e("Plugins", "Could not prepare ${screen.label}", e)
            main.post {
              pluginBusy = false
              exportMessage = "“${screen.label}” could not be opened."
            }
            return@execute
          }
        main.post {
          pluginBusy = false
          pendingScreen = PendingScreen(entry, screen, null, true, staged, RectF())
          try {
            screenResult.launch(allowTouchesOutside(staged.intent))
          } catch (e: Exception) {
            pendingScreen = null
            staged.session.delete()
            plugins.disable(entry.plugin, e)
          }
        }
      }
    }
  }

  /**
   * Lets touches outside a plugin screen's window reach the page underneath, so the page can be panned and written on
   * beside a panel. Since Android 16, touches that miss a see-through activity of another app are dropped instead of
   * passing to the app below, unless the app below opts in when it starts it (ActivityOptions, API 36). The activity
   * result registry takes the options from this extra.
   */
  private fun allowTouchesOutside(intent: Intent): Intent {
    if (android.os.Build.VERSION.SDK_INT < 36) return intent
    val options = android.app.ActivityOptions.makeBasic().apply { setAllowPassThroughOnTouchOutside(true) }
    return intent.putExtra(ActivityResultContracts.StartActivityForResult.EXTRA_ACTIVITY_OPTIONS_BUNDLE, options.toBundle())
  }

  /** A plugin screen finished: cancelling places nothing; an answer is read and placed like an action's result. */
  private fun onScreenResult(resultCode: Int, data: Intent?) {
    val pending = pendingScreen ?: return
    pendingScreen = null
    val label = pending.screen.label
    if (resultCode != RESULT_OK || data == null) {
      pending.staged.session.delete()
      return
    }
    val working = dev.penlab.sdk.WorkingResult.parse(data.getStringExtra(dev.penlab.sdk.PenLabScreenContract.EXTRA_RESULT_JSON))
    if (working != null) {
      // Only a screen offered background work may answer "working" (one job at a time, page screens only).
      if (runningWork == null && pending.notebook != null && pending.screen.canHandOverWork) {
        startBackgroundWork(pending, working)
      } else {
        pending.staged.session.delete()
        exportMessage = "“$label” could not finish."
      }
      return
    }
    pluginBusy = true
    exportMessage = "Placing “$label”…"
    lifecycleScope.launch {
      val outcome =
        plugins.outcome(pending.entry.plugin) {
          kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val (json, files) = ScreenLaunch.read(applicationContext, data, pending.screen.component.packageName) ?: throw dev.penlab.sdk.WireFormatException("the screen returned no result")
            files.use { dev.penlab.app.plugins.external.ResultMapper.toResult(dev.penlab.sdk.ResultCodec.decode(json), it, pending.screen.pluginName, pending.staged.replaceable) }
          }
        }
      pending.staged.session.delete()
      pluginBusy = false
      handleOutcome(outcome, pending.notebook, pending.selectionEmpty, label, pending.selectionBoundsMm, pending.sourceStrokes)
    }
  }

  /**
   * The screen closed and left its work running ([working]): PenLab shows the work pill and asks the plugin's service for the
   * result, then places it as if the screen had returned it (the tick-and-cross preview). Nothing waits on the main thread, so the
   * page, its text boxes and the keyboard work meanwhile. A result for a notebook that was closed in the meantime is not placed
   * anywhere else.
   */
  private fun startBackgroundWork(pending: PendingScreen, working: dev.penlab.sdk.WorkingResult) {
    val work = RunningWork(working.task, pending, dev.penlab.app.ui.BackgroundWork(working.label, android.os.SystemClock.elapsedRealtime()))
    runningWork = work
    val label = pending.screen.label
    lifecycleScope.launch {
      val outcome =
        try {
          plugins.outcome(pending.entry.plugin) { pending.screen.collectWork(working.task, pending.staged.replaceable) }
        } catch (e: kotlinx.coroutines.CancellationException) {
          null // stopped by the user (or the screen is going away)
        }
      pending.staged.session.delete()
      if (runningWork === work) runningWork = null
      if (outcome == null || work.stopped) return@launch
      val notebook = pending.notebook
      if (outcome is PluginRegistry.ActionOutcome.Place && notebook != null && open !== notebook) {
        exportMessage = "“${working.label}” finished after its notebook was closed; nothing was placed."
        return@launch
      }
      handleOutcome(outcome, notebook, pending.selectionEmpty, label, pending.selectionBoundsMm, pending.sourceStrokes)
    }
  }

  /** The work pill's stop: the waiting call ends, the plugin is told to cancel, and a late result is dropped. */
  private fun stopBackgroundWork() {
    val work = runningWork ?: return
    work.stopped = true
    runningWork = null
    io.execute { work.pending.screen.cancelWork() }
  }

  /** Copies the finished PDF to the place the user picked. A failed copy removes the empty file. */
  private fun saveExport(info: NotebookInfo, file: File, uri: Uri) {
    io.execute {
      val ok =
        try {
          contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
        } catch (e: Throwable) {
          Log.e("Export", "PDF copy failed", e)
          false
        }
      if (!ok) runCatching { DocumentsContract.deleteDocument(contentResolver, uri) }
      file.delete()
      main.post { exportMessage = if (ok) "Exported “${info.title}” as PDF" else "Export failed" }
    }
  }

  /** Sends a bug report or idea through the share sheet, so it reaches the developers from any tablet. */
  private fun shareReport(kind: String, where: String, text: String) {
    val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
    val device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
    val message = RequestList.shareText(kind, where, text, version, device, android.os.Build.VERSION.RELEASE)
    val send =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, if (kind == "Bug") "PenLab bug report" else "PenLab feature idea")
        putExtra(Intent.EXTRA_TEXT, message)
      }
    runCatching { startActivity(Intent.createChooser(send, "Send to the PenLab developers")) }
  }

  /** Opens Android's share sheet for the finished PDF (WhatsApp, Drive, mail, ...). */
  private fun sharePdf(info: NotebookInfo, file: File, title: String) {
    if (!dev.penlab.app.security.FolderGuardRules.canShareOrExport(info.folder, folderGuards, folderGuardSession)) {
      file.delete()
      exportMessage = "Unlock this folder first."
      return
    }
    val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", file)
    val send =
      Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        clipData = android.content.ClipData.newRawUri(title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    launchForOwnResult {
      startActivity(Intent.createChooser(send, "Share “$title” as PDF"))
    }
  }

  /**
   * Copies a picked photo into the notebook's images folder (shrunk so its long side is at most
   * 2400 px, saved as JPEG), then puts it on the page.
   */
  private fun importImage(uri: Uri, notebook: OpenNotebook) {
    io.execute {
      val name =
        try {
          val dir = notebooks.imagesDir(notebook.info).apply { mkdirs() }
          val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
          contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
          var sample = 1
          while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2400) sample *= 2
          val bitmap = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
          } ?: return@execute
          val file = File(dir, "${java.util.UUID.randomUUID()}.jpg")
          val nbCrypto = notebooks.cryptoFor(notebook.info)
          if (nbCrypto != null) {
            val baos = java.io.ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, baos)
            nbCrypto.writeBytes(file, "images/${file.name}", baos.toByteArray())
          } else {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
          }
          file.name
        } catch (e: Exception) {
          Log.e("Photo", "Could not add the photo", e)
          null
        }
      if (name != null) main.post { if (open === notebook) notebook.canvas.addImage(name) }
    }
  }

  /**
   * Turns a plain A4 notebook between portrait and landscape: the pages swap width and height and
   * each page's content stays on its own page, fitted to the turned page (rules in PageTurn.kt:
   * same page count, nothing off the paper, turning back is exact). Undo history is cleared: its
   * positions no longer fit.
   */
  private fun turnNotebook(info: NotebookInfo) {
    if (open?.info?.id == info.id) {
      turnOpenNotebook()
      return
    }
    val latest = newest(library.firstOrNull { it.id == info.id } ?: info)
    if (latest.id in turningIds) return
    val shape = turnNotebookInfo(latest, System.currentTimeMillis()) ?: return
    turningIds += latest.id
    val store = notebooks.pageStore(latest)
    // Set on the save thread by the transform, read in onComplete (posted after the save). No page
    // file yet means nothing to move: the old record no longer describes anything, so it is dropped.
    var record: TurnRecord? = null
    store.transformAndSave(
      transform = { page ->
        page ?: return@transformAndSave null
        val moved = turnContent(page.strokes, page.items, latest, shape)
        record = moved.record
        PageSnapshot(moved.strokes, page.pageStyle, FloatArray(9).also { android.graphics.Matrix().getValues(it) }, moved.items)
      },
      onComplete = {
        val turned = shape.copy(turn = record)
        io.execute {
          writeInfo(turned)
          writeCover(turned)
          refreshLibrary()
          main.post {
            turningIds -= latest.id
            if (pendingOpenAfterTurnId == latest.id) {
              pendingOpenAfterTurnId = null
              openNotebook(turned)
            }
          }
        }
      },
      onFailed = {
        // The page file could not be read: it is left as it was, and so is the notebook's shape.
        turningIds -= latest.id
        if (pendingOpenAfterTurnId == latest.id) pendingOpenAfterTurnId = null
        exportMessage = "“${latest.title}” could not be read, so it was not turned."
      },
    )
  }

  /** Opens [card]'s notebook in a new canvas and loads its strokes in the background. */
  private fun openNotebook(card: NotebookInfo, jumpTo: RectF? = null, targetPage: Int? = null) {
    if (open?.info?.id == card.id) save() // its details as they are this moment
    val info = newest(card)
    if (isMigratingFolder(info.folder) || info.id in migratingNotebookIds) {
      exportMessage = "Encryption update in progress. Please wait a moment."
      return
    }
    if (folderGuardSession.isLocked(info.folder, folderGuards)) {
      requireUnlocked(info.folder) { openNotebook(info, jumpTo, targetPage) }
      return
    }
    folderGuards.guardRootOf(info.folder)?.let {
      folderGuardSession.touch(it)
      scheduleIdleCheck()
    }
    if (info.id in turningIds) {
      pendingOpenAfterTurnId = info.id
      return
    }
    pendingOpenAfterTurnId = null
    openGeneration++
    // Some paths (a search result, a new or imported notebook, an intent) open without closing first. Replacing `open`
    // then skipped the save and leaked the old PDF renderer and search index (audit BUG-14): close it properly here.
    open?.let { previous ->
      pdfCropRequest = null
      save()
      saveCover(previous)
      previous.pdf?.close()
      previous.search?.close()
      open = null
    }
    val openedAt = android.os.SystemClock.uptimeMillis()
    if (!folderGuards.isGuarded(info.folder)) {
      tabs = (listOf(info.id) + tabs.filter { it != info.id }).take(MAX_TABS)
      tabPrefs.edit().putString("ids", tabs.joinToString(",")).apply()
    }
    librarySearch.stopCatchingUp() // the open notebook reads its own handwriting
    val layout =
      if (info.kind == NotebookKind.A4) PageLayout.paged(info.pageWidthMm, info.pageHeightMm, info.pageCount, info.bookmarks, info.pdfPages)
      else null
    val pdfFile = notebooks.pdfFile(info)
    if (layout != null && info.pdfPages.isNotEmpty() && pdfFile.exists() && dev.penlab.app.security.EncryptedFileCodec.isEncrypted(pdfFile)) {
      val gen = openGeneration
      io.execute {
        val prepared = try {
          libraryCrypto.prepareReadablePdf(info.id, pdfFile, File(cacheDir, "dec-pdf"))
        } catch (e: dev.penlab.app.security.NotebookDecryptionException) {
          main.post { exportMessage = "This notebook is encrypted and needs its recovery code." }
          return@execute
        }
        main.post {
          if (openGeneration != gen) {
            if (prepared.second) prepared.first.delete()
            return@post
          }
          finishOpenNotebook(info, layout, prepared.first, prepared.second, openedAt, jumpTo, targetPage)
        }
      }
      return
    }
    finishOpenNotebook(info, layout, pdfFile, false, openedAt, jumpTo, targetPage)
  }

  private fun finishOpenNotebook(
    info: NotebookInfo,
    layout: PageLayout?,
    readablePdf: File,
    deletePdfOnClose: Boolean,
    openedAt: Long,
    jumpTo: RectF?,
    targetPage: Int?,
  ) {
    val nbCrypto = notebooks.cryptoFor(info)
    var canvasRef: InkCanvasView? = null
    val pdf = if (layout != null && info.pdfPages.isNotEmpty() && readablePdf.exists()) PdfBackground(readablePdf, deleteOnClose = deletePdfOnClose) { canvasRef?.pdfPageReady() } else null
    // A notebook made from a PDF is shown light (white pages, ink in its true colours, added
    // blank pages white too), like other note apps; plain notebooks follow the chosen page mode.
    val canvas = InkCanvasView(this, darkPage = resolveCanvasDarkPage(Accent.pageThemeMode, isPdfNotebook = pdf != null), pageLayout = layout, pdf = pdf, imagesDir = notebooks.imagesDir(info), crypto = nbCrypto)
    canvasRef = canvas
    canvas.zoomLocked = viewSettings.zoomLocked
    canvas.rotationLocked = viewSettings.rotationLocked
    canvas.shapeSnappingEnabled = viewSettings.shapeSnapping
    canvas.pressureSensitivity = viewSettings.pressureSensitivity
    canvas.projectorPaper = viewSettings.projectorPaper
    canvas.strokeSmoothing = viewSettings.strokeSmoothing
    canvas.eraserVelocityScalingEnabled = viewSettings.eraserVelocityScaling
    canvas.fingerDrawEnabled = { viewSettings.drawWithFinger }
    canvas.pageStyle = info.pageStyle
    canvas.rulingMm = info.rulingMm
    canvas.loadLayers(InkCanvasView.Layers(info.layerNames, info.hiddenLayers.toSet(), info.currentLayer))
    val notebook = OpenNotebook(info, canvas, notebooks.pageStore(info), pdf, HandwritingIndex(notebooks.searchFile(info), nbCrypto))
    canvas.onPagesChanged = {
      layout?.let {
        notebook.info = notebook.info.copy(pageCount = it.count, bookmarks = it.bookmarks.sorted(), pdfPages = it.backgrounds)
      }
    }
    open = notebook
    notebook.pages?.onSaveFailed = {
      // Never fail silently: the notes on screen are not on disk.
      exportMessage = "“${notebook.info.title}” is not saved yet: the tablet's storage may be full. Free some space and leave PenLab open, it keeps trying."
    }
    notebook.pages?.onSavedAfterAll = { exportMessage = "“${notebook.info.title}” is saved now." }
    notebook.pages?.onUnreadable = {
      if (open === notebook) closeOpenNotebookForMigration()
      exportMessage = "“${notebook.info.title}” could not be read. Its file was left as it is, nothing was deleted."
    }
    notebook.pages?.onDecryptionFailed = { err ->
      if (open === notebook) {
        notebook.pdf?.close()
        notebook.search?.close()
        open = null
        val pending = err.guardId?.let { id -> pendingRecoveries.firstOrNull { it.guardId == id } }
        if (pending != null) enterRecoveryFor = pending
        else exportMessage = "This notebook is encrypted with a key not available on this device. The file was left untouched."
      }
    }
    // The pen waits for the saved page (see InkCanvasView.awaitingLoad); a notebook with no page store has nothing to wait for.
    canvas.awaitingLoad = notebook.pages != null
    notebook.pages?.load { page ->
      if (open !== notebook) return@load // closed again before it finished loading
      val t0 = android.os.SystemClock.uptimeMillis()
      canvas.awaitingLoad = false
      encryptLeftovers(notebook.info)
      if (page != null) {
        canvas.load(page)
        if (notebook.info.pageStyle != canvas.pageStyle) {
          notebook.info = notebook.info.copy(pageStyle = canvas.pageStyle)
        }
      } else {
        canvas.fitPageWidth()
      }
      Log.i("PenLabPerf", "open: canvas.load ${android.os.SystemClock.uptimeMillis() - t0} ms (main thread), ${android.os.SystemClock.uptimeMillis() - openedAt} ms since tap")
      canvas.post { Log.i("PenLabPerf", "open: first frame after load ${android.os.SystemClock.uptimeMillis() - openedAt} ms since tap") }
      notebook.loaded = true
      // The view once it has settled (a fit happens on the next frame), so reading isn't "a change".
      canvas.post { canvas.post { if (open === notebook && !notebook.dirty) notebook.savedView = canvas.snapshot().view } }
      // From a library search result: go to the line once the page has its size.
      if (jumpTo != null) canvas.doOnLayout { canvas.post { canvas.showSearchHit(jumpTo) } }
      else if (targetPage != null && targetPage >= 0) canvas.doOnLayout { canvas.post { canvas.scrollToPage(targetPage) } }
      reindex(notebook) // reads anything written since the last index (or everything, the first time)
    }
  }

  /** From one notebook tab to another: saves this one (and its cover), opens [info]. */
  /** Renames the open notebook immediately in chrome and persists to [NotebookStore]. */
  private fun renameOpenNotebook(newTitle: String) {
    val current = open ?: return
    val clean = newTitle.trim().ifEmpty { current.info.title }
    if (clean == current.info.title) return
    val updated = current.info.copy(title = clean, modified = System.currentTimeMillis())
    current.info = updated
    updateInfo(updated)
  }

  /** Moves the open notebook to [targetFolder], migrating encryption if crossing an encryption boundary. */
  private fun moveOpenNotebook(targetFolder: String) {
    val current = open ?: return
    val clean = cleanFolder(targetFolder)
    if (clean == current.info.folder) return
    moveNotebookGuarded(current.info, clean, reopenIfClosed = true)
  }

  /**
   * Turns the currently open plain A4 notebook between portrait and landscape without racing with
   * async saves or metadata edits: syncs live canvas metadata, captures its live snapshot, saves
   * on [PageStore]'s serialized thread, writes metadata + cover, and reopens cleanly.
   */
  private fun turnOpenNotebook() {
    val current = open ?: return
    if (!current.loaded) return
    val synced = syncNotebookMetadata(
      info = current.info,
      pageStyle = current.canvas.pageStyle,
      rulingMm = current.canvas.rulingMm,
      layerNames = current.canvas.layers.names,
      hiddenLayers = current.canvas.layers.hidden,
      currentLayer = current.canvas.layers.current,
      pageCount = current.canvas.pageLayout?.count ?: current.info.pageCount,
      bookmarks = current.canvas.pageLayout?.bookmarks ?: current.info.bookmarks.toSet(),
      pdfPages = current.canvas.pageLayout?.backgrounds ?: current.info.pdfPages,
      now = System.currentTimeMillis(),
    )
    val shape = turnNotebookInfo(synced, synced.modified) ?: return
    if (shape.id in turningIds) return
    turningIds += shape.id
    val turnGen = ++openGeneration
    main.removeCallbacks(saveNow)
    val snapshot = current.canvas.snapshot()
    val store = current.pages ?: notebooks.pageStore(synced)
    current.pdf?.close()
    current.search?.close()
    open = null
    val moved = turnContent(snapshot.strokes, snapshot.items, synced, shape)
    val turned = shape.copy(turn = moved.record)
    val turnedSnapshot = PageSnapshot(moved.strokes, snapshot.pageStyle, FloatArray(9).also { android.graphics.Matrix().getValues(it) }, moved.items)
    store.saveFresh(turnedSnapshot) {
      io.execute {
        writeInfo(turned)
        writeCover(turned)
        refreshLibrary()
        main.post {
          turningIds -= turned.id
          val shouldReopen = (open == null && openGeneration == turnGen) || pendingOpenAfterTurnId == turned.id
          if (pendingOpenAfterTurnId == turned.id) pendingOpenAfterTurnId = null
          if (shouldReopen) openNotebook(turned)
        }
      }
    }
  }

  /**
   * Imports a PDF chosen from inside the canvas's More menu into the current notebook's folder
   * (via the PDF importer plugin) and opens it cleanly.
   */
  private fun importPdfAndOpen(uri: Uri) {
    val folder = open?.info?.folder ?: libraryFolder
    save()
    open?.let(::saveCover)
    exportMessage = "Importing PDF…"
    io.execute {
      val name = IncomingPdf.fileName(displayName(uri))
      val tried = ArrayList<String>()
      val info = importFile(uri, name, folder, tried)
      if (info == null) {
        main.post { exportMessage = importFailureMessage(listOf(ImportFailure(name, tried))) }
      } else {
        refreshLibrary()
        main.post {
          exportMessage = null
          switchTo(info)
        }
      }
    }
  }

  private fun switchTo(info: NotebookInfo) {
    val current = open ?: return openNotebook(info)
    if (current.info.id == info.id) return
    pendingOpenAfterTurnId = null
    openGeneration++
    pdfCropRequest = null
    save()
    saveCover(current)
    current.pdf?.close()
    current.search?.close()
    open = null
    openNotebook(info)
  }

  /** Saves and goes back to the library. */
  private fun closeNotebook() {
    pendingOpenAfterTurnId = null
    openGeneration++
    pdfCropRequest = null
    cancelRunningPlugin()
    save()
    open?.let(::saveCover)
    open?.pdf?.close()
    open?.search?.close()
    open = null
    io.execute { refreshLibrary() }
    checkStorage() // the permission may have been granted while the notebook was open
  }

  private fun coverFileFor(info: NotebookInfo, dark: Boolean): File =
    File(notebooks.imagesDir(info).parentFile, if (dark && info.pdfPages.isEmpty()) DARK_COVER_FILE else COVER_FILE)

  private fun writeCoverJpeg(file: File, bitmap: Bitmap) {
    val tmp = File(file.parentFile, "${file.name}.tmp")
    try {
      tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
      if (!tmp.renameTo(file)) tmp.delete()
    } catch (e: Throwable) {
      tmp.delete()
      throw e
    }
  }

  /**
   * The library card's cover: the first page as a small picture (`cover.jpg`, plus `cover-dark.jpg`
   * for plain notebooks), redrawn when the notebook was edited or a variant is missing. Drawn here
   * (a few ms at this size), written on [io].
   */
  private fun saveCover(notebook: OpenNotebook) {
    if (!dev.penlab.app.security.FolderGuardRules.shouldWriteCover(notebook.info.folder, folderGuards)) return
    val isPlain = notebook.info.pdfPages.isEmpty()
    val lightFile = coverFileFor(notebook.info, dark = false)
    val darkFile = coverFileFor(notebook.info, dark = true)
    if (!notebook.editedThisVisit && lightFile.exists() && (!isPlain || darkFile.exists())) return
    val light = try { notebook.canvas.pagePicture(page = 0, widthPx = 360, darkPage = false) } catch (e: Exception) { return }
    val dark = if (isPlain) try { notebook.canvas.pagePicture(page = 0, widthPx = 360, darkPage = true) } catch (e: Exception) { null } else null
    io.execute {
      try {
        writeCoverJpeg(lightFile, light)
        if (dark != null) writeCoverJpeg(darkFile, dark)
        dev.penlab.app.ui.Covers.forget(notebook.info.id)
        main.post { refreshLibraryQuietly() }
      } catch (e: Exception) {
        Log.w("Cover", "Could not save the cover", e)
      }
    }
  }

  private fun refreshLibraryQuietly() = io.execute { refreshLibrary() }

  /**
   * Draws a closed notebook's cover from its files and writes `cover.jpg` (plus `cover-dark.jpg`
   * for plain notebooks). False if there is nothing to show yet. Background thread only (see
   * [dev.penlab.app.notes.CoverMaker]).
   */
  private fun writeCover(info: NotebookInfo): Boolean {
    if (!dev.penlab.app.security.FolderGuardRules.shouldWriteCover(info.folder, folderGuards)) return false
    val store = notebooks.pageStore(info)
    val pdf = notebooks.pdfFile(info)
    val imagesDir = notebooks.imagesDir(info)
    val light = dev.penlab.app.notes.CoverMaker.make(info, store, pdf, imagesDir, darkPage = false)
    if (light != null) writeCoverJpeg(coverFileFor(info, dark = false), light)
    val dark =
      if (info.pdfPages.isEmpty()) dev.penlab.app.notes.CoverMaker.make(info, store, pdf, imagesDir, darkPage = true)
      else null
    if (dark != null) writeCoverJpeg(coverFileFor(info, dark = true), dark)
    if (light == null && dark == null) return false
    dev.penlab.app.ui.Covers.forget(info.id)
    return true
  }

  /** Covers for notebooks that have none (drawn once, at low priority, newest notebooks first). */
  private var coversRunning = false
  private val coversTried = HashSet<String>()
  private fun backfillCovers() {
    if (coversRunning) return
    val todo = library.filter {
      dev.penlab.app.security.FolderGuardRules.shouldWriteCover(it.folder, folderGuards) &&
        "${it.id}@${it.modified}" !in coversTried &&
        (!coverFileFor(it, dark = false).exists() || (it.pdfPages.isEmpty() && !coverFileFor(it, dark = true).exists()))
    }.sortedByDescending { it.modified }
    if (todo.isEmpty()) return
    coversRunning = true
    todo.forEach { coversTried += "${it.id}@${it.modified}" }
    Thread({
      var made = 0
      for (info in todo) {
        if (open?.info?.id == info.id) continue
        try {
          if (!writeCover(info)) continue
          made++
          if (made % 6 == 0) main.post { refreshLibraryQuietly() }
        } catch (e: Throwable) {
          Log.w("Cover", "No cover for ${info.id}", e)
        }
      }
      main.post {
        coversRunning = false
        if (made > 0) refreshLibraryQuietly()
      }
    }, "penlab-covers").apply { priority = Thread.MIN_PRIORITY }.start()
  }

  /** Autosave: [AUTOSAVE_DELAY_MS] after the last change, so a burst of writing is one save. */
  private fun scheduleSave() {
    // Opening a notebook fires the same "changed" signal while the strokes go in; that is not an
    // edit, and saving it rewrote the whole file (10 MB, ~0.9 s for the major task) on every open.
    val notebook = open ?: return
    if (!notebook.loaded) return
    notebook.dirty = true
    main.removeCallbacks(saveNow)
    main.postDelayed(saveNow, AUTOSAVE_DELAY_MS)
  }

  private fun save() {
    main.removeCallbacks(saveNow)
    val notebook = open ?: return
    val pages = notebook.pages ?: return
    if (!notebook.loaded) return
    val snapshot = notebook.canvas.snapshot()
    // Nothing changed and the view is where it was: nothing to write (leaving the app or closing a
    // notebook you only read used to rewrite the whole file).
    val viewMoved = notebook.savedView?.contentEquals(snapshot.view) != true
    if (!notebook.dirty && !viewMoved) return
    val edited = notebook.dirty
    if (edited) notebook.editedThisVisit = true
    notebook.dirty = false
    notebook.savedView = snapshot.view
    pages.save(snapshot)
    if (!edited) return // only the view moved: the page file keeps it, nothing else changed
    reindex(notebook)
    val layers = notebook.canvas.layers
    notebook.info = syncNotebookMetadata(
      info = notebook.info,
      pageStyle = notebook.canvas.pageStyle,
      rulingMm = notebook.canvas.rulingMm,
      layerNames = layers.names,
      hiddenLayers = layers.hidden,
      currentLayer = layers.current,
      pageCount = notebook.canvas.pageLayout?.count ?: notebook.info.pageCount,
      bookmarks = notebook.canvas.pageLayout?.bookmarks ?: notebook.info.bookmarks.toSet(),
      pdfPages = notebook.canvas.pageLayout?.backgrounds ?: notebook.info.pdfPages,
      now = System.currentTimeMillis(),
    )
    val info = notebook.info
    keepInfo(info)
  }

  /** Handwriting search reads new or changed lines in the background (after every save). */
  private fun reindex(notebook: OpenNotebook) {
    val canvas = notebook.canvas
    notebook.search?.update(canvas.searchableStrokes(), canvas.pageLayout, canvas.unitsPerMm)
  }

  /** Leaving the app (home, another app, screen off) saves straight away and locks guarded folders. */
  override fun onStop() {
    save()
    cancelIdleCheck()
    activeBiometricSignal?.cancel()
    activeBiometricSignal = null
    if (folderGuardSession.onAppBackgrounded(awaitingChildScreen = pendingScreen != null || awaitingOwnResult)) {
      teardownLockedState()
    }
    dev.penlab.app.ui.theme.LauncherIcon.apply(this) // icon follows the look; see LauncherIcon
    projector.stop()
    dev.penlab.app.plugins.host.PageCaptureHost.screenOpen = false
    runCatching { unregisterReceiver(packageReceiver) }
    super.onStop()
  }

  // ---- Locked folder controls & PluginResult.OpenNotebook handling ----

  private inline fun launchForOwnResult(block: () -> Unit) {
    awaitingOwnResult = true
    try {
      block()
    } catch (t: Throwable) {
      awaitingOwnResult = false
      throw t
    }
  }

  private fun scheduleIdleCheck() {
    main.removeCallbacks(idleLockCheck)
    if (folderGuardSession.unlockedRoots().isNotEmpty()) {
      main.postDelayed(idleLockCheck, dev.penlab.app.security.FolderGuardSession.DEFAULT_IDLE_MS + 1_000L)
    }
  }

  private fun cancelIdleCheck() {
    main.removeCallbacks(idleLockCheck)
  }

  private fun isMigratingFolder(folder: String): Boolean {
    val clean = cleanFolder(folder)
    if (clean.isEmpty()) return false
    return migratingRoots.any { root -> clean == root || clean.startsWith("$root/") }
  }

  private fun closeOpenNotebookForMigration() {
    val current = open ?: return
    pendingOpenAfterTurnId = null
    openGeneration++
    pdfCropRequest = null
    cancelRunningPlugin()
    save()
    current.pdf?.close()
    current.search?.close()
    open = null
    io.execute { refreshLibrary() }
  }

  private fun updateSecureFlag() {
    val secure = pendingEncryptionSetup != null ||
      dev.penlab.app.security.FolderGuardRules.shouldFlagSecure(open?.info?.folder, libraryFolder, folderGuards)
    if (secure) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
  }

  private fun requireUnlocked(folder: String, title: String? = null, onUnlocked: () -> Unit) {
    if (isMigratingFolder(folder)) {
      exportMessage = "Encryption update in progress. Please wait a moment."
      return
    }
    val root = folderGuards.guardRootOf(folder)
    if (root == null) {
      onUnlocked()
      return
    }
    if (folderGuardSession.isUnlocked(root)) {
      folderGuardSession.touch(root)
      scheduleIdleCheck()
      onUnlocked()
      return
    }
    activeBiometricSignal?.cancel()
    val name = root.substringAfterLast('/')
    activeBiometricSignal = dev.penlab.app.security.HostBiometricPrompt.authenticate(
      activity = this,
      title = title ?: "Unlock $name",
      subtitle = "Use your fingerprint or device PIN",
      onSuccess = {
        activeBiometricSignal = null
        folderGuardSession.unlock(root)
        scheduleIdleCheck()
        guardRevision++
        updateSecureFlag()
        onUnlocked()
      },
      onCancel = { activeBiometricSignal = null },
      onNoDeviceLock = {
        activeBiometricSignal = null
        noDeviceLockDialog = true
      },
    )
  }

  private fun navigateLibraryFolder(target: String) {
    val clean = cleanFolder(target)
    if (clean.isEmpty()) {
      libraryFolder = ""
      updateSecureFlag()
      return
    }
    requireUnlocked(clean) {
      libraryFolder = clean
      updateSecureFlag()
    }
  }

  /**
   * Moves [info] to [targetFolder], encrypting all notebook files when moving into an encrypted
   * folder and decrypting all files **before** updating metadata when moving out.
   */
  private fun moveNotebookGuarded(card: NotebookInfo, targetFolder: String, reopenIfClosed: Boolean) {
    val info = newest(card)
    val targetClean = cleanFolder(targetFolder)
    if (targetClean == info.folder) return
    if (info.id in migratingNotebookIds || isMigratingFolder(info.folder) || isMigratingFolder(targetClean)) {
      exportMessage = "Encryption update in progress. Please wait a moment."
      return
    }
    requireUnlocked(info.folder) {
      requireUnlocked(targetClean) {
        val sourceGuardId = folderGuards.encryptionGuardIdFor(info.folder)
        val targetGuardId = folderGuards.encryptionGuardIdFor(targetClean)
        val isOpen = open?.info?.id == info.id

        // Same encryption boundary: fast metadata move.
        if (sourceGuardId == targetGuardId) {
          val updated = info.copy(folder = targetClean, modified = System.currentTimeMillis())
          if (isOpen) {
            open?.info = updated
            libraryFolder = targetClean
            updateSecureFlag()
          }
          io.execute {
            if (targetClean.isNotEmpty()) notebooks.createFolder(targetClean)
            writeInfo(updated)
            if (!dev.penlab.app.security.FolderGuardRules.shouldWriteCover(targetClean, folderGuards)) {
              deleteNotebookCoversSync(updated)
            }
            refreshLibrary()
          }
          return@requireUnlocked
        }

        // Cross-boundary move: close open notebook (prevents autosave race) and migrate files on io.
        if (isOpen) closeOpenNotebookForMigration()
        migratingNotebookIds = migratingNotebookIds + info.id
        exportMessage = if (targetGuardId != null) "Encrypting “${info.title}”…" else "Decrypting “${info.title}”…"
        io.execute {
          PageStore.awaitPendingSaves()
          val dir = notebooks.notebookDir(info)
          val targetKey = targetGuardId?.let(folderKeyRing::keyFor)
          if (targetGuardId != null && targetKey == null) {
            main.post {
              migratingNotebookIds = migratingNotebookIds - info.id
              exportMessage = "Recover the destination encrypted folder before moving notebooks into it."
              if (isOpen && reopenIfClosed) openNotebook(info)
            }
            return@execute
          }

          // 1. If leaving an encrypted folder, decrypt ALL files BEFORE changing notebook.properties.
          if (sourceGuardId != null) {
            val dec = dev.penlab.app.security.FolderEncryptionMigration.decryptNotebooks(listOf(dir), folderKeyRing::keyFor)
            if (!dec.ok) {
              main.post {
                migratingNotebookIds = migratingNotebookIds - info.id
                exportMessage = "Couldn’t decrypt “${info.title}” (${dec.error}). Notebook was not moved."
                if (isOpen && reopenIfClosed) openNotebook(info)
              }
              return@execute
            }
          }

          val updated = info.copy(folder = targetClean, modified = System.currentTimeMillis())
          if (targetClean.isNotEmpty()) notebooks.createFolder(targetClean)
          writeInfo(updated)
          if (!dev.penlab.app.security.FolderGuardRules.shouldWriteCover(targetClean, folderGuards)) {
            deleteNotebookCoversSync(updated)
          }

          // 2. If entering an encrypted folder, encrypt all remaining files under targetGuardId.
          if (targetGuardId != null && targetKey != null) {
            val enc = dev.penlab.app.security.FolderEncryptionMigration.encryptNotebooks(listOf(dir), targetGuardId, targetKey)
            if (!enc.ok) {
              // Roll back to original folder so no half-encrypted notebook sits in an encrypted folder.
              dev.penlab.app.security.FolderEncryptionMigration.decryptNotebooks(listOf(dir), folderKeyRing::keyFor)
              if (sourceGuardId != null) {
                folderKeyRing.keyFor(sourceGuardId)?.let { srcKey ->
                  dev.penlab.app.security.FolderEncryptionMigration.encryptNotebooks(listOf(dir), sourceGuardId, srcKey)
                }
              }
              writeInfo(info)
              refreshLibrary()
              main.post {
                migratingNotebookIds = migratingNotebookIds - info.id
                exportMessage = "Couldn’t encrypt “${info.title}” (${enc.error}). Notebook was kept in its original folder."
                if (isOpen && reopenIfClosed) openNotebook(info)
              }
              return@execute
            }
          }

          refreshLibrary()
          main.post {
            migratingNotebookIds = migratingNotebookIds - info.id
            exportMessage = null
            if (isOpen && reopenIfClosed) {
              libraryFolder = targetClean
              updateSecureFlag()
              openNotebook(updated)
            }
          }
        }
      }
    }
  }

  private fun renameFolderGuarded(from: String, to: String) {
    requireUnlocked(from) {
      requireUnlocked(to) {
        val cleanFrom = cleanFolder(from)
        val cleanTo = cleanFolder(to)
        val prevGuards = folderGuards
        val nextGuards = prevGuards.renamed(cleanFrom, cleanTo)
        val oldGuardId = prevGuards.encryptionGuardIdFor(cleanFrom)
        val newGuardId = nextGuards.encryptionGuardIdFor(cleanTo)

        // Moving a subfolder into or out of an encrypted tree crosses an encryption boundary.
        if (oldGuardId != newGuardId) {
          val openFolder = open?.info?.folder
          if (openFolder != null && (openFolder == cleanFrom || openFolder.startsWith("$cleanFrom/"))) {
            closeOpenNotebookForMigration()
          }
          migratingRoots = migratingRoots + cleanFrom + cleanTo
          exportMessage = "Updating folder encryption…"
          io.execute {
            PageStore.awaitPendingSaves()
            val dirs = notebooks.list()
              .filter { it.folder == cleanFrom || it.folder.startsWith("$cleanFrom/") }
              .map(notebooks::notebookDir)
            val newKey = newGuardId?.let(folderKeyRing::keyFor)
            if (newGuardId != null && newKey == null) {
              main.post {
                migratingRoots = migratingRoots - cleanFrom - cleanTo
                exportMessage = "Recover the destination encrypted folder first."
              }
              return@execute
            }
            if (oldGuardId != null) {
              val dec = dev.penlab.app.security.FolderEncryptionMigration.decryptNotebooks(dirs, folderKeyRing::keyFor)
              if (!dec.ok) {
                main.post {
                  migratingRoots = migratingRoots - cleanFrom - cleanTo
                  exportMessage = "Couldn’t move folder (${dec.error}). Folder was not renamed."
                }
                return@execute
              }
            }
            notebooks.renameFolder(cleanFrom, cleanTo)
            if (newGuardId != null && newKey != null) {
              val enc = dev.penlab.app.security.FolderEncryptionMigration.encryptNotebooks(dirs, newGuardId, newKey)
              if (!enc.ok) {
                dev.penlab.app.security.FolderEncryptionMigration.decryptNotebooks(dirs, folderKeyRing::keyFor)
                notebooks.renameFolder(cleanTo, cleanFrom)
                if (oldGuardId != null) {
                  folderKeyRing.keyFor(oldGuardId)?.let { oldKey ->
                    dev.penlab.app.security.FolderEncryptionMigration.encryptNotebooks(dirs, oldGuardId, oldKey)
                  }
                }
                refreshLibrary()
                main.post {
                  migratingRoots = migratingRoots - cleanFrom - cleanTo
                  exportMessage = "Couldn’t encrypt moved folder (${enc.error}). Folder was kept at its original location."
                }
                return@execute
              }
            }
            refreshLibrary()
            main.post {
              migratingRoots = migratingRoots - cleanFrom - cleanTo
              exportMessage = null
            }
          }
          return@requireUnlocked
        }

        inBackground {
          // Both names are locked while the details are rewritten: under its new one the folder had no key yet, and they went to
          // the disk readable.
          if (nextGuards != prevGuards) {
            folderGuards = dev.penlab.app.security.FolderGuards.during(prevGuards, nextGuards)
          }
          notebooks.renameFolder(cleanFrom, cleanTo)
          if (nextGuards != prevGuards) {
            folderGuardStore.save(nextGuards)
            folderGuardSession.renamed(cleanFrom, cleanTo)
            for ((newRoot, guardId) in nextGuards.encryptedGuardIds) {
              if (prevGuards.encryptedGuardIds[newRoot] != guardId) {
                folderKeyRing.updateFolderPath(guardId, newRoot)
              }
            }
            main.post {
              folderGuards = nextGuards
              guardRevision++
              updateSecureFlag()
            }
          }
        }
      }
    }
  }

  private fun lockFolder(folder: String) {
    val clean = cleanFolder(folder)
    if (!folderGuards.canLock(clean)) return
    if (!dev.penlab.app.security.HostBiometricPrompt.isDeviceLockAvailable(this)) {
      noDeviceLockDialog = true
      return
    }
    val name = clean.substringAfterLast('/')
    activeBiometricSignal?.cancel()
    activeBiometricSignal = dev.penlab.app.security.HostBiometricPrompt.authenticate(
      activity = this,
      title = "Lock $name",
      subtitle = "Confirm with your fingerprint or device PIN",
      onSuccess = {
        activeBiometricSignal = null
        val nextGuards = folderGuards.withLocked(clean)
        folderGuards = nextGuards
        folderGuardSession.lock(clean)
        val affected = library.filter { it.folder == clean || it.folder.startsWith("$clean/") }
        val affectedIds = affected.mapTo(HashSet()) { it.id }
        tabs = tabs.filter { it !in affectedIds }
        tabPrefs.edit().putString("ids", tabs.joinToString(",")).apply()
        io.execute {
          folderGuardStore.save(nextGuards)
          for (nb in affected) deleteNotebookCoversSync(nb)
        }
        teardownLockedState()
        exportMessage = "Locked “$name”"
      },
      onCancel = { activeBiometricSignal = null },
      onNoDeviceLock = {
        activeBiometricSignal = null
        noDeviceLockDialog = true
      },
    )
  }

  private fun removeFolderLock(folder: String) {
    val clean = cleanFolder(folder)
    if (!folderGuards.isGuardRoot(clean)) return
    if (folderGuards.isEncrypted(clean)) {
      exportMessage = "Disable encryption on “${clean.substringAfterLast('/')}” first before removing its lock."
      return
    }
    val name = clean.substringAfterLast('/')
    activeBiometricSignal?.cancel()
    activeBiometricSignal = dev.penlab.app.security.HostBiometricPrompt.authenticate(
      activity = this,
      title = "Remove lock from $name",
      subtitle = "Unlock to remove folder protection",
      onSuccess = {
        activeBiometricSignal = null
        val nextGuards = folderGuards.withRemoved(clean)
        folderGuards = nextGuards
        folderGuardSession.lock(clean)
        io.execute { folderGuardStore.save(nextGuards) }
        guardRevision++
        updateSecureFlag()
        backfillCovers()
        exportMessage = "Removed lock from “$name”"
      },
      onCancel = { activeBiometricSignal = null },
      onNoDeviceLock = {
        activeBiometricSignal = null
        noDeviceLockDialog = true
      },
    )
  }

  private fun lockFolderNow(root: String?) {
    if (root == null) folderGuardSession.lockAll() else folderGuardSession.lock(root)
    teardownLockedState()
  }

  private fun enforceIdleLocks() {
    val expired = folderGuardSession.pruneExpired()
    val openLocked = open?.let { folderGuardSession.isLocked(it.info.folder, folderGuards) } == true
    val libLocked = folderGuardSession.isLocked(libraryFolder, folderGuards)
    if (expired || openLocked || libLocked) {
      teardownLockedState()
    }
  }

  /** Closes any open locked notebook, leaves locked folders, and purges cached covers/search/exports. */
  private fun teardownLockedState() {
    val current = open
    if (current != null && folderGuardSession.isLocked(current.info.folder, folderGuards)) {
      pendingOpenAfterTurnId = null
      openGeneration++
      pdfCropRequest = null
      cancelRunningPlugin()
      save()
      current.pdf?.close()
      current.search?.close()
      open = null
    }
    if (folderGuardSession.isLocked(libraryFolder, folderGuards)) {
      libraryFolder = ""
    }
    val guardedIds = dev.penlab.app.security.FolderGuardRules.guardedNotebookIds(library, folderGuards)
    if (guardedIds.isNotEmpty()) {
      librarySearch.forget(guardedIds)
      guardedIds.forEach(dev.penlab.app.ui.Covers::forget)
      if (libraryQuery.isNotBlank()) {
        libraryQuery = ""
        libraryResults = SearchGroups.NONE
        libraryResultsQuery = ""
      }
    }
    io.execute {
      File(cacheDir, "exports").listFiles()?.forEach { it.delete() }
      File(cacheDir, "dec-pdf").listFiles()?.forEach { it.delete() }
    }
    guardRevision++
    updateSecureFlag()
    scheduleIdleCheck()
  }

  private fun toggleFolderEncryption(folder: String) {
    val clean = cleanFolder(folder)
    if (!folderGuards.isGuardRoot(clean)) return
    val name = clean.substringAfterLast('/')
    if (folderGuards.isEncrypted(clean)) {
      activeBiometricSignal?.cancel()
      activeBiometricSignal = dev.penlab.app.security.HostBiometricPrompt.authenticate(
        activity = this,
        title = "Disable encryption for $name",
        subtitle = "Unlock to decrypt notebooks back to plain files",
        onSuccess = {
          activeBiometricSignal = null
          disableFolderEncryption(clean)
        },
        onCancel = { activeBiometricSignal = null },
        onNoDeviceLock = {
          activeBiometricSignal = null
          noDeviceLockDialog = true
        },
      )
    } else {
      requireUnlocked(clean, title = "Encrypt $name") {
        confirmEncryptFolder = clean
      }
    }
  }

  /**
   * Step 1 of enabling encryption: generate the folder key and show its one-time recovery code
   * BEFORE touching any notebook files. Files are encrypted only after the user confirms saving
   * the code ([runFolderEncryptionMigration]).
   */
  private fun prepareFolderEncryption(folder: String) {
    val clean = cleanFolder(folder)
    if (isMigratingFolder(clean)) {
      exportMessage = "Encryption update in progress. Please wait a moment."
      return
    }
    val name = clean.substringAfterLast('/')
    exportMessage = "Preparing recovery code for “$name”…"
    io.execute {
      val created = try {
        folderKeyRing.createKeyForFolder(clean)
      } catch (e: Exception) {
        Log.e("FolderCrypto", "Could not create folder key", e)
        main.post { exportMessage = "Could not create encryption key for “$name”." }
        return@execute
      }
      main.post {
        exportMessage = null
        pendingEncryptionSetup = PendingEncryptionSetup(clean, created)
        updateSecureFlag()
      }
    }
  }

  /**
   * Step 2 of enabling encryption (runs ONLY after the user confirmed saving the recovery code):
   * saves & closes any open notebook in [folder], waits for pending PageStore saves, encrypts all
   * notebooks in [folder], and rolls back cleanly on partial failure.
   */
  private fun runFolderEncryptionMigration(folder: String, created: dev.penlab.app.security.CreatedFolderKey) {
    val clean = cleanFolder(folder)
    val name = clean.substringAfterLast('/')
    val openFolder = open?.info?.folder
    if (openFolder != null && (openFolder == clean || openFolder.startsWith("$clean/"))) {
      closeOpenNotebookForMigration()
    }
    migratingRoots = migratingRoots + clean
    exportMessage = "Encrypting “$name”…"
    io.execute {
      PageStore.awaitPendingSaves()
      val dirs = notebooks.list()
        .filter { it.folder == clean || it.folder.startsWith("$clean/") }
        .map(notebooks::notebookDir)
      val migration = dev.penlab.app.security.FolderEncryptionMigration.encryptNotebooks(dirs, created.guardId, created.dataKey)
      if (!migration.ok) {
        // Roll back any files swapped before the error so the folder returns cleanly to plaintext.
        val rollback = dev.penlab.app.security.FolderEncryptionMigration.decryptNotebooks(dirs, folderKeyRing::keyFor)
        val keyRemoved = folderKeyRing.removeKeyIfUnused(created.guardId, location.root)
        if (rollback.ok && keyRemoved) {
          refreshLibrary()
          main.post {
            migratingRoots = migratingRoots - clean
            exportMessage = "Encryption stopped cleanly (${migration.error}). All files were restored to plaintext."
          }
        } else {
          // Some PLEN files remain and the user already confirmed saving the recovery code: keep the key active.
          val nextGuards = folderGuards.withEncrypted(clean, created.guardId)
          folderGuardStore.save(nextGuards)
          refreshLibrary()
          main.post {
            folderGuards = nextGuards
            migratingRoots = migratingRoots - clean
            guardRevision++
            updateSecureFlag()
            exportMessage = "Encryption stopped part-way (${migration.error}). Your recovery code is active and no notes were lost."
          }
        }
        return@execute
      }
      val nextGuards = folderGuards.withEncrypted(clean, created.guardId)
      folderGuardStore.save(nextGuards)
      main.post {
        folderGuards = nextGuards
        migratingRoots = migratingRoots - clean
        guardRevision++
        exportMessage = "Encrypted “$name”"
        updateSecureFlag()
      }
      refreshLibrary()
    }
  }

  private fun disableFolderEncryption(folder: String) {
    val clean = cleanFolder(folder)
    if (isMigratingFolder(clean)) {
      exportMessage = "Encryption update in progress. Please wait a moment."
      return
    }
    val guardId = folderGuards.encryptionGuardIdFor(clean) ?: return
    val name = clean.substringAfterLast('/')
    val openFolder = open?.info?.folder
    if (openFolder != null && (openFolder == clean || openFolder.startsWith("$clean/"))) {
      closeOpenNotebookForMigration()
    }
    migratingRoots = migratingRoots + clean
    exportMessage = "Decrypting “$name”…"
    io.execute {
      PageStore.awaitPendingSaves()
      val dirs = notebooks.list()
        .filter { it.folder == clean || it.folder.startsWith("$clean/") }
        .map(notebooks::notebookDir)
      val migration = dev.penlab.app.security.FolderEncryptionMigration.decryptNotebooks(dirs, folderKeyRing::keyFor)
      if (!migration.ok) {
        main.post {
          migratingRoots = migratingRoots - clean
          exportMessage = "Decryption stopped cleanly: ${migration.error}. Existing files are untouched."
        }
        return@execute
      }
      val nextGuards = folderGuards.withoutEncryption(clean)
      folderGuardStore.save(nextGuards)
      val keyRemoved = folderKeyRing.removeKeyIfUnused(guardId, location.root)
      main.post {
        folderGuards = nextGuards
        migratingRoots = migratingRoots - clean
        guardRevision++
        exportMessage =
          if (keyRemoved) "Disabled encryption for “$name”"
          else "Decrypted “$name”. Its key was kept because trashed or moved files still use it."
        updateSecureFlag()
      }
      refreshLibrary()
    }
  }

  private fun promptRecoveryForFolder(folder: String) {
    val clean = cleanFolder(folder)
    val pending = pendingRecoveries.firstOrNull { it.folder == clean } ?: return
    recoveryError = null
    enterRecoveryFor = pending
  }

  private fun submitRecoveryCode(pending: dev.penlab.app.security.PendingRecovery, code: String) {
    recoveryBusy = true
    recoveryError = null
    io.execute {
      try {
        folderKeyRing.recoverWithCode(pending.guardId, code)
        val nextGuards = folderGuards.withEncrypted(pending.folder, pending.guardId)
        folderGuardStore.save(nextGuards)
        folderGuardSession.unlock(pending.folder)
        main.post {
          recoveryBusy = false
          enterRecoveryFor = null
          folderGuards = nextGuards
          scheduleIdleCheck()
          guardRevision++
          updateSecureFlag()
          exportMessage = "Recovered “${pending.folder.substringAfterLast('/')}”"
        }
        refreshLibrary()
      } catch (_: dev.penlab.app.security.NotebookDecryptionException) {
        main.post {
          recoveryBusy = false
          recoveryError = "Incorrect recovery code. No files were changed."
        }
      } catch (e: Exception) {
        main.post {
          recoveryBusy = false
          recoveryError = "Could not verify recovery code."
        }
      }
    }
  }

  private fun deleteNotebookCovers(info: NotebookInfo) {
    io.execute { deleteNotebookCoversSync(info) }
  }

  private fun deleteNotebookCoversSync(info: NotebookInfo) {
    coverFileFor(info, dark = false).delete()
    coverFileFor(info, dark = true).delete()
    dev.penlab.app.ui.Covers.forget(info.id)
  }

  /**
   * Executes a `PluginResult.OpenNotebook` (`FEATURE_OPEN_TARGET`):
   * - Lookup by `notebookId` first, then `folder` + `title`.
   * - Unlocks if target is inside a locked folder (cancel creates/opens nothing).
   * - Template `items`/`strokes` apply ONLY when creating a new notebook or appending a new page.
   */
  private fun handleOpenNotebookOutcome(outcome: PluginRegistry.ActionOutcome.OpenNotebook) {
    val existing = outcome.notebookId?.let { id -> library.firstOrNull { it.id == id } }
      ?: library.firstOrNull { it.folder == outcome.folder && it.title.equals(outcome.title, ignoreCase = true) }
    val targetFolder = existing?.folder ?: outcome.folder
    requireUnlocked(targetFolder) {
      if (existing != null) {
        if (outcome.pageIndex == dev.penlab.sdk.OpenNotebookTarget.PAGE_APPEND) {
          if (open?.info?.id == existing.id) {
            save()
            open?.pdf?.close()
            open?.search?.close()
            open = null
          }
          val target = newest(existing) // with the pages it had when it was closed just now
          io.execute {
            val newPageIdx = target.pageCount
            val updated = target.copy(pageCount = target.pageCount + 1, modified = System.currentTimeMillis())
            val layout = PageLayout.paged(updated.pageWidthMm, updated.pageHeightMm, updated.pageCount, updated.bookmarks, updated.pdfPages)
            val yTop = layout.top(newPageIdx)
            val imagesDir = notebooks.imagesDir(updated)
            val nbCrypto = notebooks.cryptoFor(updated)
            val newItems = PluginItemMaterialiser.stage(outcome.items, imagesDir, nbCrypto).map {
              PluginItemMaterialiser.toPageItem(it, PageLayout.UNITS_PER_MM, 0f, yTop)
            }
            val layerCount = updated.layerNames.size.coerceAtLeast(1)
            val newStrokes = dev.penlab.app.plugins.PluginStrokes.inDrawOrder(
              outcome.strokes.mapNotNull { dev.penlab.app.plugins.PluginStrokes.toInk(it, PageLayout.UNITS_PER_MM, 0f, yTop, updated.currentLayer, layerCount) }
            )
            val store = notebooks.pageStore(updated)
            store.transformAndSave(
              transform = { loaded ->
                val baseStrokes = loaded?.strokes.orEmpty()
                val baseItems = loaded?.items.orEmpty()
                val view = loaded?.view ?: FloatArray(9).also { android.graphics.Matrix().getValues(it) }
                PageSnapshot(baseStrokes + newStrokes, loaded?.pageStyle ?: updated.pageStyle, view, baseItems + newItems)
              },
              onComplete = {
                io.execute {
                  writeInfo(updated) // the extra page only once its ink is saved
                  refreshLibrary()
                  main.post { openNotebook(updated, targetPage = newPageIdx) }
                }
              },
              // Never write over a notebook whose page file cannot be read: it would keep only the new page.
              onFailed = { exportMessage = "“${existing.title}” could not be read, so nothing was added to it." },
            )
          }
        } else {
          val jumpPage = outcome.pageIndex.takeIf { it >= 0 }?.coerceAtMost((newest(existing).pageCount - 1).coerceAtLeast(0))
          openNotebook(existing, targetPage = jumpPage)
        }
      } else {
        if (!outcome.createIfMissing) {
          exportMessage = "Entry not found."
          return@requireUnlocked
        }
        val style = PageStyle.entries.firstOrNull { it.name.equals(outcome.pageStyle, ignoreCase = true) } ?: PageStyle.DOTTED
        io.execute {
          if (outcome.folder.isNotEmpty()) notebooks.createFolder(outcome.folder)
          val made = notebooks.create(outcome.title, outcome.folder, NotebookKind.A4, style)
          val info = if (outcome.landscape) made.copy(pageWidthMm = 297f, pageHeightMm = 210f) else made
          if (info != made) writeInfo(info)
          if (outcome.items.isNotEmpty() || outcome.strokes.isNotEmpty()) {
            val layout = PageLayout.paged(info.pageWidthMm, info.pageHeightMm, info.pageCount, info.bookmarks, info.pdfPages)
            val imagesDir = notebooks.imagesDir(info)
            val nbCrypto = notebooks.cryptoFor(info)
            val items = PluginItemMaterialiser.stage(outcome.items, imagesDir, nbCrypto).map {
              PluginItemMaterialiser.toPageItem(it, PageLayout.UNITS_PER_MM, 0f, layout.top(0))
            }
            val strokes = dev.penlab.app.plugins.PluginStrokes.inDrawOrder(
              outcome.strokes.mapNotNull { dev.penlab.app.plugins.PluginStrokes.toInk(it, PageLayout.UNITS_PER_MM, 0f, layout.top(0), 0, 1) }
            )
            val identity = FloatArray(9).also { android.graphics.Matrix().getValues(it) }
            notebooks.pageStore(info).saveNow(PageSnapshot(strokes, style, identity, items))
          }
          refreshLibrary()
          main.post { openNotebook(info, targetPage = 0) }
        }
      }
    }
  }

  /**
   * Keyboard: zoom keys or Ctrl with + / - to zoom, Ctrl+Z to undo, Ctrl+Shift+Z or Ctrl+Y to
   * redo, Ctrl+C / X / V to copy, cut and paste, Delete to delete the selection.
   */
  override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
    val canvas = canvas ?: return super.onKeyDown(keyCode, event)
    val zoomIn = keyCode == KeyEvent.KEYCODE_ZOOM_IN ||
      (event.isCtrlPressed && (keyCode == KeyEvent.KEYCODE_EQUALS || keyCode == KeyEvent.KEYCODE_PLUS))
    val zoomOut = keyCode == KeyEvent.KEYCODE_ZOOM_OUT ||
      (event.isCtrlPressed && keyCode == KeyEvent.KEYCODE_MINUS)
    if (event.isCtrlPressed) {
      when (keyCode) {
        KeyEvent.KEYCODE_C -> return true.also { canvas.copySelection() }
        KeyEvent.KEYCODE_X -> return true.also { canvas.cutSelection() }
        KeyEvent.KEYCODE_V -> return true.also { canvas.paste() }
        KeyEvent.KEYCODE_D -> return true.also { canvas.duplicateSelection() }
      }
    }
    if (keyCode == KeyEvent.KEYCODE_DEL || keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
      if (canvas.hasSelection) return true.also { canvas.deleteSelection() }
    }
    val undo = event.isCtrlPressed && keyCode == KeyEvent.KEYCODE_Z && !event.isShiftPressed
    val redo = event.isCtrlPressed &&
      (keyCode == KeyEvent.KEYCODE_Y || (keyCode == KeyEvent.KEYCODE_Z && event.isShiftPressed))
    when {
      undo -> canvas.undo()
      redo -> canvas.redo()
      zoomIn -> canvas.zoomBy(KEY_ZOOM_STEP)
      zoomOut -> canvas.zoomBy(1f / KEY_ZOOM_STEP)
      else -> return super.onKeyDown(keyCode, event)
    }
    return true
  }

  /**
   * Performance testing, debug builds only. Opens a throwaway canvas (never saved) filled with
   * fake handwriting: `adb shell am start -n dev.penlab.app/.MainActivity --ei stress_strokes 2000`
   */
  private fun openStressTestIfRequested(): Boolean {
    val stressPages = intent.getIntExtra("stress_pages", 0)
    if (stressPages > 0) {
      // A real, saved notebook full of fake handwriting (in the "Stress tests" folder), to test
      // opening, saving, scrolling and editing a huge file. Works in release builds too.
      val perPage = intent.getIntExtra("stress_per_page", 400)
      io.execute {
        // Only one stress notebook at a time: earlier ones go to the trash.
        notebooks.list().filter { it.folder == "Stress tests" }.forEach { notebooks.delete(it) }
        val made = notebooks.create("Stress $stressPages x $perPage", "Stress tests", NotebookKind.A4, PageStyle.LINED)
        val info = made.copy(pageCount = stressPages)
        writeInfo(info)
        refreshLibrary()
        main.post {
          openNotebook(info)
          val notebook = open ?: return@post
          notebook.canvas.post {
            val layout = notebook.canvas.pageLayout ?: return@post
            val started = SystemClock.uptimeMillis()
            val strokes = notebookStrokes(stressPages, perPage, notebook.canvas.brush, layout)
            Log.i("PenLabPerf", "made ${strokes.size} strokes in ${SystemClock.uptimeMillis() - started} ms")
            notebook.canvas.addStrokes(strokes)
            notebook.loaded = true
            scheduleSave()
          }
        }
      }
      return true
    }
    val count = intent.getIntExtra("stress_strokes", 0)
    // Debug builds: `--ez demo_canvas true` opens the same throwaway canvas, blank, for recording tool demos.
    val demo = DemoHooks.opensDemoCanvas(intent)
    if (count <= 0 && !demo) return false // (a throwaway canvas: never saved, so it is safe in release too)
    val info = NotebookInfo("stress", if (demo) "Demo" else "Stress test", "", NotebookKind.INFINITE, PageStyle.BLANK, 1, emptyList(), 0, 0)
    val canvas = InkCanvasView(this, darkPage = Accent.isDarkPage, imagesDir = notebooks.imagesDir(info))
    // Its search index lives in the cache (thrown away), to time reading many strokes.
    val notebook = OpenNotebook(info, canvas, pages = null, search = HandwritingIndex(File(cacheDir, "stress-search.txt").apply { delete() }))
    open = notebook
    if (demo) return true
    canvas.post {
      canvas.addStrokes(handwritingLikeStrokes(count, canvas.brush, canvas.width.toFloat(), canvas.height.toFloat()))
      reindex(notebook)
    }
    return true
  }

  /**
   * Asks for the panel's fastest mode (120 Hz on supporting tablets) at the current resolution, so the
   * system does not drop to 60 Hz to save power while writing.
   */
  private fun requestHighestRefreshRate() {
    val display = display ?: return
    val current = display.mode
    val fastest =
      display.supportedModes
        .filter {
          it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
        .maxByOrNull { it.refreshRate } ?: return
    window.attributes = window.attributes.apply { preferredDisplayModeId = fastest.modeId }
  }

  /**
   * Seams for the instrumented release QA suite (app/src/androidTest, docs/develop/qa.md). Each one only reads state or
   * calls the same private function a button does; nothing here changes how the app behaves. Main thread, like the UI.
   */
  @androidx.annotation.VisibleForTesting
  internal val qa = QaHooks()

  @androidx.annotation.VisibleForTesting
  internal inner class QaHooks {
    /** Where notebooks are kept right now (the suite proves this is the .qa copy's private folder). */
    val libraryRoot: File get() = location.root
    val libraryIsShared: Boolean get() = location.isShared
    val store: NotebookStore get() = notebooks
    val library: List<NotebookInfo> get() = this@MainActivity.library
    val libraryLoaded: Boolean get() = this@MainActivity.libraryLoaded
    val folders: List<String> get() = this@MainActivity.folders
    val openInfo: NotebookInfo? get() = open?.info
    val openCanvas: InkCanvasView? get() = open?.canvas

    /** The open notebook's saved page has been loaded into its canvas (the pen writes from then on). */
    val openLoaded: Boolean get() = open?.loaded == true
    val openSearch: HandwritingIndex? get() = open?.search
    val projector: dev.penlab.app.projector.ProjectorController get() = this@MainActivity.projector
    val plugins: PluginRegistry get() = this@MainActivity.plugins
    val pluginRows: List<dev.penlab.app.plugins.external.PluginRow> get() = externalPlugins.rows

    fun refreshLibrary() = io.execute { this@MainActivity.refreshLibrary() }

    fun open(info: NotebookInfo) = openNotebook(info)

    fun close() = closeNotebook()

    fun switchTo(info: NotebookInfo) = this@MainActivity.switchTo(info)

    fun save() = this@MainActivity.save()

    fun turnOpen() = turnOpenNotebook()

    fun delete(info: NotebookInfo) = deleteNotebook(info)

    fun restore(info: NotebookInfo) = restoreNotebook(info)

    /** Imports like Library › Import does, on the file thread; [done] gets the new notebook (or null) on the main thread. */
    fun importFile(uri: Uri, fileName: String, folder: String, done: (NotebookInfo?) -> Unit) =
      io.execute {
        val info = this@MainActivity.importFile(uri, fileName, folder)
        this@MainActivity.refreshLibrary()
        main.post { done(info) }
      }

    /** Export PDF without the save picker: the same rendering, into [file]. */
    fun renderPdf(info: NotebookInfo, file: File, dark: Boolean, pages: List<Int>? = null, done: (Boolean) -> Unit) = this@MainActivity.renderPdf(info, file, dark, pages, done)

    fun searchLibrary(query: String, onResults: (SearchGroups) -> Unit) = librarySearch.search(query, library, folders, onResults)

    /** Tool demos on hover: the cell whose card is showing, or null. */
    val toolDemoShown: Int? get() = toolDemos.shownKey

    /** The toolbar cells that have a demo card, by key, with their centres in window pixels (where hover lands). */
    val toolDemoCells: Map<Int, androidx.compose.ui.geometry.Offset>
      get() = if (::toolDock.isInitialized) toolDock.cellCenters.filterKeys { toolDemos.demoFor(it) != null } else emptyMap()

    /** The "Tool demos on hover" setting, as its switch in Settings sets it. */
    fun setToolDemos(on: Boolean) = viewSettings.setToolDemos(on)
  }
}

private const val AUTOSAVE_DELAY_MS = 400L

/** How often a live recording's plugin is checked ([MediaSessions.tick] counts these). */
private const val MEDIA_ALIVE_MS = 1_000L

/** How long after an answered Stop a plugin may take to report the end itself. */
private const val STOP_REPORT_MS = 3_000L

private const val COVER_FILE = "cover.jpg"
private const val DARK_COVER_FILE = "cover-dark.jpg"
private const val MAX_TABS = 3
private const val MAX_RECENT_FILES = 6

/** How much one press of a zoom key zooms. */
private const val KEY_ZOOM_STEP = 1.25f

/** Height of the top floating island row plus its margins when the center bar drops to row 2. */
private val TOP_BUTTONS_HEIGHT = BarHeight + 20.dp

/** Picks a context-aware fallback icon for external plugin rows without custom `@drawable` icons. */
internal fun pluginFallbackIcon(label: String): androidx.compose.ui.graphics.vector.ImageVector {
  val lower = label.lowercase()
  return when {
    "record" in lower || "audio" in lower || "mic" in lower -> PenLabIcons.Microphone
    else -> IdeaIcon
  }
}

/**
 * Horizontal pixel offset for [FileOptionsPopover] inside the top-left chrome column so it
 * anchors cleanly under the `⋮` overflow button instead of under `<`.
 */
internal fun fileOptionsPopoverOffsetPx(pillWidthPx: Int, popoverWidthPx: Int, buttonWidthPx: Int, maxOffsetPx: Int = Int.MAX_VALUE): Int {
  if (pillWidthPx <= 0 || popoverWidthPx <= 0) return 0
  val wanted =
    if (pillWidthPx >= popoverWidthPx) {
      pillWidthPx - popoverWidthPx
    } else {
      (pillWidthPx - buttonWidthPx).coerceAtLeast(0)
    }
  // [maxOffsetPx]: the most it may shift and stay on screen. On a phone the shift under ⋮ pushed the 284 dp
  // popover up to 88 dp past the right edge.
  return wanted.coerceAtMost(maxOffsetPx.coerceAtLeast(0))
}

/** The canvas screen: edge-to-edge paper, 3-island floating top chrome, and customizable toolbar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteScreen(
  canvas: InkCanvasView,
  darkPage: Boolean,
  isPdfNotebook: Boolean,
  notebookInfo: NotebookInfo,
  viewSettings: ViewSettings,
  toolSettings: ToolSettings,
  toolbarConfig: ToolbarConfig,
  dock: ToolDock,
  recentNotebooks: List<NotebookInfo>,
  folders: List<String>,
  folderColors: Map<String, Int>,
  folderColorFor: (String) -> Int?,
  onBack: () -> Unit,
  onSwitchNotebook: (NotebookInfo) -> Unit,
  onRenameNotebook: (String) -> Unit,
  onMoveNotebook: (String) -> Unit,
  onTurnNotebook: (() -> Unit)?,
  onExport: () -> Unit,
  onShare: () -> Unit,
  onSharePage: () -> Unit,
  onOpenSettings: () -> Unit,
  /** Opens Settings straight at "Get plugins" (offered in the More panel while it has no plugin entries). */
  onGetPlugins: () -> Unit,
  onReport: (where: String) -> Unit,
  onInsertImage: () -> Unit,
  onAddFromPdf: () -> Unit,
  /** Plugin page actions for the "more" menu (true) or the lasso menu (false), and running one. */
  pluginActions: (selectionEmpty: Boolean) -> List<PluginRegistry.Entry<PageAction>>,
  /** Plugin screens placed in the toolbar's More panel. */
  moreMenuActions: () -> List<PluginRegistry.Entry<PageAction>>,
  /** Plugin screens with their own button in the top-right bar (e.g. an assistant plugin). */
  topBarActions: () -> List<PluginRegistry.Entry<PageAction>>,
  onPluginAction: (PluginRegistry.Entry<PageAction>) -> Unit,
  /** The media plugins (lecture recording) in use, and the live recording (null when none). */
  mediaEntries: () -> List<PluginRegistry.Entry<ExternalMedia>>,
  mediaSession: MediaSession?,
  /** A plugin screen's work PenLab waits for (its pill), or null; and the pill's stop. */
  backgroundWork: dev.penlab.app.ui.BackgroundWork?,
  onStopBackgroundWork: () -> Unit,
  onMediaStart: (PluginRegistry.Entry<ExternalMedia>) -> Unit,
  /** `start`-less controls: [dev.penlab.sdk.PenLabBridge.MEDIA_PAUSE], MEDIA_RESUME or MEDIA_STOP. */
  onMediaControl: (String) -> Unit,
  /** Plugin status chips (a screen recording, say), oldest first; and what a tap on a button (plugin id, action id), the time and the gear does. */
  pluginStatuses: List<StatusChip>,
  onStatusAction: (String, String) -> Unit,
  onStatusOpen: (String) -> Unit,
  onStatusSettings: (String) -> Unit,
  exportMessage: String?,
  onExportMessageShown: () -> Unit,
  /** "PenLab x is available" from the daily update check, with an Install action (see [UpdateNoticeEffect]). */
  updateNotice: String?,
  onInstallUpdate: () -> Unit,
  onUpdateNoticeShown: () -> Unit,
  onCancelPlugin: (() -> Unit)? = null,
  onPageEdited: () -> Unit,
  search: HandwritingIndex?,
  projector: dev.penlab.app.projector.ProjectorController,
  toolDemos: ToolDemoState,
) {
  // The toolbar's slots, dynamically sized to [toolbarConfig.penCount] pens + utility tools.
  val tools = remember { mutableStateListOf<InkTool>().apply { addAll(toolSettings.loadTools(toolbarConfig.penCount)) } }
  var selected by remember { mutableIntStateOf(toolSettings.selectedIndex.coerceIn(0, tools.lastIndex)) }
  val resources = androidx.compose.ui.platform.LocalResources.current
  val mmPerDp = remember {
    val metrics = resources.displayMetrics
    metrics.density * 25.4f / metrics.xdpi // dp → pixels → millimetres on this screen
  }
  var pageStyle by remember { mutableStateOf(canvas.pageStyle) }
  var rulingMm by remember { mutableFloatStateOf(canvas.rulingMm) }
  var layerState by remember { mutableStateOf(canvas.layers) }
  // Which toolbar panel is open: a tool's index, PAPER_CELL, LAYERS_CELL, INSTRUMENTS_CELL, MORE_CELL, or null.
  var openPanel by remember { mutableStateOf<Int?>(null) }
  var shownPanel by remember { mutableIntStateOf(0) }
  // The pen rings (corner wheel): the pen slot used before the highlighter, which a nib pick returns to,
  // and whether "More options" swapped the rings for the full panel until the panel closes.
  var lastPenIndex by remember { mutableIntStateOf(tools.indexOfFirst { it.kind == InkTool.Kind.PEN }.coerceAtLeast(0)) }
  var ringsAsPanel by remember { mutableStateOf(false) }
  LaunchedEffect(openPanel) { if (openPanel == null) ringsAsPanel = false }
  LaunchedEffect(selected) { if (tools.getOrNull(selected)?.kind == InkTool.Kind.PEN) lastPenIndex = selected }

  var canUndo by remember { mutableStateOf(canvas.canUndo) }
  var canRedo by remember { mutableStateOf(canvas.canRedo) }
  var canClear by remember { mutableStateOf(canvas.canClearCurrentPage) }
  var selectionRect by remember { mutableStateOf<Rect?>(null) }
  var selectionMoreOpen by remember { mutableStateOf(false) }
  // Where the buttons of a plugin result waiting to be kept go; null when there is none.
  var previewAnchors by remember { mutableStateOf<dev.penlab.app.ink.ResultPreviewAnchors?>(null) }
  var hasClipboard by remember { mutableStateOf(canvas.hasClipboard) }
  var pasteMenuAt by remember { mutableStateOf<Offset?>(null) }
  // Page zoom and angle for the right island readout, updated only when whole-number values change.
  var viewZoom by remember { mutableIntStateOf(canvas.zoomPercent) }
  var viewAngle by remember { mutableIntStateOf(Math.round(canvas.angleDegrees)) }

  // Top-chrome popovers (mutually exclusive with each other and with toolbar panels).
  var fileQuickMenuOpen by remember { mutableStateOf(false) }
  var fileOptionsOpen by remember { mutableStateOf(false) }
  var viewPanelOpen by remember { mutableStateOf(false) }
  var pageConfigOpen by remember { mutableStateOf(false) }
  var pageConfigTab by remember { mutableStateOf(if (canvas.pageLayout != null) PageConfigTab.PAGES else PageConfigTab.PAPER) }
  var searchOpen by remember { mutableStateOf(false) }

  // Current-file dialogs triggered from FileQuickMenuPopover.
  var renamingNotebook by remember { mutableStateOf(false) }
  var movingNotebook by remember { mutableStateOf(false) }

  // Full screen: the 3-island top chrome and Android's status bar hide; the tools stay.
  var fullScreen by remember { mutableStateOf(false) }
  // Present mode (projecting in class): only the page and the ink show. Never remembered across
  // launches. The pencil corner button shows or hides the toolbar (a toggle, no timer).
  var present by remember { mutableStateOf(false) }
  var toolsPeeking by remember { mutableStateOf(false) }
  var presentHintVisible by remember { mutableStateOf(false) }
  val chrome = ScreenChrome(fullScreen = fullScreen, present = present, toolsPeeking = toolsPeeking, wheelDocked = dock.side.isCorner)
  // Laser pointer: a switch beside the tools, not a tool slot (never saved, so the pen, eraser... underneath is untouched
  // and "the previous tool comes back" by itself). Available only while someone else sees the page live.
  val screenRecording = rememberScreenRecording()
  // A plugin recording the page counts as being recorded (PageCaptureHost: the screen itself is not).
  val laserAvailable = laserAvailable(present, projector.active, screenRecording || dev.penlab.app.plugins.host.PageCaptureHost.capturing)
  var laserWanted by remember { mutableStateOf(false) }
  val laserOn = nextLaserOn(laserWanted, laserAvailable)
  LaunchedEffect(laserAvailable) { laserWanted = nextLaserOn(laserWanted, laserAvailable) }
  androidx.compose.runtime.SideEffect { canvas.laserActive = laserOn }
  val view = androidx.compose.ui.platform.LocalView.current
  // Present mode and Projector view both keep the screen on: the class is looking at it.
  DisposableEffect(chrome.keepScreenOn || projector.active) {
    val window = (view.context as? android.app.Activity)?.window
    if (chrome.keepScreenOn || projector.active) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
  }
  DisposableEffect(chrome.systemBarsHidden) {
    val window = (view.context as? android.app.Activity)?.window
    val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
    if (chrome.systemBarsHidden) {
      bars?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      bars?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    } else {
      bars?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
    onDispose { bars?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
  }

  // Handwriting search state.
  var searchQuery by remember { mutableStateOf("") }
  var searchHits by remember { mutableStateOf<List<HandwritingIndex.Hit>>(emptyList()) }
  var searchShown by remember { mutableStateOf<Int?>(null) }
  var searchStatus by remember { mutableStateOf(search?.status ?: HandwritingIndex.Status.Ready) }
  fun runSearch() {
    searchHits = search?.search(searchQuery).orEmpty()
    searchShown = searchShown?.let { idx ->
      if (searchHits.isEmpty()) null else dev.penlab.app.ui.clampSearchStepperIndex(idx, searchHits.size)
    }
  }
  var jumpBack by remember { mutableStateOf<Pair<FloatArray, Int>?>(null) }
  fun previewHit(index: Int) {
    val hit = searchHits.getOrNull(index) ?: return
    if (jumpBack == null) jumpBack = canvas.currentView() to canvas.currentPage
    searchShown = index
    canvas.showSearchHit(hit.line.rect)
  }
  fun showHit(index: Int) {
    previewHit(index)
    searchOpen = false
  }
  DisposableEffect(search) {
    search?.onStatus = { status ->
      searchStatus = status
      runSearch()
    }
    onDispose { search?.onStatus = {} }
  }

  var currentPage by remember { mutableIntStateOf(canvas.currentPage) }
  var contentVersion by remember { mutableIntStateOf(0) }
  var rulerOn by remember { mutableStateOf(canvas.rulerVisible) }
  var protractorOn by remember { mutableStateOf(canvas.protractorVisible) }
  var editingText by remember { mutableStateOf<Pair<String?, String>?>(null) }

  // Exact hit regions for the floating top islands and their open popovers:
  // [0] Left pill, [1] Right pill, [2] Left popover, [3] Right popover, [4] the recording pill.
  val topBarBounds = remember { arrayOfNulls<Rect>(5) }
  val pasteMenuBounds = remember { arrayOfNulls<Rect>(1) }
  fun topBarOverlayOpen() =
    fileQuickMenuOpen || fileOptionsOpen || viewPanelOpen || pageConfigOpen || searchOpen
  fun closeTopBarOverlays() {
    fileQuickMenuOpen = false
    fileOptionsOpen = false
    viewPanelOpen = false
    pageConfigOpen = false
    searchOpen = false
    topBarBounds[2] = null
    topBarBounds[3] = null
  }
  fun closeOverlays(topBarToo: Boolean) {
    openPanel = null
    dock.wheelOpen = false
    pasteMenuAt = null
    pasteMenuBounds[0] = null
    selectionMoreOpen = false
    if (topBarToo) closeTopBarOverlays()
  }
  var colorWheelFor by remember { mutableStateOf<Int?>(null) }
  var eyedropperOn by remember { mutableStateOf(false) }
  var renamingLayer by remember { mutableStateOf<Int?>(null) }
  var textPlacementHintVisible by remember { mutableStateOf(false) }
  LaunchedEffect(textPlacementHintVisible) {
    if (textPlacementHintVisible) {
      delay(2800L)
      textPlacementHintVisible = false
    }
  }
  fun openSettings() {
    eyedropperOn = false
    canvas.onColorSampled = null
    closeOverlays(topBarToo = true)
    onOpenSettings()
  }
  fun hidePeekingTools() {
    eyedropperOn = false
    canvas.onColorSampled = null
    toolsPeeking = false
    closeOverlays(topBarToo = true)
    colorWheelFor = null
  }
  fun enterPresent() {
    closeOverlays(topBarToo = true)
    colorWheelFor = null
    renamingLayer = null
    eyedropperOn = false
    canvas.onColorSampled = null
    toolsPeeking = false
    present = true
    presentHintVisible = true
  }
  fun leavePresent() {
    presentHintVisible = false
    hidePeekingTools()
    present = false
  }
  LaunchedEffect(presentHintVisible) {
    if (presentHintVisible) {
      delay(PRESENT_HINT_MS)
      presentHintVisible = false
    }
  }
  // The space the toolbar covers beside the page, as the dock last reported it. Present mode
  // hides the toolbar, so the page may use the whole screen; leaving restores these.
  val dockSides = remember { floatArrayOf(0f, 0f, 0f) } // left, right, bottom
  // Where the page was panned and zoomed to just before Present: leaving puts it back.
  val viewBeforePresent = remember { ViewMemory() }
  DisposableEffect(present) {
    // Order matters: every call below re-clamps the view with the rules in force at that moment.
    canvas.presenting = present // drops the selection on entry, hides the search highlight, lets the page start at the very top
    if (present) {
      viewBeforePresent.keep(canvas.currentView())
      canvas.setSideInsets(0f, 0f)
      canvas.setBottomInset(0f)
      canvas.fitToWidth() // fills the screen
    } else {
      canvas.setSideInsets(dockSides[0], dockSides[1])
      canvas.setBottomInset(dockSides[2])
      viewBeforePresent.take()?.let(canvas::restoreView)
    }
    onDispose { canvas.presenting = false }
  }
  // One Back handler for the note screen, registered after (so ahead of) the leave-notebook one in
  // the parent: overlay first, then a selection, then Present, then full screen; otherwise it is off and Back leaves.
  val anyOverlayOpen =
    openPanel != null || dock.wheelOpen || pasteMenuAt != null || selectionMoreOpen ||
      topBarOverlayOpen() || colorWheelFor != null || eyedropperOn
  BackHandler(enabled = anyOverlayOpen || selectionRect != null || present || fullScreen) {
    when (backAction(anyOverlayOpen, present, fullScreen, selection = selectionRect != null)) {
      BackAction.CLOSE_OVERLAYS -> {
        colorWheelFor?.let { slot -> tools.getOrNull(slot)?.let { toolSettings.addRecentColor(it.paperColor) } }
        eyedropperOn = false
        canvas.onColorSampled = null
        closeOverlays(topBarToo = true)
        colorWheelFor = null
      }
      BackAction.CLEAR_SELECTION -> canvas.clearSelection()
      BackAction.LEAVE_PRESENT -> leavePresent()
      BackAction.LEAVE_FULL_SCREEN -> fullScreen = false
      BackAction.LEAVE_NOTEBOOK -> Unit
    }
  }
  val messages = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  UpdateNoticeEffect(updateNotice, messages, onInstall = onInstallUpdate, onShown = onUpdateNoticeShown)
  LaunchedEffect(exportMessage) {
    showExportMessage(
      message = exportMessage,
      messages = messages,
      actionLabel = if (onCancelPlugin != null) "Cancel" else null,
      onAction = onCancelPlugin,
      onShown = onExportMessageShown,
    )
  }

  fun sendToolsToCanvas() {
    val safeIndex = selected.coerceIn(0, tools.lastIndex)
    if (safeIndex != selected) selected = safeIndex
    canvas.tool = tools[safeIndex]
    val eraser = tools.firstOrNull { it.isEraser }
    if (eraser != null) {
      canvas.eraserRadiusDp = eraser.sizeDp
      canvas.partialErase = eraser.partialErase
    }
    toolSettings.saveTools(tools)
    toolSettings.selectedIndex = safeIndex
  }

  // Live-resize pen slots whenever the user adjusts penCount in Settings.
  LaunchedEffect(toolbarConfig.penCount) {
    val currentPenCount = tools.count { it.kind == InkTool.Kind.PEN }
    if (currentPenCount != toolbarConfig.penCount) {
      val prevTool = tools.getOrNull(selected)
      val resized = toolSettings.resizeTools(tools.toList(), toolbarConfig.penCount)
      tools.clear()
      tools.addAll(resized)
      selected =
        when {
          prevTool == null -> 0
          prevTool.kind == InkTool.Kind.PEN -> selected.coerceIn(0, toolbarConfig.penCount - 1)
          else -> tools.indexOfFirst { it.kind == prevTool.kind }.takeIf { it >= 0 } ?: 0
        }
      if (openPanel != null && openPanel!! >= 0) openPanel = null
      sendToolsToCanvas()
    }
  }

  // This notebook is what a cabled projector shows; the one-time offer comes through the snackbar.
  DisposableEffect(canvas) {
    projector.attach(canvas)
    onDispose { projector.detach(canvas) }
  }
  // ...and what a plugin recording the page draws (PageCaptureHost: it follows whichever notebook is open).
  DisposableEffect(canvas) {
    dev.penlab.app.plugins.host.PageCaptureHost.attach(canvas)
    onDispose { dev.penlab.app.plugins.host.PageCaptureHost.detach(canvas) }
  }
  LaunchedEffect(projector.offerPending) {
    if (projector.offerPending && !present) {
      projector.offerShown()
      val result = messages.showSnackbar("Projector connected", actionLabel = "Show only the page", duration = SnackbarDuration.Long)
      if (result == SnackbarResult.ActionPerformed) projector.begin()
    }
  }
  DisposableEffect(canvas) {
    sendToolsToCanvas()
    pageStyle = canvas.pageStyle
    rulingMm = canvas.rulingMm
    layerState = canvas.layers
    canUndo = canvas.canUndo
    canRedo = canvas.canRedo
    canClear = canvas.canClearCurrentPage
    canvas.onPageStyleChanged = { pageStyle = it }
    canvas.onHistoryChanged = {
      canUndo = canvas.canUndo
      canRedo = canvas.canRedo
      canClear = canvas.canClearCurrentPage
      pageStyle = canvas.pageStyle
      rulingMm = canvas.rulingMm
      contentVersion++
      onPageEdited()
      canvas.requestProjectorPublish() // stroke committed, undo/redo, items, pages, layers, paper: every sink (projector, page capture) redraws
    }
    canvas.onPageTouched = {
      jumpBack = null
      presentHintVisible = false
      closeOverlays(topBarToo = true)
    }
    canvas.onClipboardChanged = { hasClipboard = it }
    canvas.onPasteMenu = { x, y ->
      if (!present) {
        closeOverlays(topBarToo = true)
        pasteMenuAt = Offset(x, y)
      }
    }
    canvas.onCurrentPageChanged = {
      currentPage = it
      canClear = canvas.canClearCurrentPage
    }
    canvas.onTextRequest = { id, existing ->
      textPlacementHintVisible = false
      editingText = id to existing
    }
    canvas.onNotice = { text -> if (!present) scope.launch { messages.currentSnackbarData?.dismiss(); messages.showSnackbar(text, duration = SnackbarDuration.Short) } }
    canvas.onLayersChanged = {
      layerState = canvas.layers
      canClear = canvas.canClearCurrentPage
      onPageEdited() // worth saving
      canvas.requestProjectorPublish()
    }
    canvas.onPicturesUpdated = {
      contentVersion++
      canvas.requestProjectorPublish() // a PDF page finished drawing
    }
    canvas.onViewChanged = { zoom, angle ->
      viewZoom = zoom
      viewAngle = angle
    }
    canvas.onSelectionChanged = { r ->
      selectionRect = r?.let { Rect(it.left, it.top, it.right, it.bottom) }
      if (r == null) selectionMoreOpen = false
    }
    canvas.onResultPreview = { previewAnchors = it }

    onDispose {
      canvas.onPageStyleChanged = {}
      canvas.onHistoryChanged = {}
      canvas.onNotice = {}
      canvas.onPageTouched = {}
      canvas.onSelectionChanged = {}
      canvas.onResultPreview = {}
      previewAnchors = null
      canvas.onClipboardChanged = {}
      canvas.onPasteMenu = { _, _ -> }
      canvas.onViewChanged = { _, _ -> }
      canvas.onCurrentPageChanged = {}
      canvas.onTextRequest = { _, _ -> }
      canvas.onLayersChanged = {}
      canvas.onPicturesUpdated = {}
    }
  }

  fun togglePanel(cell: Int) {
    dock.wheelOpen = false
    if (openPanel == cell) {
      openPanel = null
    } else {
      closeTopBarOverlays()
      pasteMenuAt = null
      shownPanel = cell
      openPanel = cell
    }
  }

  fun clearPageWithUndo() {
    openPanel = null
    if (!canvas.clear()) {
      canClear = canvas.canClearCurrentPage
      return
    }
    scope.launch {
      messages.currentSnackbarData?.dismiss()
      val result = messages.showSnackbar("Page cleared", actionLabel = "Undo", duration = SnackbarDuration.Short)
      if (result == SnackbarResult.ActionPerformed) canvas.undo()
    }
  }

  fun startEyedropper(slot: Int) {
    openPanel = null
    dock.wheelOpen = false
    colorWheelFor = null
    eyedropperOn = true
    canvas.onColorSampled = { sampled ->
      eyedropperOn = false
      if (sampled != null && slot in tools.indices) {
        val color = (sampled and 0x00FFFFFF) or (tools[slot].paperColor and 0xFF000000.toInt())
        tools[slot] = tools[slot].copy(paperColor = color)
        toolSettings.addRecentColor(color)
        sendToolsToCanvas()
      }
    }
  }

  val isPalm = { canvas.isPenWriting }
  // Neutral subtle 1px border (InkColors.pageEdgeOnScreen) prevents harsh bright framing under top chrome.
  canvas.pageEdgeAccent = null

  // Fade top chrome and toolbar smoothly while ColorWheel is open so underlying pills never bleed through.
  val topChromeAlpha by androidx.compose.animation.core.animateFloatAsState(
    targetValue = if (colorWheelFor != null) 0f else 1f,
    animationSpec = Motion.tween(120),
    label = "topChromeAlpha",
  )

  // Measure left, right, and recording floating island widths so DockedToolbar knows the free middle span.
  var leftIslandWidthPx by remember { mutableIntStateOf(0) }
  var rightIslandWidthPx by remember { mutableIntStateOf(0) }
  var mediaPillWidthPx by remember { mutableIntStateOf(0) }
  var optionsPopoverWidthPx by remember { mutableIntStateOf(0) }
  val topBarMediaEntries = mediaEntries().filter { it.capability.placement == MediaPlacement.TOP_BAR }
  val showMediaPill = chrome.mediaPill && (mediaSession != null || (chrome.topBar && topBarMediaEntries.isNotEmpty()))
  val statusChips = if (chrome.pluginStatus) pluginStatuses else emptyList()
  // The recording pill and the plugin status chips share one slot beside the file island (measured together as mediaPillWidthPx).
  val showTopLeftRow = showMediaPill || statusChips.isNotEmpty()

  Box(
    Modifier.fillMaxSize().pointerInput(dock) {
      awaitPointerEventScope {
        while (true) {
          val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
          if (event.type != androidx.compose.ui.input.pointer.PointerEventType.Press) continue
          val at = event.changes.firstOrNull()?.position ?: continue
          if (dock.isOnDock(at)) {
            if (topBarOverlayOpen()) closeTopBarOverlays()
            continue
          }
          if (pasteMenuAt != null && pasteMenuBounds[0]?.contains(at) == true) {
            continue
          }
          val onTopBar = topBarBounds.any { it?.contains(at) == true }
          val somethingOpen = openPanel != null || dock.wheelOpen || pasteMenuAt != null || (!onTopBar && topBarOverlayOpen())
          closeOverlays(topBarToo = !onTopBar)
          if (somethingOpen) canvas.closedSomethingAt = event.changes.first().uptimeMillis
        }
      }
    }
  ) {
    AndroidView(factory = { canvas }, modifier = Modifier.fillMaxSize())

    val density = LocalDensity.current
    val safe = WindowInsets.safeDrawing
    val topStatusInsets =
      if (chrome.systemBarsHidden) WindowInsets.statusBars
      else WindowInsets.statusBarsIgnoringVisibility
    val statusTopPx = topStatusInsets.getTop(density)
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    // Back (sides) and Home (bottom) swipe zones: the corner wheel keeps clear of them.
    val gestureZones = WindowInsets.systemGestures.union(WindowInsets.mandatorySystemGestures)
    val insets =
      with(density) {
        val leftOccupiedDp =
          topRowLeftOccupiedDp(
            filePillWidthDp = leftIslandWidthPx.toDp().value,
            mediaPillVisibleOnTopBar = showTopLeftRow && chrome.topBar,
            mediaPillWidthDp = mediaPillWidthPx.toDp().value,
            gapDp = PenLabSpacing.sm.value,
          ).dp
        DockInsets(
          top = statusTopPx.toDp(),
          bottom = safe.getBottom(density).toDp(),
          left = safe.getLeft(density, layoutDirection).toDp(),
          right = safe.getRight(density, layoutDirection).toDp(),
          topButtons = TOP_BUTTONS_HEIGHT,
          topRowLeftClearance = leftOccupiedDp,
          topRowRightClearance = rightIslandWidthPx.toDp(),
          topChromeVisible = chrome.topBar,
          gestureLeft = gestureZones.getLeft(density, layoutDirection).toDp(),
          gestureRight = gestureZones.getRight(density, layoutDirection).toDp(),
          gestureBottom = gestureZones.getBottom(density).toDp(),
          immersive = chrome.systemBarsHidden,
        )
      }

    // Build ordered DockItems directly from ToolbarConfig.
    val penIndices = tools.indices.filter { tools[it].kind == InkTool.Kind.PEN }
    val eraserIndex = tools.indexOfFirst { it.isEraser }
    val lassoIndex = tools.indexOfFirst { it.isLasso }
    val fillIndex = tools.indexOfFirst { it.isFill }
    val highlighterIndex = tools.indexOfFirst { it.isHighlighter }
    val textIndex = tools.indexOfFirst { it.isText }

    val dockItems = withLaserCell(buildList {
      for (item in toolbarConfig.visibleOrderedItems) {
        when (item) {
          ToolbarItem.PENS -> penIndices.forEach { add(DockItem.Tool(it)) }
          ToolbarItem.ERASER -> if (eraserIndex >= 0) add(DockItem.Tool(eraserIndex))
          ToolbarItem.SELECT -> if (lassoIndex >= 0) add(DockItem.Tool(lassoIndex))
          ToolbarItem.FILL -> if (fillIndex >= 0) add(DockItem.Tool(fillIndex))
          ToolbarItem.TOOLS -> add(DockItem.Instruments)
          ToolbarItem.MORE -> add(DockItem.More)
          ToolbarItem.UNDO_REDO -> {
            add(DockItem.Undo)
            add(DockItem.Redo)
          }
          ToolbarItem.HIGHLIGHTER -> if (highlighterIndex >= 0) add(DockItem.Tool(highlighterIndex))
          ToolbarItem.TEXT -> if (textIndex >= 0) add(DockItem.Tool(textIndex))
          ToolbarItem.LAYERS -> add(DockItem.Layers)
          ToolbarItem.CLEAR -> add(DockItem.Clear)
        }
      }
    }, laserAvailable)

    // Tool demos on hover: what each cell shows and when the card must stay shut. Plain lambdas
    // read when an event arrives (never during drawing); refreshed with each recomposition.
    val demosOn = viewSettings.toolDemos
    androidx.compose.runtime.SideEffect {
      toolDemos.enabled = demosOn
      toolDemos.demoFor = { key -> dockItems.firstOrNull { it.key == key }?.let { ToolDemos.forItem(it, tools) } }
      toolDemos.blocked = { canvas.isPenWriting || dock.dragging || openPanel != null }
    }
    DisposableEffect(canvas) { onDispose { toolDemos.dismiss() } }

    // Toolbar cells a phone-width bar had no room for: they head the More panel (DockOverflowRow).
    var dockOverflow by remember { mutableStateOf(emptyList<DockItem>()) }
    val onDockItem: (DockItem) -> Unit = { item ->
      canvas.onColorSampled = null
      eyedropperOn = false
      closeTopBarOverlays()
      pasteMenuAt = null
      when (item) {
        DockItem.Laser -> {
          laserWanted = laserAfterTap(laserWanted, laserAvailable)
          openPanel = null
          dock.wheelOpen = false
        }
        is DockItem.Tool -> {
          val index = item.index
          if (laserOn) {
            // Any tool ends the laser and is simply the tool in use again (a first tap does not also open its panel).
            laserWanted = false
            selected = index
            openPanel = null
            dock.wheelOpen = false
            sendToolsToCanvas()
          } else if (index == selected) {
            if (!tools[index].isLasso) togglePanel(index)
          } else {
            selected = index
            openPanel = null
            dock.wheelOpen = false
            sendToolsToCanvas()
          }
        }
        DockItem.Undo -> canvas.undo()
        DockItem.Redo -> canvas.redo()
        DockItem.Paper -> {
          dock.wheelOpen = false
          togglePanel(PAPER_CELL)
        }
        DockItem.Layers -> {
          dock.wheelOpen = false
          togglePanel(LAYERS_CELL)
        }
        DockItem.Instruments -> {
          dock.wheelOpen = false
          togglePanel(INSTRUMENTS_CELL)
        }
        DockItem.More -> {
          dock.wheelOpen = false
          togglePanel(MORE_CELL)
        }
        DockItem.Clear -> clearPageWithUndo()
      }
    }

    androidx.compose.runtime.SideEffect {
      canvas.horizontalToolbarSpanPx =
        if (!chrome.toolbar || dock.dragging || dock.side.isVertical || dock.side.isCorner || dock.barBounds.isEmpty) null
        else dock.barBounds.top to dock.barBounds.bottom
    }

    if (chrome.toolbar) DockedToolbar(
      dock = dock,
      items = dockItems,
      tools = tools,
      selectedIndex = if (laserOn) -1 else selected,
      laserOn = laserOn,
      darkPage = darkPage,
      mmPerDp = mmPerDp,
      canUndo = canUndo,
      canRedo = canRedo,
      canClear = canClear,
      onItem = onDockItem,
      isPalm = isPalm,
      scope = scope,
      onDragStart = { closeOverlays(topBarToo = true) },
      insets = insets,
      panelKey = openPanel,
      onSidesCovered = { left, right ->
        dockSides[0] = left
        dockSides[1] = right
        if (!present) canvas.setSideInsets(left, right) // the peeking toolbar overlays the page
      },
      onBottomCovered = { bottom ->
        dockSides[2] = bottom
        if (!present) canvas.setBottomInset(bottom)
      },
      instrumentsActive = rulerOn || protractorOn,
      toolDemos = toolDemos,
      onOverflow = { if (it != dockOverflow) dockOverflow = it },
      modifier = Modifier.fillMaxSize().graphicsLayer { alpha = topChromeAlpha }, // raises itself above other chrome while open (inside DockedToolbar)
      penRings =
        if (ringsAsPanel) null
        else { toolIndex ->
          val ringTool = tools.getOrNull(toolIndex)
          if (ringTool != null) {
            PenRingsMenu(
              dock = dock,
              toolIndex = toolIndex,
              tool = ringTool,
              hasHighlighter = highlighterIndex >= 0,
              darkPage = darkPage,
              mmPerDp = mmPerDp,
              favourites = toolSettings.favourites.getValue(ringTool.kind),
              recentColors = toolSettings.recentColors,
              onChoose = { choice ->
                // Same as the options panel: edit the tool and send it to the canvas. A pick that
                // lands on another tool (the highlighter, or back to the last pen) selects that slot.
                PenRingChoices.resolve(tools, toolIndex, lastPenIndex, choice)?.let { edit ->
                  tools[edit.index] = edit.tool
                  if (edit.index != selected) {
                    selected = edit.index
                    shownPanel = edit.index
                    openPanel = edit.index
                  }
                  sendToolsToCanvas()
                }
              },
              onMoreColors = {
                colorWheelFor = toolIndex
                openPanel = null
                dock.wheelOpen = false
              },
              onMoreOptions = { ringsAsPanel = true },
              onClose = { openPanel = null },
              isPalm = isPalm,
            )
          }
        },
    ) {
      when (shownPanel) {
        MORE_CELL -> {
          MoreToolsPanel(
            canClear = canClear,
            toolbarOverflow =
              if (dockOverflow.isEmpty()) null
              else {
                {
                  dev.penlab.app.ui.DockOverflowRow(
                    items = dockOverflow,
                    tools = tools,
                    selectedIndex = if (laserOn) -1 else selected,
                    darkPage = darkPage,
                    mmPerDp = mmPerDp,
                    instrumentsActive = rulerOn || protractorOn,
                    dock = dock,
                    onItem = onDockItem,
                  )
                }
              },
            onAddFromPdf = {
              openPanel = null
              onAddFromPdf()
            },
            onAddImage = {
              openPanel = null
              onInsertImage()
            },
            onSelectHighlighter = {
              if (highlighterIndex >= 0) {
                selected = highlighterIndex
                sendToolsToCanvas()
                shownPanel = highlighterIndex
                openPanel = highlighterIndex
              } else {
                openPanel = null
              }
            },
            onSelectTextBox = {
              if (textIndex >= 0) {
                selected = textIndex
                sendToolsToCanvas()
                textPlacementHintVisible = true
              }
              openPanel = null
            },
            onOpenLayers = {
              shownPanel = LAYERS_CELL
              openPanel = LAYERS_CELL
            },
            onClearPage = { clearPageWithUndo() },
            onGetPlugins = {
              openPanel = null
              onGetPlugins()
            },
            pluginItems =
              moreMenuActions().map { entry ->
                MenuAction(
                  icon = pluginFallbackIcon(entry.capability.label),
                  label = entry.capability.label,
                  onClick = {
                    openPanel = null
                    onPluginAction(entry)
                  },
                  iconRes = entry.capability.iconRes,
                  iconBitmap = (entry.capability as? HasExternalIcon)?.externalIcon,
                  group = entry.plugin.name,
                )
              } +
                // "Record lecture" (media plugins): a recording at a time, so no entry while one is live.
                mediaEntries().filter { mediaSession == null && it.capability.placement == MediaPlacement.MORE_MENU }.map { entry ->
                  MenuAction(
                    icon = PenLabIcons.Microphone,
                    label = entry.capability.label,
                    onClick = {
                      openPanel = null
                      onMediaStart(entry)
                    },
                    iconBitmap = (entry.capability as? HasExternalIcon)?.externalIcon,
                    group = entry.plugin.name,
                  )
                },
            isPalm = isPalm,
          )
        }
        LAYERS_CELL -> {
          LayersPanel(
            names = layerState.names,
            hidden = layerState.hidden,
            current = layerState.current,
            onSelect = canvas::selectLayer,
            onVisible = canvas::setLayerVisible,
            onRename = { renamingLayer = it },
            onDelete = { index ->
              canvas.deleteLayer(index)
              scope.launch {
                messages.currentSnackbarData?.dismiss()
                val result = messages.showSnackbar("Layer deleted", actionLabel = "Undo", duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) canvas.undo()
              }
            },
            onAdd = canvas::addLayer,
            isPalm = isPalm,
          )
        }
        INSTRUMENTS_CELL -> {
          var rulerAngle by remember { mutableStateOf(canvas.rulerAngle) }
          InstrumentsPanel(
            rulerOn = rulerOn,
            protractorOn = protractorOn,
            onRuler = {
              rulerOn = it
              canvas.rulerVisible = it
              rulerAngle = canvas.rulerAngle
            },
            onProtractor = {
              protractorOn = it
              canvas.protractorVisible = it
            },
            shapeSnappingOn = viewSettings.shapeSnapping,
            onShapeSnapping = viewSettings::setShapeSnapping,
            rulerAngle = rulerAngle,
            onRulerAngle = {
              canvas.setRulerAngle(it)
              rulerAngle = it
            },
            isPalm = isPalm,
          )
        }
        PAPER_CELL -> {
          PaperPanel(
            style = pageStyle,
            darkPage = darkPage,
            onStylePicked = {
              pageStyle = it
              canvas.pageStyle = it
              rulingMm = 0f
              canvas.rulingMm = 0f
            },
            spacingMm = rulingMm,
            onSpacing = {
              rulingMm = it
              canvas.rulingMm = it
            },
            isPdfNotebook = isPdfNotebook,
            showPaperModeToggle = true,
            isPalm = isPalm,
          )
        }
        else -> {
          val panelTool = tools.getOrNull(shownPanel)
          if (panelTool != null) {
            ToolOptionsPanel(
              tool = panelTool,
              darkPage = darkPage,
              onStylePicked = {
                tools[shownPanel] = tools[shownPanel].copy(style = it)
                sendToolsToCanvas()
              },
              onLinePicked = {
                tools[shownPanel] = tools[shownPanel].copy(line = it)
                sendToolsToCanvas()
              },
              onEraseModePicked = {
                tools[shownPanel] = tools[shownPanel].copy(partialErase = it)
                sendToolsToCanvas()
              },
              favourites = toolSettings.favourites.getValue(panelTool.kind),
              mmPerDp = mmPerDp,
              onSizeChanging = {
                tools[shownPanel] = tools[shownPanel].copy(sizeDp = Math.round(it * 10f) / 10f)
                sendToolsToCanvas()
              },
              onSizePicked = {
                tools[shownPanel] = tools[shownPanel].copy(sizeDp = it)
                sendToolsToCanvas()
              },
              onAddFavourite = { toolSettings.addFavourite(panelTool.kind, tools[shownPanel].sizeDp) },
              onRemoveFavourite = { toolSettings.removeFavourite(panelTool.kind, it) },
              onColorPicked = {
                tools[shownPanel] = tools[shownPanel].copy(paperColor = it)
                sendToolsToCanvas()
              },
              onMoreColors = {
                colorWheelFor = shownPanel
                openPanel = null
                dock.wheelOpen = false
              },
              onPickEyedropper = { startEyedropper(shownPanel) },
              isPalm = isPalm,
              eraserVelocityScalingOn = viewSettings.eraserVelocityScaling,
              onEraserVelocityScalingChanged = viewSettings::setEraserVelocityScaling,
              controlsNearBottom = panelControlsNearBottom(dock.side, dock.floatY),
            )
          }
        }
      }
    }

    val railLeft = if (dock.side == DockSide.LEFT) RailWidth + 12.dp else 0.dp
    val railRight = if (dock.side == DockSide.RIGHT) RailWidth + 12.dp else 0.dp
    val selectionTopClearancePx =
      with(density) {
        if (chrome.topBar) statusTopPx + (TOP_BUTTONS_HEIGHT + 4.dp).roundToPx()
        else statusTopPx + 12.dp.roundToPx()
      }
    // The canvas flips the rotate knob below the box when it would sit under the top buttons.
    androidx.compose.runtime.SideEffect { canvas.setTopObstruction(selectionTopClearancePx.toFloat()) }
    // The first page rests just below the islands, so its edge never runs behind them. The status
    // bar counts whether it is showing or not, so the page does not jump when the wheel hides it.
    val pageTopClearancePx =
      with(density) {
        if (chrome.topBar) WindowInsets.statusBarsIgnoringVisibility.getTop(density) + TOP_BUTTONS_HEIGHT.roundToPx()
        else PenLabSpacing.lg.roundToPx()
      }
    androidx.compose.runtime.SideEffect { canvas.setTopChromeClearance(pageTopClearancePx.toFloat()) }
    val selectionBottomClearancePx =
      with(density) {
        safe.getBottom(density) + (if (dock.side == DockSide.BOTTOM) BarHeight + 24.dp else 12.dp).roundToPx()
      }
    val selectionLeftClearancePx = with(density) { safe.getLeft(density, layoutDirection) + (railLeft + 12.dp).roundToPx() }
    val selectionRightClearancePx = with(density) { safe.getRight(density, layoutDirection) + (railRight + 12.dp).roundToPx() }

    // While a plugin result waits for keep or discard, its tick and cross are the only actions on it:
    // the selection bar comes back once it is kept (and never fights the preview's buttons for room).
    val previewShown by remember { derivedStateOf { previewAnchors != null } }
    if (selectionRect != null && chrome.selectionUi && !previewShown) {
      SelectionActions(
        hasClipboard = hasClipboard,
        canFillSelection = selectionRect.let { canvas.selectionHasStrokes },
        moreExpanded = selectionMoreOpen,
        onMoreExpandedChange = { selectionMoreOpen = it },
        onCopy = canvas::copySelection,
        onCut = canvas::cutSelection,
        onPaste = canvas::paste,
        onDuplicate = canvas::duplicateSelection,
        onDelete = canvas::deleteSelection,
        onMirror = canvas::mirrorSelection,
        onFill = {
          canvas.fillSelection(
            tools.firstOrNull { it.isFill }?.paperColor ?: dev.penlab.app.ink.InkTools.fillColors[0].paperColor
          )
        },
        onDeselect = canvas::clearSelection,
        colorChoices =
          dev.penlab.app.ui.swatchesWithCustom(
            dev.penlab.app.ink.InkTools.penColors,
            tools.getOrNull(lastPenIndex)?.takeIf { it.kind == InkTool.Kind.PEN }?.paperColor ?: dev.penlab.app.ink.InkTools.penColors[0].paperColor,
          ),
        darkPage = canvas.darkPage,
        onRecolor = canvas::recolorSelection,
        pluginActions =
          pluginActions(false).map { entry ->
            SelectionPluginAction(
              id = entry.plugin.id,
              label = entry.capability.label,
              onClick = { onPluginAction(entry) },
              iconRes = entry.capability.iconRes,
              iconBitmap = (entry.capability as? HasExternalIcon)?.externalIcon,
              group = entry.plugin.name,
            )
          },
        isPalm = isPalm,
        modifier =
          Modifier
            .zIndex(2.2f)
            .besideSelection(
              rect = { selectionRect },
              topClearancePx = selectionTopClearancePx,
              bottomClearancePx = selectionBottomClearancePx,
              leftClearancePx = selectionLeftClearancePx,
              rightClearancePx = selectionRightClearancePx,
            ),
      )
    }
    if (previewShown && selectionRect != null && chrome.selectionUi) {
      ResultPreviewControls(
        anchors = { previewAnchors },
        onKeep = canvas::keepResult,
        onDiscard = canvas::discardResult,
        onReplaceChange = canvas::setReplaceSource,
        isPalm = isPalm,
        leftClearancePx = selectionLeftClearancePx,
        topClearancePx = selectionTopClearancePx,
        rightClearancePx = selectionRightClearancePx,
        bottomClearancePx = selectionBottomClearancePx,
        modifier = Modifier.zIndex(2.2f),
      )
    }
    pasteMenuAt?.takeIf { chrome.selectionUi }?.let { point ->
      PasteMenu(
        onPaste = {
          canvas.pasteAtHeldPoint()
          pasteMenuAt = null
          pasteMenuBounds[0] = null
        },
        onClear = {
          canvas.clearClipboard()
          pasteMenuAt = null
          pasteMenuBounds[0] = null
        },
        isPalm = isPalm,
        modifier =
          Modifier
            .zIndex(2.2f)
            .besideSelection(
              rect = { Rect(point, point) },
              topClearancePx = selectionTopClearancePx,
              bottomClearancePx = selectionBottomClearancePx,
              leftClearancePx = selectionLeftClearancePx,
              rightClearancePx = selectionRightClearancePx,
            )
            .onGloballyPositioned { pasteMenuBounds[0] = it.boundsInRoot() },
      )
    }
    if (
      shouldShowFloatingPastePill(
        selectionUiVisible = chrome.selectionUi,
        hasClipboard = hasClipboard,
        hasSelection = selectionRect != null,
        pasteMenuOpen = pasteMenuAt != null,
        isLassoSelected = tools.getOrNull(selected)?.isLasso == true,
      )
    ) {
      PasteMenu(
        onPaste = canvas::paste,
        onClear = canvas::clearClipboard,
        isPalm = isPalm,
        modifier =
          Modifier
            .align(Alignment.TopCenter)
            .zIndex(2f)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = if (chrome.topBar) TOP_BUTTONS_HEIGHT + PenLabSpacing.xs else PenLabSpacing.md),
      )
    }

    val topChromeZ = if (topBarOverlayOpen()) 3f else 2f

    // Phones: what of the top bar fits, and how much room the file title gets (see TopChromeFit).
    val windowWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
    val chromeFit = dev.penlab.app.ui.topChromeFit(windowWidthDp)
    val topSidePadDp = topChromeHorizontalPaddingDp(PenLabSpacing.md.value, dock.side)
    // The islands keep clear of a cutout or the 3-button nav bar at the sides (phone landscape).
    val topSideInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val titleMaxDp =
      with(density) {
        val sides = (topSideInsets.getLeft(density, layoutDirection) + topSideInsets.getRight(density, layoutDirection)).toDp().value
        val beside = if (showTopLeftRow && mediaPillWidthPx > 0) mediaPillWidthPx.toDp().value + PenLabSpacing.sm.value else 0f
        dev.penlab.app.ui.fileTitleMaxWidthDp(
          rowWidthDp = windowWidthDp - 2 * topSidePadDp - sides,
          rightIslandDp = rightIslandWidthPx.toDp().value,
          besideDp = beside,
          gapDp = PenLabSpacing.sm.value,
        )
      }

    if (chrome.topBar) {
      // ---- Left Floating Island + Popovers ----
      Column(
        modifier =
          Modifier
            .align(Alignment.TopStart)
            .zIndex(topChromeZ)
            .graphicsLayer { alpha = topChromeAlpha }
            .windowInsetsPadding(topStatusInsets)
            .windowInsetsPadding(topSideInsets)
            .padding(top = PenLabSpacing.md, start = topChromeHorizontalPaddingDp(PenLabSpacing.md.value, dock.side).dp),
        horizontalAlignment = Alignment.Start,
      ) {
        FileChromePill(
          title = notebookInfo.title,
          folder = notebookInfo.folder,
          quickMenuOpen = fileQuickMenuOpen,
          optionsOpen = fileOptionsOpen,
          onBack = onBack,
          onToggleQuickMenu = {
            val next = !fileQuickMenuOpen
            closeOverlays(topBarToo = true)
            fileQuickMenuOpen = next
          },
          onToggleOptions = {
            val next = !fileOptionsOpen
            closeOverlays(topBarToo = true)
            fileOptionsOpen = next
          },
          isPalm = isPalm,
          isPdfNotebook = isPdfNotebook,
          titleMaxWidth = titleMaxDp.dp,
          modifier =
            Modifier
              .onSizeChanged { leftIslandWidthPx = it.width }
              .onGloballyPositioned { topBarBounds[0] = it.boundsInRoot() },
        )

        if (fileQuickMenuOpen) {
          Spacer(Modifier.height(PenLabSpacing.sm))
          FileQuickMenuPopover(
            current = notebookInfo,
            recentNotebooks = recentNotebooks,
            folderColorFor = folderColorFor,
            onSwitchNotebook = { target ->
              closeOverlays(topBarToo = true)
              onSwitchNotebook(target)
            },
            onRename = {
              closeOverlays(topBarToo = true)
              renamingNotebook = true
            },
            onMoveToFolder = {
              closeOverlays(topBarToo = true)
              movingNotebook = true
            },
            onTurnOrientation = onTurnNotebook?.let { turn ->
              {
                closeOverlays(topBarToo = true)
                turn()
              }
            },
            isPalm = isPalm,
            modifier = Modifier.onGloballyPositioned { topBarBounds[2] = it.boundsInRoot() },
          )
        } else if (fileOptionsOpen) {
          Spacer(Modifier.height(PenLabSpacing.sm))
          FileOptionsPopover(
            onExportPdf = {
              closeOverlays(topBarToo = true)
              onExport()
            },
            onShare = {
              closeOverlays(topBarToo = true)
              onShare()
            },
            thisPage = canvas.pageLayout?.takeIf { it.count > 1 }?.let { canvas.currentPage + 1 },
            onSharePage = {
              closeOverlays(topBarToo = true)
              onSharePage()
            },
            onPresentMode = {
              enterPresent()
            },
            projectorActive = if (projector.available) projector.active else null,
            onProjectorView = {
              closeOverlays(topBarToo = true)
              projector.toggle()
            },
            projectorPaper = viewSettings.projectorPaper,
            onProjectorPaper = {
              // Stays open so the change can be seen on the projector; one tap moves to the next choice.
              val all = dev.penlab.app.projector.ProjectorPaper.entries
              viewSettings.setProjectorPaper(all[(viewSettings.projectorPaper.ordinal + 1) % all.size])
            },
            onOpenSettings = ::openSettings,
            onSearch =
              if (chromeFit == dev.penlab.app.ui.TopChromeFit.NARROW && search != null) {
                {
                  closeOverlays(topBarToo = true)
                  searchOpen = true
                  runSearch()
                }
              } else {
                null
              },
            onReportBugs = {
              closeOverlays(topBarToo = true)
              val page = if (canvas.pageLayout != null) ", page ${currentPage + 1}" else ""
              onReport("${notebookInfo.title}$page")
            },
            pluginActions =
              pluginActions(true).map { entry ->
                MenuAction(
                  icon = pluginFallbackIcon(entry.capability.label),
                  label = entry.capability.label,
                  onClick = {
                    closeOverlays(topBarToo = true)
                    onPluginAction(entry)
                  },
                  iconRes = entry.capability.iconRes,
                  iconBitmap = (entry.capability as? HasExternalIcon)?.externalIcon,
                  group = entry.plugin.name,
                )
              } +
                mediaEntries().filter { mediaSession == null && it.capability.placement == MediaPlacement.FILE_MENU }.map { entry ->
                  MenuAction(
                    icon = PenLabIcons.Microphone,
                    label = entry.capability.label,
                    onClick = {
                      closeOverlays(topBarToo = true)
                      onMediaStart(entry)
                    },
                    iconBitmap = (entry.capability as? HasExternalIcon)?.externalIcon,
                    group = entry.plugin.name,
                  )
                },
            isPalm = isPalm,
            modifier =
              Modifier
                .onSizeChanged { optionsPopoverWidthPx = it.width }
                .offset {
                  val buttonW = with(density) { 48.dp.roundToPx() }
                  // Keep the popover on screen: the window less both side margins, the side insets and its width.
                  val maxShift =
                    with(density) {
                      (windowWidthDp.dp - (2 * topSidePadDp).dp).roundToPx() -
                        topSideInsets.getLeft(density, layoutDirection) - topSideInsets.getRight(density, layoutDirection) - optionsPopoverWidthPx
                    }
                  IntOffset(fileOptionsPopoverOffsetPx(leftIslandWidthPx, optionsPopoverWidthPx, buttonW, maxShift), 0)
                }
                .onGloballyPositioned { topBarBounds[2] = it.boundsInRoot() },
          )
        }
      }

      // ---- Right Floating Island + Popovers ----
      val layout = canvas.pageLayout
      val isPaged = layout != null
      val pageCount = if (layout != null) contentVersion.let { layout.count } else 1
      Column(
        modifier =
          Modifier
            .align(Alignment.TopEnd)
            .zIndex(topChromeZ)
            .graphicsLayer { alpha = topChromeAlpha }
            .windowInsetsPadding(topStatusInsets)
            .windowInsetsPadding(topSideInsets)
            // Search results stop above the keyboard (edge-to-edge: the window no longer shrinks for it).
            .windowInsetsPadding(WindowInsets.ime.only(WindowInsetsSides.Bottom))
            .padding(top = PenLabSpacing.md, end = topChromeHorizontalPaddingDp(PenLabSpacing.md.value, dock.side).dp),
        horizontalAlignment = Alignment.End,
      ) {
        PageConfigChromePill(
          searchAvailable = search != null,
          searchOpen = searchOpen,
          zoomPercent = { viewZoom },
          viewLocked = viewSettings.zoomLocked || viewSettings.rotationLocked,
          viewPanelOpen = viewPanelOpen,
          isPaged = isPaged,
          currentPage = { currentPage },
          pageCount = pageCount,
          pageConfigOpen = pageConfigOpen,
          onToggleSearch = {
            val next = !searchOpen
            closeOverlays(topBarToo = true)
            searchOpen = next
            if (next) runSearch()
          },
          onZoomOut = {
            canvas.setView(zoom = stepZoomOut(viewZoom) / 100f)
          },
          onToggleViewPanel = {
            val next = !viewPanelOpen
            closeOverlays(topBarToo = true)
            viewPanelOpen = next
          },
          onZoomIn = {
            canvas.setView(zoom = stepZoomIn(viewZoom) / 100f)
          },
          onEnterFullScreen = {
            closeOverlays(topBarToo = true)
            fullScreen = true
          },
          onTogglePageConfig = {
            val next = !pageConfigOpen
            closeOverlays(topBarToo = true)
            pageConfigOpen = next
          },
          pluginButtons =
            topBarActions().map { entry ->
              dev.penlab.app.ui.ChromePluginButton(entry.capability.label, (entry.capability as? HasExternalIcon)?.externalIcon) {
                closeOverlays(topBarToo = true)
                onPluginAction(entry)
              }
            },
          isPalm = isPalm,
          fit = chromeFit,
          modifier =
            Modifier
              .onSizeChanged { rightIslandWidthPx = it.width }
              .onGloballyPositioned { topBarBounds[1] = it.boundsInRoot() },
        )

        if (searchOpen) {
          Spacer(Modifier.height(PenLabSpacing.sm))
          SearchPanel(
            query = searchQuery,
            onQueryChange = {
              searchQuery = it
              searchShown = null
              runSearch()
            },
            hits = searchHits,
            status = searchStatus,
            paged = isPaged,
            onOpen = ::showHit,
            activeIndex = searchShown,
            onStepHit = ::previewHit,
            isPalm = isPalm,
            modifier = Modifier.onGloballyPositioned { topBarBounds[3] = it.boundsInRoot() },
          )
        } else if (viewPanelOpen) {
          Spacer(Modifier.height(PenLabSpacing.sm))
          ViewPanel(
            settings = viewSettings,
            zoomPercent = viewZoom,
            angleDegrees = viewAngle,
            onZoomPreset = { canvas.setView(zoom = it / 100f) },
            onAnglePreset = { canvas.setView(angleDegrees = it.toFloat()) },
            isPaged = isPaged,
            onFitOrHome = {
              closeOverlays(topBarToo = true)
              if (isPaged) canvas.fitToWidth() else canvas.goHome()
            },
            onOpenSettings = ::openSettings,
            onFullScreen =
              if (chromeFit != dev.penlab.app.ui.TopChromeFit.FULL) {
                {
                  closeOverlays(topBarToo = true)
                  fullScreen = true
                }
              } else {
                null
              },
            isPalm = isPalm,
            modifier = Modifier.onGloballyPositioned { topBarBounds[3] = it.boundsInRoot() },
          )
        } else if (pageConfigOpen) {
          Spacer(Modifier.height(PenLabSpacing.sm))
          PageConfigPopover(
            isPaged = isPaged,
            isPdfNotebook = isPdfNotebook,
            selectedTab = pageConfigTab,
            onSelectTab = { pageConfigTab = it },
            pageCount = pageCount,
            currentPage = currentPage,
            bookmarks = layout?.let { contentVersion.let { layout.bookmarks } }.orEmpty(),
            contentVersion = contentVersion,
            thumbnail = canvas::pageThumbnail,
            pageAspect = layout?.let { thumbnailAspect(it.pageWidth, it.pageHeight) } ?: A4_PORTRAIT_ASPECT,
            onJumpPage = {
              if (jumpBack == null) jumpBack = canvas.currentView() to currentPage
              canvas.scrollToPage(it)
              pageConfigOpen = false
              topBarBounds[3] = null
            },
            onToggleBookmark = canvas::toggleBookmark,
            onInsertPage = canvas::insertPage,
            onDeletePage = canvas::deletePage,
            pageStyle = pageStyle,
            darkPage = darkPage,
            rulingMm = rulingMm,
            onStylePicked = {
              pageStyle = it
              canvas.pageStyle = it
              rulingMm = 0f
              canvas.rulingMm = 0f
            },
            onSpacing = {
              rulingMm = it
              canvas.rulingMm = it
            },
            layerNames = layerState.names,
            hiddenLayers = layerState.hidden,
            currentLayer = layerState.current,
            onSelectLayer = canvas::selectLayer,
            onLayerVisible = canvas::setLayerVisible,
            onRenameLayer = { renamingLayer = it },
            onDeleteLayer = { index ->
              canvas.deleteLayer(index)
              scope.launch {
                messages.currentSnackbarData?.dismiss()
                val result = messages.showSnackbar("Layer deleted", actionLabel = "Undo", duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) canvas.undo()
              }
            },
            onAddLayer = canvas::addLayer,
            isPalm = isPalm,
            modifier = Modifier.onGloballyPositioned { topBarBounds[3] = it.boundsInRoot() },
          )
        } else {
          searchShown?.let { shown ->
            Spacer(Modifier.height(PenLabSpacing.sm))
            SearchStepper(
              index = shown,
              count = searchHits.size,
              onStep = ::showHit,
              onClose = {
                searchShown = null
                topBarBounds[3] = null
              },
              isPalm = isPalm,
              modifier = Modifier.onGloballyPositioned { topBarBounds[3] = it.boundsInRoot() },
            )
          }
        }
      }
    } else {
      for (i in 0..3) topBarBounds[i] = null // [4], the recording pill, stays: it is shown in full screen too
    }

    // ---- Recording pill (lecture recording plugin) and plugin status chips: inline beside the left island on the top row; they stay in
    // full screen; in Present the pill hides and the chips show only with the peeking tools (ScreenChrome.pluginStatus) ----
    if (showTopLeftRow) {
      DisposableEffect(Unit) {
        onDispose {
          topBarBounds[4] = null
          mediaPillWidthPx = 0
        }
      }
      val startPad =
        if (chrome.topBar) {
          topChromeHorizontalPaddingDp(PenLabSpacing.md.value, dock.side).dp +
            with(density) { leftIslandWidthPx.toDp() } +
            PenLabSpacing.sm
        } else {
          PenLabSpacing.md + railLeft
        }
      Box(
        Modifier
          .align(Alignment.TopStart)
          .zIndex(2f)
          .graphicsLayer { alpha = topChromeAlpha }
          .windowInsetsPadding(topStatusInsets)
          .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
          .padding(top = PenLabSpacing.md, start = startPad)
          .onSizeChanged { mediaPillWidthPx = it.width }
          .onGloballyPositioned { topBarBounds[4] = it.boundsInRoot() },
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
          val live = mediaSession
          if (showMediaPill && live != null) {
            RecordingPill(
              paused = live.paused,
              elapsedMs = { dev.penlab.app.plugins.host.MediaHost.sessions.elapsedMs() },
              level = { dev.penlab.app.plugins.host.MediaHost.sessions.level },
              onPauseOrResume = { onMediaControl(if (live.paused) dev.penlab.sdk.PenLabBridge.MEDIA_RESUME else dev.penlab.sdk.PenLabBridge.MEDIA_PAUSE) },
              onStop = { onMediaControl(dev.penlab.sdk.PenLabBridge.MEDIA_STOP) },
              isPalm = isPalm,
            )
          } else if (showMediaPill) {
            topBarMediaEntries.firstOrNull()?.let { entry ->
              RecordLectureButton(label = entry.capability.label, onClick = { onMediaStart(entry) }, isPalm = isPalm)
            }
          }
          for (chip in statusChips) {
            key(chip.pluginId) {
              dev.penlab.app.ui.PluginStatusChip(
                pluginName = chip.pluginName,
                status = chip.status,
                onOpen = if (chip.canOpen) ({ closeOverlays(topBarToo = true); onStatusOpen(chip.pluginId) }) else null,
                onAction = { action -> onStatusAction(chip.pluginId, action) },
                onSettings = if (chip.hasSettings) ({ closeOverlays(topBarToo = true); onStatusSettings(chip.pluginId) }) else null,
                isPalm = isPalm,
              )
            }
          }
        }
      }
    }
    backgroundWork?.let { work ->
      // Top centre, between the islands, where a plugin screen's own working pill sat.
      dev.penlab.app.ui.WorkPill(
        work = work,
        onStop = onStopBackgroundWork,
        isPalm = isPalm,
        modifier =
          Modifier
            .align(Alignment.TopCenter)
            .zIndex(2f)
            .graphicsLayer { alpha = topChromeAlpha }
            .windowInsetsPadding(topStatusInsets)
            // On a phone there is no gap between the islands: the pill goes on the row below them.
            .padding(top = if (chrome.topBar && windowWidthDp < dev.penlab.app.ui.TOP_CHROME_COMPACT_BELOW_DP) TOP_BUTTONS_HEIGHT + PenLabSpacing.sm else PenLabSpacing.md),
      )
    }
    jumpBack?.takeIf { chrome.messages }?.let { (view, page) ->
      val label = if (canvas.pageLayout != null) "Back to page ${page + 1}" else "Back to where I was"
      Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 20.dp)) {
        dev.penlab.app.ui.ToolbarMessage(label, "Go", onAction = {
          canvas.restoreView(view)
          jumpBack = null
        })
      }
    }
    if (chrome.leaveFullScreenButton) {
      // Subtle floating exit pill tucked in the top-right safe area.
      PenLabChromePill(
        isPalm = isPalm,
        contentPadding = PaddingValues(0.dp),
        modifier =
          Modifier
            .align(Alignment.TopEnd)
            .zIndex(3f)
            .windowInsetsPadding(topStatusInsets)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(top = PenLabSpacing.md, end = topChromeHorizontalPaddingDp(PenLabSpacing.md.value, dock.side).dp)
            .graphicsLayer { alpha = FULLSCREEN_EXIT_ALPHA },
      ) {
        PenLabIconButton(
          icon = PenLabIcons.FullScreenExit,
          contentDescription = "Leave full screen",
          onClick = { fullScreen = false },
        )
      }
    }
    if (chrome.presentButtons) {
      // Whisper-quiet translucent Present mode corner pill anchored bottom-right out of the writing center.
      val presentPillAlphaAnim by animateFloatAsState(
        targetValue = presentPillAlpha(toolsPeeking),
        animationSpec = Motion.tween(160),
        label = "presentPillAlpha",
      )
      val (presentEndDp, presentBottomDp) =
        presentCornerPillMarginsDp(
          baseDp = PenLabSpacing.lg.value,
          toolsPeeking = toolsPeeking,
          side = dock.side,
          railClearanceDp = (RailWidth + 12.dp).value,
          bottomBarClearanceDp = (BarHeight + 12.dp).value,
        )
      PenLabChromePill(
        isPalm = isPalm,
        contentPadding = PaddingValues(horizontal = 2.dp),
        modifier =
          Modifier
            .align(Alignment.BottomEnd)
            .zIndex(3f)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(end = presentEndDp.dp, bottom = presentBottomDp.dp)
            .graphicsLayer { alpha = presentPillAlphaAnim },
      ) {
        PenLabIconButton(
          icon = PenLabIcons.PenTools,
          contentDescription = if (toolsPeeking) "Hide pen tools" else "Show pen tools",
          selected = toolsPeeking,
          onClick = {
            presentHintVisible = false
            if (toolsPeeking) hidePeekingTools() else toolsPeeking = true
          },
        )
        Box(
          Modifier
            .width(1.dp)
            .height(20.dp)
            .background(androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant),
        )
        PenLabIconButton(
          icon = PenLabIcons.Close,
          contentDescription = "Exit present mode",
          onClick = { leavePresent() },
        )
      }

      AnimatedVisibility(
        visible = presentHintVisible,
        enter = fadeIn(Motion.tween(180)),
        exit = fadeOut(Motion.tween(140)),
        modifier =
          Modifier
            .align(Alignment.BottomCenter)
            .zIndex(2.5f)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 20.dp),
      ) {
        ToolbarMessage(
          message = PRESENT_HINT_MESSAGE,
          actionLabel = null,
          onAction = {},
          modifier = Modifier.ignorePalm(isPalm),
        )
      }
    }
    // Locks and input toggles are kept in settings; the canvas reads its own copy for speed.
    canvas.zoomLocked = viewSettings.zoomLocked
    canvas.rotationLocked = viewSettings.rotationLocked
    canvas.shapeSnappingEnabled = viewSettings.shapeSnapping
    canvas.pressureSensitivity = viewSettings.pressureSensitivity
    canvas.projectorPaper = viewSettings.projectorPaper
    canvas.strokeSmoothing = viewSettings.strokeSmoothing
    canvas.eraserVelocityScalingEnabled = viewSettings.eraserVelocityScaling

    colorWheelFor?.let { slot ->
      val tool = tools.getOrNull(slot)
      if (tool != null) {
        // Above the dock and the top islands (z 3 at most) so it takes every tap in its area.
        Box(Modifier.fillMaxSize().zIndex(4f)) {
          ColorWheel(
            initial = tool.paperColor,
            darkPage = darkPage,
            recent = toolSettings.recentColors,
            onPicked = { color, done ->
              tools[slot] = tools[slot].copy(paperColor = color)
              sendToolsToCanvas()
              if (done) {
                toolSettings.addRecentColor(color)
                colorWheelFor = null
              }
            },
            onEyedropper = { startEyedropper(slot) },
            onDismiss = {
              toolSettings.addRecentColor(tools[slot].paperColor)
              colorWheelFor = null
            },
            hub = if (dock.side.isCorner) dock.wheelHub else null,
          )
        }
      }
    }

    if (eyedropperOn) {
      if (chrome.toolbar) ToolbarMessage(
        "Tap ink on the page to take its colour",
        "Cancel",
        onAction = {
          canvas.onColorSampled = null
          eyedropperOn = false
        },
        modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 72.dp),
      )
    }

    AnimatedVisibility(
      visible = textPlacementHintVisible && !eyedropperOn && editingText == null,
      enter = fadeIn(Motion.tween(180)),
      exit = fadeOut(Motion.tween(140)),
      modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 72.dp).zIndex(2.5f),
    ) {
      ToolbarMessage(
        message = "Tap anywhere on the page to add a text box",
        actionLabel = null,
        onAction = {},
        modifier = Modifier.ignorePalm(isPalm),
      )
    }

    if (renamingNotebook) {
      RenameDialog(
        title = "Rename notebook",
        initial = notebookInfo.title,
        onDismiss = { renamingNotebook = false },
        onDone = { title ->
          renamingNotebook = false
          onRenameNotebook(title)
        },
      )
    }

    if (movingNotebook) {
      MoveToFolderDialog(
        itemName = notebookInfo.title,
        current = notebookInfo.folder,
        folders = folders,
        folderColors = folderColors,
        onDismiss = { movingNotebook = false },
        onMove = { folder ->
          movingNotebook = false
          onMoveNotebook(folder)
        },
      )
    }

    renamingLayer?.let { index ->
      RenameDialog(
        title = "Rename layer",
        initial = layerState.names.getOrElse(index) { "" },
        onDismiss = { renamingLayer = null },
        onDone = { name ->
          canvas.renameLayer(index, name)
          renamingLayer = null
        },
      )
    }

    editingText?.let { (id, existing) ->
      TextBoxDialog(
        initial = existing,
        isNew = id == null,
        onDismiss = { editingText = null },
        onDone = { text ->
          canvas.commitText(id, text)
          editingText = null
        },
      )
    }

    SnackbarHost(
      hostState = messages,
      modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = PenLabSpacing.lg),
    ) { data ->
      if (chrome.messages) ToolbarMessage(data.visuals.message, data.visuals.actionLabel, onAction = data::performAction)
    }
  }
}

/**
 * Shows the daily update check's [notice] as a message with an Install action, once. Used by both the
 * library and the notebook screen (only one is on screen at a time); when the screen changes before
 * the message ran out, the notice is still pending and the next screen shows it.
 */
@Composable
private fun UpdateNoticeEffect(notice: String?, messages: SnackbarHostState, onInstall: () -> Unit, onShown: () -> Unit) {
  LaunchedEffect(notice) {
    if (notice == null) return@LaunchedEffect
    val result = messages.showSnackbar(notice, actionLabel = "Install", duration = SnackbarDuration.Long)
    if (result == SnackbarResult.ActionPerformed) onInstall()
    onShown()
  }
}

/**
 * Places the selection or paste pill centred above its box, or flips below when there is no room
 * under the top chrome, always clamped inside the safe window bounds. The rectangle is read here,
 * in layout, so following a pan does not re-run the screen's composition.
 */
private fun Modifier.besideSelection(
  rect: () -> Rect?,
  topClearancePx: Int = 0,
  bottomClearancePx: Int = 0,
  leftClearancePx: Int = 0,
  rightClearancePx: Int = 0,
): Modifier = layout { measurable, constraints ->
  val horizontalMargin = 16.dp.roundToPx()
  val maxBarWidth =
    (constraints.maxWidth - leftClearancePx - rightClearancePx - horizontalMargin)
      .coerceIn(minOf(constraints.maxWidth, 240.dp.roundToPx()), constraints.maxWidth.coerceAtLeast(1))
  val buttons = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = maxBarWidth))
  layout(constraints.maxWidth, constraints.maxHeight) {
    val r = rect() ?: return@layout
    val gap = SELECTION_BAR_GAP_DP.dp.roundToPx()
    val placed =
      placeSelectionBar(
        selectionLeft = r.left,
        selectionTop = r.top,
        selectionRight = r.right,
        selectionBottom = r.bottom,
        barWidth = buttons.width,
        barHeight = buttons.height,
        containerWidth = constraints.maxWidth,
        containerHeight = constraints.maxHeight,
        gapPx = gap,
        topClearancePx = topClearancePx,
        bottomClearancePx = bottomClearancePx,
        leftClearancePx = leftClearancePx,
        rightClearancePx = rightClearancePx,
        horizontalMarginPx = 8.dp.roundToPx(),
      )
    buttons.place(placed.x, placed.y)
  }
}

/** In the message about a recorder whose process ended; that one stays until OK. */
private const val RECORDER_GONE = "stopped answering"

/**
 * Shows an export message, and clears it only after it has been seen. (Clearing it first changed
 * the effect's key, which cancelled the snackbar at once: no export message ever appeared.)
 * "Preparing…" stays up until the next message replaces it.
 */
private suspend fun showExportMessage(
  message: String?,
  messages: SnackbarHostState,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
  onShown: () -> Unit,
) {
  if (message == null) {
    messages.currentSnackbarData?.dismiss()
    return
  }
  val waiting = message.startsWith("Preparing") || message.startsWith("Running")
  // Somebody who is writing would miss a message that goes by itself, and lose the rest of the lecture.
  val untilOk = message.contains(RECORDER_GONE)
  val action = if (waiting && onAction != null) actionLabel else if (untilOk) "OK" else null
  messages.currentSnackbarData?.dismiss()
  val result =
    messages.showSnackbar(
      message = message,
      actionLabel = action,
      duration = if (waiting || untilOk) SnackbarDuration.Indefinite else SnackbarDuration.Short,
    )
  if (result == SnackbarResult.ActionPerformed && !untilOk) {
    onAction?.invoke()
  } else {
    onShown()
  }
}

/** What an export or share still has to ask: the look of a dark note, and the pages unless [pages] is set already. */
private class ExportQuestion(
  val info: NotebookInfo,
  val share: Boolean,
  val askLook: Boolean,
  val pages: List<Int>?,
  val pageCount: Int,
  val currentPage: Int?,
)

/** How long an exported file stays for the app it was shared with. */
private const val EXPORT_KEEP_MS = 30 * 60_000L
