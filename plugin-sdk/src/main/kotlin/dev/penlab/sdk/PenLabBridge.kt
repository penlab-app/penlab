package dev.penlab.sdk

/** Names and numbers PenLab and its plugin apps agree on (the bridge contract, version 2). */
object PenLabBridge {
  /** The intent action a plugin's exported service declares so PenLab can find it. */
  const val ACTION = "dev.penlab.PLUGIN"

  /** The `<meta-data>` name on that service; its resource is the raw JSON manifest (`@raw/penlab_plugin`). */
  const val META_MANIFEST = "dev.penlab.plugin.manifest"

  /** The bridge version. PenLab and a plugin must agree on it exactly. */
  const val API_VERSION = 2

  /**
   * Items format 1: the request lists the selected page items ([SelectionItem], with the original pictures as request files)
   * and a result item may name one it replaces ([ResultItem.replaces]). Sent as `itemsFormat` in the request; the bridge
   * version stays [API_VERSION] because everything is additive.
   */
  const val ITEMS_FORMAT = 1

  /** The most picture files PenLab sends with one call; further selected pictures are listed without a file. */
  const val MAX_ITEM_FILES = 8

  /** The largest picture file PenLab sends (bytes). */
  const val MAX_ITEM_FILE_BYTES = 32L * 1024 * 1024

  /** A picture PenLab sends is scaled down to this many pixels on its long side (smaller ones are sent as they are). */
  const val ITEM_PICTURE_MAX_SIDE = 2048

  /** The only app allowed to call a plugin's service. */
  const val HOST_PACKAGE = "dev.penlab.app"

  /** Key of the result JSON in the Bundle `IPenLabPlugin.run` returns. */
  const val KEY_RESULT = "result"

  /** Item type: a typed text box. The item's [ResultItem.text] is the text. */
  const val TYPE_TEXT = "penlab.text"

  /** Item type: a picture (a photo). The picture is the item's file, as PNG or JPEG. */
  const val TYPE_IMAGE = "penlab.image"

  /** Item type: a picture that is ink (dark on transparent), shown light on the dark page like handwriting. */
  const val TYPE_INK_IMAGE = "penlab.ink-image"

  /** Request file: a PNG of exactly the selected ink and items (dark ink on transparent, at most 1200 px). */
  const val FILE_SELECTION_IMAGE = "selection.png"

  /** Request file: the selected strokes as [StrokesJson]. */
  const val FILE_STROKES = "strokes.json"

  /** Result file holding real strokes ([StrokesBinary]); the result JSON names it in `strokesFile`. */
  const val FILE_RESULT_STROKES = "strokes.bin"

  /** Request files of the selected pictures are named `item-0`, `item-1`, ...; [SelectionItem.file] says which is which. */
  fun itemFileName(n: Int): String = "item-$n"

  // ---- Screen inputs (a `screen` capability's optional "inputs" list) --------------------------------

  /** `inputs` value: PenLab renders the current page (paper colours, white paper, JPEG) and passes it as [PenLabScreenContract.EXTRA_PAGE_IMAGE]. */
  const val INPUT_PAGE = "page"

  /**
   * `inputs` value: PenLab renders the notebook's written pages (at most [MAX_NOTEBOOK_PAGES], [NOTEBOOK_PAGE_WIDTH_PX] px wide, JPEG)
   * and passes them as [PenLabScreenContract.EXTRA_NOTEBOOK_IMAGES] with their 1-based page numbers (blank pages are skipped).
   */
  const val INPUT_NOTEBOOK = "notebook"

  /**
   * `inputs` value: PenLab passes the selected page items like a page action gets them (`selection.items`, the original pictures as files),
   * and honours `replaces` in the screen's result for those ids ([PenLabScreenContract.EXTRA_SELECTION_ITEMS]).
   */
  const val INPUT_ITEMS = "items"

  /**
   * `inputs` value: PenLab passes read-only notebook metadata (`id`, `title`, `folder`, `pageCount`, `modified`)
   * for notebooks under the folder the screen was launched from ([PenLabScreenContract.EXTRA_FOLDER_NOTEBOOKS]).
   * Metadata only: never ink, text, or images.
   */
  const val INPUT_FOLDER_NOTEBOOKS = "folderNotebooks"

  /** The most notebook pages PenLab renders for a screen. */
  const val MAX_NOTEBOOK_PAGES = 60

  /** Width of a rendered notebook page (px). The page picture ([INPUT_PAGE]) is [PAGE_IMAGE_WIDTH_PX] wide. */
  const val NOTEBOOK_PAGE_WIDTH_PX = 900
  const val PAGE_IMAGE_WIDTH_PX = 1400

  /** [PenLabScreenContract.EXTRA_HOST_FEATURES] value: this PenLab honours a screen's `inputs` (page, notebook, items). */
  const val FEATURE_SCREEN_INPUTS = "screen-inputs"

  /** [PenLabScreenContract.EXTRA_HOST_FEATURES] value: this PenLab reads a `{"type":"rename","title":...}` result (a result type an older PenLab rejects as malformed). */
  const val FEATURE_RENAME = "rename"

  /** [PenLabScreenContract.EXTRA_HOST_FEATURES] value: this PenLab reads a `{"type":"open",...}` result to open or create a notebook/page. */
  const val FEATURE_OPEN_TARGET = "open-target"

  /** [PenLabScreenContract.EXTRA_HOST_FEATURES] value: this PenLab supports the `folderMenu` screen placement and `folderNotebooks` input. */
  const val FEATURE_FOLDER_MENU = "folder-menu"

  /**
   * [PenLabScreenContract.EXTRA_HOST_FEATURES] value: this PenLab takes over a screen's long-running work. The screen may close
   * with a "working" result ([PenLabScreenContract.workingIntent]); PenLab then shows the progress itself, asks the plugin's
   * service for the finished result ([CAP_WORK_RESULT]) and places it as if the screen had returned it. Absent while PenLab is
   * already waiting for another screen's work: keep that screen open then.
   */
  const val FEATURE_BACKGROUND_WORK = "background-work"

  /**
   * `run` capability id PenLab calls after a "working" result: the request's `task` is the screen's task id
   * ([PluginCall.workTask]). Answer with the finished result once it is ready (PenLab waits up to five minutes), or
   * [PluginResult.Error]. PenLab calls `cancel` with this id when the user stops the work.
   */
  const val CAP_WORK_RESULT = "penlab:work-result"

  /**
   * [PenLabScreenContract.EXTRA_HOST_FEATURES] value: this PenLab shows a plugin's ongoing state as a chip in its top bar
   * ([PluginStatus], sent with [PenLabStatusClient]) and reads the manifest's top-level `settings`. Only screens see host
   * features; a plugin's service or tile does not need to: [PenLabStatusClient] finds out by itself (an older PenLab has no
   * status service to bind).
   */
  const val FEATURE_PLUGIN_STATUS = "plugin-status"

  /**
   * `run` capability id PenLab calls when the user taps a button on the plugin's status chip: the request's `action` is the
   * button's [StatusAction.id] ([PluginCall.statusAction]). Answer at once with [PluginResult.None], or [PluginResult.Error] /
   * [PluginResult.Message] with text to show; then change the state and send the new [PluginStatus] as usual.
   */
  const val CAP_STATUS_ACTION = "penlab:status-action"

  /** The version of [IPenLabStatusHost]. */
  const val STATUS_API_VERSION = 1

  /** PenLab's exported status service (class name; its package is [HOST_PACKAGE]). [PenLabStatusClient] binds it. */
  const val HOST_STATUS_SERVICE = "dev.penlab.app.plugins.host.PluginStatusService"

  // ---- Page capture: PenLab draws only the page into a plugin's Surface (IPenLabPageCapture) -----------------------

  /**
   * [PenLabScreenContract.EXTRA_HOST_FEATURES] value: this PenLab can draw the page into a plugin's Surface
   * ([IPenLabPageCapture], [PenLabPageCaptureClient]). A service or tile finds out with [PenLabPageCaptureClient.check].
   */
  const val FEATURE_PAGE_CAPTURE = "page-capture"

  /**
   * [PenLabScreenContract.EXTRA_HOST_FEATURES] value: this PenLab takes an ink picture as vector ink, an SVG of filled
   * shapes ([ResultItem.vectorInk]), keeps it as SVG and draws it sharp at any zoom and in PDF exports. The SVG may name
   * what it was made from (`<metadata id="penlab-source" data-type="latex">`), and a selected one comes back to a screen
   * with the `items` input as its file (`image/svg+xml`), so the plugin can edit it and send it back with `replaces`.
   * An older PenLab drops an SVG it is sent: check this first and send a PNG ([ResultItem.image]) otherwise.
   */
  const val FEATURE_VECTOR_INK = "vector-ink"

  /** The manifest capability `kind` a plugin declares to be allowed page capture. */
  const val KIND_PAGE_CAPTURE = "pageCapture"

  /** The version of [IPenLabPageCapture]. */
  const val PAGE_CAPTURE_API_VERSION = 1

  /** PenLab's exported page capture service (class name; its package is [HOST_PACKAGE]). [PenLabPageCaptureClient] binds it. */
  const val HOST_PAGE_CAPTURE_SERVICE = "dev.penlab.app.plugins.host.PageCaptureService"

  /** `start` args key: the [android.view.Surface] to draw into. */
  const val PAGE_CAPTURE_SURFACE = "surface"

  /** `start` args keys: the Surface's buffer size in pixels (each 16..8192). The page view is fitted into this shape, never cropped. */
  const val PAGE_CAPTURE_WIDTH = "width"
  const val PAGE_CAPTURE_HEIGHT = "height"

  /** Page capture answer: allowed / started. */
  const val PAGE_CAPTURE_OK = 0

  /** Refused: the caller is not an installed PenLab plugin app whose manifest has this plugin id. */
  const val PAGE_CAPTURE_NOT_A_PLUGIN = 1

  /** Refused: the plugin is switched off in PenLab's Settings › Plugins. */
  const val PAGE_CAPTURE_SWITCHED_OFF = 2

  /** Refused: the plugin's manifest has no `pageCapture` capability. */
  const val PAGE_CAPTURE_NOT_DECLARED = 3

  /** Refused: another app is capturing the page right now. */
  const val PAGE_CAPTURE_BUSY = 4

  /** Refused: no Surface, or a size out of range. */
  const val PAGE_CAPTURE_BAD_REQUEST = 5

  /** Refused: PenLab's screen is not open (nothing to show; for example a quick-settings tile used from another app). */
  const val PAGE_CAPTURE_NO_SCREEN = 6

  /** Not an answer from PenLab: PenLab is not installed, too old, or did not answer in time (set by [PenLabPageCaptureClient]). */
  const val PAGE_CAPTURE_UNAVAILABLE = -1

  /** Request file of an importer: the file the user picked. */
  const val FILE_SOURCE = "source"

  /** Result file name of a notebook's background PDF. */
  const val FILE_PDF = "pdf"

  // ---- Media (lecture recording): the host side of the "media" capability -----------------------------

  /** The version of [IPenLabHost], the interface PenLab offers a media plugin. */
  const val HOST_API_VERSION = 1

  /** PenLab's exported media service (class name; its package is [HOST_PACKAGE]). [PenLabHostClient] binds it. */
  const val HOST_MEDIA_SERVICE = "dev.penlab.app.plugins.host.MediaHostService"

  /**
   * `run` capability id of PenLab's recording controls (the pill and the "Record lecture" entry). The request JSON has
   * `command` = [MEDIA_START], [MEDIA_PAUSE], [MEDIA_RESUME] or [MEDIA_STOP]. The answer is a normal result: `none`, or `error` with a message.
   */
  const val CAP_MEDIA_COMMAND = "media:command"

  /** `run` capability id of a finger tap on marked ink: the request JSON has `ref` (the recording's reference) and `positionMs`; the plugin plays from there. */
  const val CAP_MEDIA_SEEK = "media:seek"

  const val MEDIA_START = "start"
  const val MEDIA_PAUSE = "pause"
  const val MEDIA_RESUME = "resume"
  const val MEDIA_STOP = "stop"

  /** The longest recording reference PenLab stores (characters). Longer, blank or control-character refs are refused (`mediaStarted` returns -1). */
  const val MAX_MEDIA_REF_LENGTH = 1024
}
