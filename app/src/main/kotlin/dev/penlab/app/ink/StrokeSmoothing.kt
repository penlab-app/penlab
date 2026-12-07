package dev.penlab.app.ink

/**
 * How much the pen's raw points are smoothed before the line is drawn.
 *
 * The smoothing is Jetpack Ink's own sliding-window input model: each drawn point is the average
 * of the raw pen points over [windowMs] around it. Ink narrows the window near the newest point
 * (half the window can never reach past the last raw point), so the tip of the live line is
 * always exactly under the pen: a wider window adds no latency. What it does change is the last
 * half-window of the live line, which settles into its smoothed shape as the next points arrive.
 *
 * [LIGHT] is Ink's default model (20 ms window, 180 Hz upsampling), which every stroke used before
 * this setting existed, so it is the default and old notes keep their look.
 *
 * Kept pure Kotlin (no `androidx.ink` types) so the ids can be unit-tested on the laptop;
 * [PenBrushes] builds the brush families.
 */
enum class StrokeSmoothing(val label: String, val windowMs: Long, private val idSuffix: String?) {
  /** Raw pen points (a 1 ms window averages nothing at the S Pen's ~2 ms sample spacing). */
  OFF("Off", 1L, "off"),
  LIGHT("Light", 20L, null),
  /** Rounder lines for shaky writing; sharp letter corners soften a little. */
  STRONG("Strong", 40L, "strong");

  companion object {
    /** Ink's default upsampling rate, kept for every level so only the averaging differs. */
    const val UPSAMPLING_HZ = 180

    /** Separates a family name from its smoothing in saved files: `ballpoint`, `ballpoint:strong`. */
    private const val SEPARATOR = ':'

    /**
     * The name a stroke's brush family is saved under. [LIGHT] keeps the plain name, so files
     * written before smoothing existed (all Light) read back unchanged.
     */
    fun familyId(base: String, smoothing: StrokeSmoothing): String =
      smoothing.idSuffix?.let { "$base$SEPARATOR$it" } ?: base

    /** The plain family name of a saved id (`pressure:off` -> `pressure`). */
    fun baseOf(familyId: String): String = familyId.substringBefore(SEPARATOR)

    /** The smoothing of a saved id; plain or unknown suffixes are [LIGHT]. */
    fun ofFamilyId(familyId: String): StrokeSmoothing {
      if (SEPARATOR !in familyId) return LIGHT
      val suffix = familyId.substringAfter(SEPARATOR)
      return entries.firstOrNull { it.idSuffix == suffix } ?: LIGHT
    }
  }
}

val DEFAULT_STROKE_SMOOTHING = StrokeSmoothing.LIGHT

/** Resolves a persisted [StrokeSmoothing] name, falling back to [DEFAULT_STROKE_SMOOTHING]. */
fun strokeSmoothingFromStorage(stored: String?): StrokeSmoothing =
  StrokeSmoothing.entries.firstOrNull { it.name == stored } ?: DEFAULT_STROKE_SMOOTHING
