package dev.penlab.app.ui

import android.content.Context
import android.view.MotionEvent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.penlab.app.ink.PressureSensitivity
import dev.penlab.app.ink.StrokeSmoothing
import dev.penlab.app.ink.pressureSensitivityFromStorage
import dev.penlab.app.ink.strokeSmoothingFromStorage
import dev.penlab.app.projector.ProjectorPaper
import dev.penlab.app.projector.projectorPaperFromStorage
import dev.penlab.app.ui.theme.PageThemeMode

/**
 * The page-view presets and locks, kept between launches (Android's SharedPreferences: a small
 * key-value file in the app's private storage).
 *
 * Zoom presets are percentages, rotation presets degrees. The user can add the current view as a
 * preset and remove presets they do not want.
 */
@Stable
class ViewSettings(context: Context) {
  private val prefs = context.getSharedPreferences("view", Context.MODE_PRIVATE)

  var zoomPresets by mutableStateOf(readList(KEY_ZOOMS, listOf(50, 100, 200)))
    private set

  var anglePresets by mutableStateOf(readList(KEY_ANGLES, listOf(0, 90, -90)))
    private set

  var zoomLocked by mutableStateOf(prefs.getBoolean(KEY_ZOOM_LOCK, false))
    private set

  var rotationLocked by mutableStateOf(prefs.getBoolean(KEY_ROTATION_LOCK, false))
    private set

  /** True once any stylus or eraser-end event has reached the app on this device (kept for good). */
  var stylusSeen by mutableStateOf(prefs.getBoolean(KEY_STYLUS_SEEN, false))
    private set

  /** What the user chose for "Draw with finger", or null while they never touched the switch. */
  private var fingerDrawChoice by mutableStateOf(if (prefs.contains(KEY_FINGER_DRAW)) prefs.getBoolean(KEY_FINGER_DRAW, false) else null)

  /** Whether a single finger draws (see [fingerDrawDefault] for the rule). */
  val drawWithFinger: Boolean
    get() = fingerDrawDefault(stylusSeen, fingerDrawChoice)

  fun setDrawWithFinger(on: Boolean) {
    fingerDrawChoice = on
    prefs.edit().putBoolean(KEY_FINGER_DRAW, on).apply()
  }

  /** Hold-to-snap-shapes preference (on by default). */
  private var _shapeSnapping by mutableStateOf(
    shapeSnappingDefault(if (prefs.contains(KEY_SHAPE_SNAPPING)) prefs.getBoolean(KEY_SHAPE_SNAPPING, DEFAULT_SHAPE_SNAPPING) else null),
  )

  val shapeSnapping: Boolean
    get() = _shapeSnapping

  fun setShapeSnapping(enabled: Boolean) {
    _shapeSnapping = enabled
    prefs.edit().putBoolean(KEY_SHAPE_SNAPPING, enabled).apply()
  }

  /** "Tool demos on hover" (on by default): a short clip when the pen hovers over a tool, or a finger holds one. */
  private var _toolDemos by mutableStateOf(prefs.getBoolean(KEY_TOOL_DEMOS, DEFAULT_TOOL_DEMOS))

  val toolDemos: Boolean
    get() = _toolDemos

  fun setToolDemos(enabled: Boolean) {
    _toolDemos = enabled
    prefs.edit().putBoolean(KEY_TOOL_DEMOS, enabled).apply()
  }

  /** How the library orders notebooks (Recent, Name, Kind); one choice for the whole library. */
  private var _librarySort by mutableStateOf(librarySortFromStorage(prefs.getString(KEY_LIBRARY_SORT, null)))

  val librarySort: LibrarySort
    get() = _librarySort

  fun setLibrarySort(sort: LibrarySort) {
    _librarySort = sort
    prefs.edit().putString(KEY_LIBRARY_SORT, sort.name).apply()
  }

  /** The library as cards (false) or as a list of rows (true); one choice for the whole library. */
  private var _libraryList by mutableStateOf(prefs.getBoolean(KEY_LIBRARY_LIST, false))

  val libraryList: Boolean
    get() = _libraryList

  fun setLibraryList(list: Boolean) {
    _libraryList = list
    prefs.edit().putBoolean(KEY_LIBRARY_LIST, list).apply()
  }

  private var _pressureSensitivity by mutableStateOf(pressureSensitivityFromStorage(prefs.getString(KEY_PRESSURE_SENSITIVITY, null)))

  val pressureSensitivity: PressureSensitivity
    get() = _pressureSensitivity

  fun setPressureSensitivity(sensitivity: PressureSensitivity) {
    _pressureSensitivity = sensitivity
    prefs.edit().putString(KEY_PRESSURE_SENSITIVITY, sensitivity.name).apply()
  }

  /** Stroke smoothing for new pen strokes (Light by default: Ink's own default, how every stroke was drawn before). */
  private var _strokeSmoothing by mutableStateOf(strokeSmoothingFromStorage(prefs.getString(KEY_STROKE_SMOOTHING, null)))

  val strokeSmoothing: StrokeSmoothing
    get() = _strokeSmoothing

  fun setStrokeSmoothing(smoothing: StrokeSmoothing) {
    _strokeSmoothing = smoothing
    prefs.edit().putString(KEY_STROKE_SMOOTHING, smoothing.name).apply()
  }

  /**
   * Which paper the projector and screen recordings show: the tablet's, or always light or dark ([ProjectorPaper]).
   * Same as tablet by default, which is how they looked before the setting existed.
   */
  private var _projectorPaper by mutableStateOf(projectorPaperFromStorage(prefs.getString(KEY_PROJECTOR_PAPER, null)))

  val projectorPaper: ProjectorPaper
    get() = _projectorPaper

  fun setProjectorPaper(paper: ProjectorPaper) {
    _projectorPaper = paper
    prefs.edit().putString(KEY_PROJECTOR_PAPER, paper.name).apply()
  }

  /** Speed-scaled eraser preference (on by default). */
  private var _eraserVelocityScaling by mutableStateOf(
    eraserVelocityScalingDefault(
      if (prefs.contains(KEY_ERASER_VELOCITY_SCALING)) {
        prefs.getBoolean(KEY_ERASER_VELOCITY_SCALING, DEFAULT_ERASER_VELOCITY_SCALING)
      } else {
        null
      },
    ),
  )

  val eraserVelocityScaling: Boolean
    get() = _eraserVelocityScaling

  fun setEraserVelocityScaling(enabled: Boolean) {
    _eraserVelocityScaling = enabled
    prefs.edit().putBoolean(KEY_ERASER_VELOCITY_SCALING, enabled).apply()
  }

  /** "Check for updates automatically" (on by default): PenLab looks for a newer release about once a day. */
  var autoUpdateCheck by mutableStateOf(prefs.getBoolean(KEY_AUTO_UPDATE_CHECK, true))
    private set

  fun setAutoUpdateCheckEnabled(enabled: Boolean) {
    autoUpdateCheck = enabled
    prefs.edit().putBoolean(KEY_AUTO_UPDATE_CHECK, enabled).apply()
    // Switching it on means "look now", not "in up to 20 hours": the next time PenLab comes to the front it checks.
    if (enabled) lastAutoUpdateCheckMs = 0L
  }

  /** When the last automatic check got an answer from GitHub (epoch ms; 0 = never). */
  var lastAutoUpdateCheckMs: Long
    get() = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
    set(value) = prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()

  /** The release tag the user was last told about, so one release is announced only once. */
  var lastAnnouncedUpdateTag: String?
    get() = prefs.getString(KEY_ANNOUNCED_UPDATE_TAG, null)
    set(value) = prefs.edit().putString(KEY_ANNOUNCED_UPDATE_TAG, value).apply()

  /** Call for every touch or hover event: remembers the first time a pen shows up. */
  fun noteMotionEvent(event: MotionEvent) {
    if (stylusSeen) return // cheap exit for the rest of the app's life
    for (index in 0 until event.pointerCount) {
      val type = event.getToolType(index)
      if (type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER) {
        stylusSeen = true
        prefs.edit().putBoolean(KEY_STYLUS_SEEN, true).apply()
        return
      }
    }
  }

  fun addZoomPreset(percent: Int) = updateZooms((zoomPresets + percent).distinct().sorted())

  fun removeZoomPreset(percent: Int) = updateZooms(zoomPresets - percent)

  fun addAnglePreset(degrees: Int) = updateAngles((anglePresets + degrees).distinct())

  fun removeAnglePreset(degrees: Int) = updateAngles(anglePresets - degrees)

  fun setZoomLock(locked: Boolean) {
    zoomLocked = locked
    prefs.edit().putBoolean(KEY_ZOOM_LOCK, locked).apply()
  }

  fun setRotationLock(locked: Boolean) {
    rotationLocked = locked
    prefs.edit().putBoolean(KEY_ROTATION_LOCK, locked).apply()
  }

  private fun updateZooms(list: List<Int>) {
    zoomPresets = list
    prefs.edit().putString(KEY_ZOOMS, list.joinToString(",")).apply()
  }

  private fun updateAngles(list: List<Int>) {
    anglePresets = list
    prefs.edit().putString(KEY_ANGLES, list.joinToString(",")).apply()
  }

  private fun readList(key: String, default: List<Int>): List<Int> =
    prefs.getString(key, null)?.split(",")?.mapNotNull { it.trim().toIntOrNull() } ?: default

  private companion object {
    const val KEY_ZOOMS = "zoom_presets"
    const val KEY_ANGLES = "angle_presets"
    const val KEY_ZOOM_LOCK = "zoom_locked"
    const val KEY_ROTATION_LOCK = "rotation_locked"
    const val KEY_STYLUS_SEEN = "stylus_seen"
    const val KEY_FINGER_DRAW = "finger_draw"
    const val KEY_SHAPE_SNAPPING = "shape_snapping"
    const val KEY_TOOL_DEMOS = "tool_demos"
    const val KEY_PRESSURE_SENSITIVITY = "pressure_sensitivity"
    const val KEY_STROKE_SMOOTHING = "stroke_smoothing"
    const val KEY_PROJECTOR_PAPER = "projector_paper"
    const val KEY_LIBRARY_SORT = "library_sort"
    const val KEY_LIBRARY_LIST = "library_list"
    const val KEY_ERASER_VELOCITY_SCALING = "eraser_velocity_scaling"
    const val KEY_AUTO_UPDATE_CHECK = "auto_update_check"
    const val KEY_LAST_UPDATE_CHECK = "last_update_check_ms"
    const val KEY_ANNOUNCED_UPDATE_TAG = "announced_update_tag"
  }
}

/** Default for "Tool demos on hover". */
const val DEFAULT_TOOL_DEMOS = true

/** Default for "Hold to snap shapes" when the user has never changed the switch. */
const val DEFAULT_SHAPE_SNAPPING = true

/**
 * The "Hold to snap shapes" rule: an explicit [storedChoice] wins, otherwise defaults to on.
 */
fun shapeSnappingDefault(storedChoice: Boolean?): Boolean = storedChoice ?: DEFAULT_SHAPE_SNAPPING

/** Default for "Speed-scaled size" on the eraser when the user has never changed the switch. */
const val DEFAULT_ERASER_VELOCITY_SCALING = true

/**
 * The "Speed-scaled size" eraser rule: an explicit [storedChoice] wins, otherwise defaults to on.
 */
fun eraserVelocityScalingDefault(storedChoice: Boolean?): Boolean = storedChoice ?: DEFAULT_ERASER_VELOCITY_SCALING

/**
 * Resolves whether a notebook canvas renders in dark-paper mode.
 * PDF notebooks always stay on white paper regardless of [pageThemeMode].
 */
fun resolveCanvasDarkPage(pageThemeMode: PageThemeMode, isPdfNotebook: Boolean): Boolean =
  pageThemeMode.isDark && !isPdfNotebook

/**
 * Whether the system bars should draw light icons (they sit over a dark surface). In the library
 * that surface is the app theme; with a notebook open the page runs under the bars, so it is the
 * paper: Light UI on Dark paper needs light icons, Dark UI on Light paper (or any PDF) dark ones.
 */
fun systemBarsOverDarkSurface(appIsDark: Boolean, notebookOpen: Boolean, paperIsDark: Boolean): Boolean =
  if (notebookOpen) paperIsDark else appIsDark

/**
 * The "Draw with finger" rule. An explicit [userChoice] always wins. Without one it is on for a
 * device where no stylus has ever been seen (a tablet without a pen) and off once one has.
 */
fun fingerDrawDefault(stylusSeen: Boolean, userChoice: Boolean?): Boolean = userChoice ?: !stylusSeen
