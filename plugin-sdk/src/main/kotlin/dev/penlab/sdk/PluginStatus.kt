package dev.penlab.sdk

import org.json.JSONArray
import org.json.JSONObject

/**
 * A button on a plugin's status chip. A tap calls the plugin's service with [PenLabBridge.CAP_STATUS_ACTION] and this [id]
 * ([PluginCall.statusAction]). [icon] is one of the `ICON_*` names PenLab draws ([PluginStatus.ICON_PAUSE], ...); with any
 * other value, or none, the chip shows [label] as text. [label] is also what a screen reader says.
 */
data class StatusAction(val id: String, val label: String, val icon: String? = null)

/**
 * An ongoing state a plugin wants seen at a glance while it lasts, such as a recording: PenLab draws it as a chip in its top
 * bar (see `docs/plugins/bridge.md`, "Showing an ongoing state"). Send it with [PenLabStatusClient] whenever it changes, not
 * on a timer: PenLab runs the clock itself from [elapsedMs] and [atElapsedRealtimeMs].
 *
 * - [label]: what is going on ("Recording"). Shown when there is no timer, and always read out by screen readers.
 * - [elapsedMs]: the timer's value at [atElapsedRealtimeMs] (`SystemClock.elapsedRealtime()`, the clock both apps share), or
 *   null for no timer. While not [paused] the chip counts on from there.
 * - [paused]: the chip says "paused" and its timer stands still.
 * - [live]: a red dot (something is being recorded or sent out); false gives a quieter dot in the accent colour.
 * - [actions]: at most [MAX_ACTIONS] buttons, in order.
 * - [open]: the `id` of one of the plugin's own `screen` capabilities, opened by a tap on the time or label (full controls,
 *   say); null leaves that part of the chip inert.
 *
 * The plugin's settings screen (the manifest's top-level `settings`) gets a gear on the chip by itself.
 */
data class PluginStatus(
  val label: String,
  val elapsedMs: Long? = null,
  val atElapsedRealtimeMs: Long = 0L,
  val paused: Boolean = false,
  val live: Boolean = true,
  val actions: List<StatusAction> = emptyList(),
  val open: String? = null,
) {
  /** What the timer shows at [nowElapsedRealtimeMs]: frozen while [paused], never below zero; null without a timer. */
  fun elapsedAt(nowElapsedRealtimeMs: Long): Long? {
    val base = elapsedMs ?: return null
    if (paused) return base.coerceAtLeast(0L)
    return (base + (nowElapsedRealtimeMs - atElapsedRealtimeMs).coerceAtLeast(0L)).coerceAtLeast(0L)
  }

  fun toJson(): String =
    JSONObject().apply {
      put("label", label)
      put("live", live)
      put("paused", paused)
      elapsedMs?.let { put("timer", JSONObject().put("elapsedMs", it).put("atElapsedRealtimeMs", atElapsedRealtimeMs)) }
      if (actions.isNotEmpty()) {
        put("actions", JSONArray().also { array -> actions.forEach { array.put(JSONObject().put("id", it.id).put("label", it.label).putOpt("icon", it.icon)) } })
      }
      open?.let { put("open", it) }
    }.toString()

  companion object {
    /** Icon names PenLab draws on a status chip's buttons. */
    const val ICON_PAUSE = "pause"
    const val ICON_RESUME = "resume"
    const val ICON_STOP = "stop"

    /** Longest [label] and [StatusAction.label] PenLab accepts (characters). */
    const val MAX_LABEL = 40

    /** The most buttons a chip shows; further ones are dropped. */
    const val MAX_ACTIONS = 3

    private val plainId = Regex("[A-Za-z0-9._-]{1,64}")

    /**
     * Reads a status. Null if it cannot be shown at all (not JSON, a blank, overlong or control-character label). Lenient
     * inside, like the manifest: a bad button, a bad `open` id or a malformed timer is left out and the rest is shown.
     */
    fun parse(json: String?): PluginStatus? {
      if (json == null) return null
      val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
      val label = cleanLabel(o.optString("label")) ?: return null
      val timer = o.optJSONObject("timer")
      val elapsed = timer?.takeIf { it.has("elapsedMs") }?.optLong("elapsedMs", -1L)?.takeIf { it >= 0L }
      val at = if (elapsed == null) 0L else timer?.optLong("atElapsedRealtimeMs", 0L) ?: 0L
      val actions = ArrayList<StatusAction>()
      val array = o.optJSONArray("actions") ?: JSONArray()
      for (i in 0 until array.length()) {
        if (actions.size == MAX_ACTIONS) break
        val a = array.optJSONObject(i) ?: continue
        val id = a.optString("id").takeIf { plainId.matches(it) } ?: continue
        val actionLabel = cleanLabel(a.optString("label")) ?: continue
        if (actions.any { it.id == id }) continue
        actions += StatusAction(id, actionLabel, a.optString("icon").trim().takeIf { it.isNotEmpty() && plainId.matches(it) })
      }
      return PluginStatus(
        label = label,
        elapsedMs = elapsed,
        atElapsedRealtimeMs = at,
        paused = o.optBoolean("paused", false),
        live = o.optBoolean("live", true),
        actions = actions,
        open = o.optString("open").trim().takeIf { plainId.matches(it) },
      )
    }

    private fun cleanLabel(raw: String): String? {
      val t = raw.trim()
      if (t.isEmpty() || t.length > MAX_LABEL || t.any { it.isISOControl() }) return null
      return t
    }
  }
}
