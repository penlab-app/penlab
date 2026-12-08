package dev.penlab.app.plugins.external

import dev.penlab.app.plugins.ScreenPlacement
import dev.penlab.sdk.PenLabBridge
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Where a media plugin's "Record lecture" entry appears. */
enum class MediaPlacement {
  /** A button in the top chrome (where the recording pill appears while recording). */
  TOP_BAR,

  /** The toolbar's More panel, Plugins group (the default). */
  MORE_MENU,

  /** The file menu (the notebook's options popover). */
  FILE_MENU,
}

/** The `inputs` a screen capability may list (docs/plugin-bridge.md, "Screen inputs"). */
object ScreenInputs {
  val KNOWN: Set<String> = setOf(
    PenLabBridge.INPUT_PAGE,
    PenLabBridge.INPUT_NOTEBOOK,
    PenLabBridge.INPUT_ITEMS,
    PenLabBridge.INPUT_FOLDER_NOTEBOOKS,
  )
}

/** Whether a page action needs ink selected. */
enum class SelectionRule { REQUIRED, NONE, ANY }

/** One capability a plugin app declares in its manifest JSON. */
sealed interface CapabilityDecl {
  val id: String
  val label: String
  val icon: String? get() = null

  /** The manifest's `kind`, for display. */
  val kind: String

  class PageActionDecl(
    override val id: String,
    override val label: String,
    val selection: SelectionRule,
    override val icon: String? = null,
  ) : CapabilityDecl {
    override val kind get() = "pageAction"
  }

  class ImporterDecl(override val id: String, override val label: String, val mimeTypes: List<String>, val extensions: List<String>) : CapabilityDecl {
    override val kind get() = "importer"
  }

  /** [activity] is as written in the manifest: a full class name, or one starting with "." relative to the plugin's package. */
  class ScreenDecl(
    override val id: String,
    override val label: String,
    val activity: String,
    val placement: ScreenPlacement,
    override val icon: String? = null,
    /** What PenLab prepares for the screen besides the selection: a subset of [ScreenInputs.KNOWN] (`page`, `notebook`, `items`). */
    val inputs: Set<String> = emptySet(),
  ) : CapabilityDecl {
    override val kind get() = "screen"
  }

  /**
   * Page capture (docs/plugins/bridge.md, "Recording the page"): the plugin may ask PenLab to draw the page into a Surface
   * of its own (a screen recorder's video). PenLab refuses page capture to a plugin without this capability, and the
   * consent dialog and the plugin's details in Settings say it can record the page.
   */
  class PageCaptureDecl(override val id: String, override val label: String) : CapabilityDecl {
    override val kind get() = PenLabBridge.KIND_PAGE_CAPTURE
  }

  /** Read but not hosted yet. */
  class RecogniserDecl(override val id: String, override val label: String) : CapabilityDecl {
    override val kind get() = "recogniser"
  }

  /**
   * Lecture recording (docs/plugin-bridge.md, "Media"). [placement] says where PenLab puts the "Record lecture" entry;
   * [screenId] is the optional id of a `screen` capability of the same plugin that lists recordings (it appears under its own placement).
   * [startActivity] is the optional activity (as written in the manifest, like a screen's `activity`) PenLab opens for "Record lecture"
   * instead of sending `media:command start`: Android only lets an app start a microphone service from a visible activity.
   */
  class MediaDecl(
    override val id: String,
    override val label: String,
    val placement: MediaPlacement = MediaPlacement.MORE_MENU,
    val screenId: String? = null,
    val startActivity: String? = null,
    override val icon: String? = null,
  ) : CapabilityDecl {
    override val kind get() = "media"
  }
}

/** A plugin app's manifest JSON, read. */
class ExternalManifest(
  val id: String,
  val name: String,
  val apiVersion: Int,
  val capabilities: List<CapabilityDecl>,
  /** What the plugin says it needs (e.g. "network", "microphone"); PenLab only lists it. */
  val permissions: List<String>,
  /**
   * The `id` of the plugin's own settings screen (the manifest's top-level `settings`), or null. PenLab opens it from the
   * plugin's row in Settings › Plugins and from the gear on its status chip. Only set when it names one of [capabilities]' screens.
   */
  val settingsScreen: String? = null,
)

/** The outcome of reading a manifest: usable, or the reason it is not. */
sealed interface ManifestParse {
  class Ok(val manifest: ExternalManifest) : ManifestParse

  class Rejected(val reason: String) : ManifestParse
}

private val iconDrawableName = Regex("[a-z][a-z0-9_]{0,127}")

/** Parses `"ic_foo"` or `"@drawable/ic_foo"`, returning the bare drawable resource name or null if invalid. */
internal fun parseIconName(raw: String?): String? {
  val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  val name = if (trimmed.startsWith("@drawable/")) trimmed.removePrefix("@drawable/") else trimmed
  return name.takeIf { iconDrawableName.matches(it) }
}

/**
 * Reads the `dev.penlab.plugin.manifest` JSON of a plugin app. Lenient where the contract says so:
 * unknown capability kinds are ignored, and so are capabilities that lack an id or a label or have
 * an unknown value. Strict about the plugin as a whole: the id must be plain, and `apiVersion` must
 * be exactly [PenLabBridge.API_VERSION].
 */
object ManifestParser {
  private val plainId = Regex("[A-Za-z0-9._-]{1,128}")
  private val activityName = Regex("[A-Za-z0-9_.$]{1,256}")

  fun parse(json: String): ManifestParse {
    val o =
      try {
        JSONObject(json)
      } catch (e: JSONException) {
        return ManifestParse.Rejected("the manifest is not valid JSON")
      }
    val id = o.optString("id")
    if (!plainId.matches(id)) return ManifestParse.Rejected("the plugin id is missing or not plain text")
    val name = o.optString("name").trim()
    if (name.isEmpty()) return ManifestParse.Rejected("the plugin has no name")
    if (!o.has("apiVersion")) return ManifestParse.Rejected("no apiVersion")
    val version = o.optInt("apiVersion", -1)
    if (version != PenLabBridge.API_VERSION) return ManifestParse.Rejected("needs bridge API $version, this PenLab speaks ${PenLabBridge.API_VERSION}")
    val seen = HashSet<String>()
    val capabilities = ArrayList<CapabilityDecl>()
    val array = o.optJSONArray("capabilities") ?: JSONArray()
    for (i in 0 until array.length()) {
      val c = array.optJSONObject(i) ?: continue
      val decl = capability(c) ?: continue
      if (seen.add(decl.kind + "/" + decl.id)) capabilities += decl
    }
    // `settings` names one of this plugin's screens; anything else (a typo, a page action) is dropped and the plugin stays.
    val settings = o.optString("settings").trim().takeIf { s -> capabilities.any { it is CapabilityDecl.ScreenDecl && it.id == s } }
    return ManifestParse.Ok(ExternalManifest(id, name, version, capabilities, strings(o.optJSONArray("permissions")), settings))
  }

  private fun capability(c: JSONObject): CapabilityDecl? {
    val id = c.optString("id")
    val label = c.optString("label").trim()
    if (!plainId.matches(id) || label.isEmpty()) return null
    val icon = parseIconName(c.optString("icon", ""))
    return when (c.optString("kind")) {
      "pageAction" ->
        CapabilityDecl.PageActionDecl(
          id, label,
          when (c.optString("selection", "any")) {
            "required" -> SelectionRule.REQUIRED
            "none" -> SelectionRule.NONE
            "any" -> SelectionRule.ANY
            else -> return null
          },
          icon,
        )
      "importer" ->
        CapabilityDecl.ImporterDecl(id, label, strings(c.optJSONArray("mimeTypes")), strings(c.optJSONArray("extensions")).map { it.removePrefix(".").lowercase() }.filter { it.isNotEmpty() })
      "screen" -> {
        val activity = c.optString("activity").trim()
        if (activity.isEmpty()) return null
        val placement =
          when (c.optString("placement", "moreMenu")) {
            "selectionMenu" -> ScreenPlacement.SELECTION_MENU
            "moreMenu" -> ScreenPlacement.MORE_MENU
            "fileMenu" -> ScreenPlacement.FILE_MENU
            "topBar" -> ScreenPlacement.TOP_BAR
            "folderMenu" -> ScreenPlacement.FOLDER_MENU
            else -> return null
          }
        // Unknown input names are dropped (a newer plugin on an older PenLab simply gets less); the screen stays.
        CapabilityDecl.ScreenDecl(id, label, activity, placement, icon, strings(c.optJSONArray("inputs")).filter { it in ScreenInputs.KNOWN }.toSet())
      }
      "recogniser" -> CapabilityDecl.RecogniserDecl(id, label)
      PenLabBridge.KIND_PAGE_CAPTURE -> CapabilityDecl.PageCaptureDecl(id, label)
      "media" ->
        CapabilityDecl.MediaDecl(
          id, label,
          // An unknown placement keeps the capability and uses the default (a newer plugin on an older PenLab still records).
          when (c.optString("placement", "moreMenu")) {
            "topBar" -> MediaPlacement.TOP_BAR
            "fileMenu" -> MediaPlacement.FILE_MENU
            else -> MediaPlacement.MORE_MENU
          },
          c.optString("screen").trim().takeIf { plainId.matches(it) },
          // A name that is not a class name is dropped, the capability stays (it then starts over the binder).
          c.optString("startActivity").trim().takeIf { activityName.matches(it) },
          icon,
        )
      else -> null // a kind this PenLab does not know: ignored, as the contract says
    }
  }

  private fun strings(a: JSONArray?): List<String> = if (a == null) emptyList() else List(a.length()) { a.optString(it) }.filter { it.isNotBlank() }
}
