package dev.penlab.app.ink

import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushTip
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.behavior.OutOfRange
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode

/**
 * The shapes of line each tool makes ("brush families" in Jetpack Ink). A family decides how
 * the line reacts to the pen; colour and size are added per stroke.
 */
internal object PenBrushes {
  /** Round tip, same width however you press: a ballpoint or fineliner. */
  private val ballpoint = StockBrushes.marker(StockBrushes.MarkerVersion.V1) // pinned: saved notebooks must keep their look across Ink updates

  /**
   * The input model for a [StrokeSmoothing] level, or null for [StrokeSmoothing.LIGHT], which
   * keeps Ink's default model (so the Light families are exactly the ones used before smoothing
   * was a setting, and old strokes look the same).
   */
  @OptIn(ExperimentalInkCustomBrushApi::class)
  @android.annotation.SuppressLint("RestrictedApi") // public in Ink 1.0 and 1.1, marked library-group by lint: see pressureBehavior
  private fun inputModelFor(smoothing: StrokeSmoothing): BrushFamily.InputModel? =
    if (smoothing == StrokeSmoothing.LIGHT) null
    else BrushFamily.InputModel.SlidingWindowModel(smoothing.windowMs, StrokeSmoothing.UPSAMPLING_HZ)

  @OptIn(ExperimentalInkCustomBrushApi::class)
  @android.annotation.SuppressLint("RestrictedApi") // public in Ink 1.0 and 1.1, marked library-group by lint: see pressureBehavior
  private fun withSmoothing(family: BrushFamily, smoothing: StrokeSmoothing): BrushFamily =
    inputModelFor(smoothing)?.let { family.toBuilder().setInputModel(it).build() } ?: family

  /** One ballpoint family per smoothing level, indexed by [StrokeSmoothing.ordinal]. */
  private val ballpoints: Array<BrushFamily> =
    Array(StrokeSmoothing.entries.size) { withSmoothing(ballpoint, StrokeSmoothing.entries[it]) }

  val highlighter = StockBrushes.highlighter(version = StockBrushes.HighlighterVersion.V1) // pinned, as above

  /**
   * Calibrated pressure-pen and fountain-pen brush families, one pre-allocated [BrushFamily] per
   * [PressureSensitivity] preset and [StrokeSmoothing] level, so switching either or starting a
   * stroke never allocates.
   *
   * Built with Ink's custom-brush API, which is still marked experimental (it may change in a
   * later Ink version; the stock brushes above will not). Lint flags the constructors as
   * library-group-only, but they are public (Ink 1.1 replaced the one-call behaviour with nodes).
   */
  @OptIn(ExperimentalInkCustomBrushApi::class)
  @android.annotation.SuppressLint("RestrictedApi")
  private fun pressureBehavior(spec: PressureCurveSpec): BrushBehavior =
    // Ink 1.1 builds behaviours from nodes. This is what Ink 1.0's one-call form made of the same arguments
    // (normalized pressure, clamped, linear, no response delay, every tool type): a source node straight into a
    // size target, so strokes keep exactly the widths they had.
    BrushBehavior(
      TargetNode(
        target = TargetNode.Target.SIZE_MULTIPLIER,
        targetModifierRangeStart = spec.minMultiplier,
        targetModifierRangeEnd = spec.maxMultiplier,
        input =
          SourceNode(
            source = SourceNode.Source.NORMALIZED_PRESSURE,
            sourceValueRangeStart = spec.sourceStart,
            sourceValueRangeEnd = spec.sourceEnd,
            sourceOutOfRangeBehavior = OutOfRange.CLAMP,
          ),
      )
    )

  @OptIn(ExperimentalInkCustomBrushApi::class)
  @android.annotation.SuppressLint("RestrictedApi")
  private fun buildPressureFamily(spec: PressureCurveSpec, inputModel: BrushFamily.InputModel?): BrushFamily =
    BrushFamily(
      inputModel = inputModel ?: BrushFamily.InputModel.DEFAULT_INPUT_MODEL,
      tip =
        BrushTip(
          scaleX = 1f,
          scaleY = 1f,
          cornerRounding = 1f,
          behaviors = listOf(pressureBehavior(spec)),
        )
    )

  @OptIn(ExperimentalInkCustomBrushApi::class)
  @android.annotation.SuppressLint("RestrictedApi")
  private fun buildFountainFamily(spec: PressureCurveSpec, inputModel: BrushFamily.InputModel?): BrushFamily =
    BrushFamily(
      inputModel = inputModel ?: BrushFamily.InputModel.DEFAULT_INPUT_MODEL,
      tip =
        BrushTip(
          scaleX = 1f,
          scaleY = NIB_THICKNESS,
          cornerRounding = 0.5f,
          rotationDegrees = NIB_ANGLE_DEGREES,
          behaviors = listOf(pressureBehavior(spec)),
        )
    )

  /**
   * Pressure and fountain families, `[smoothing.ordinal][sensitivity.ordinal]`: arrays rather
   * than maps keyed by a pair, so picking one when a stroke starts allocates nothing.
   */
  @OptIn(ExperimentalInkCustomBrushApi::class)
  private val pressureFamilies: Array<Array<BrushFamily>> =
    Array(StrokeSmoothing.entries.size) { smoothing ->
      Array(PressureSensitivity.entries.size) { sensitivity ->
        val spec = requireNotNull(pressureCurveFor(PenStyle.PRESSURE, PressureSensitivity.entries[sensitivity]))
        buildPressureFamily(spec, inputModelFor(StrokeSmoothing.entries[smoothing]))
      }
    }

  @OptIn(ExperimentalInkCustomBrushApi::class)
  private val fountainFamilies: Array<Array<BrushFamily>> =
    Array(StrokeSmoothing.entries.size) { smoothing ->
      Array(PressureSensitivity.entries.size) { sensitivity ->
        val spec = requireNotNull(pressureCurveFor(PenStyle.FOUNTAIN, PressureSensitivity.entries[sensitivity]))
        buildFountainFamily(spec, inputModelFor(StrokeSmoothing.entries[smoothing]))
      }
    }

  /**
   * Every pen family's saved name. Strokes always hold one of the exact objects above, so
   * looking up by identity is enough.
   */
  private val ids: java.util.IdentityHashMap<BrushFamily, String> =
    java.util.IdentityHashMap<BrushFamily, String>().apply {
      for (smoothing in StrokeSmoothing.entries) {
        put(ballpoints[smoothing.ordinal], StrokeSmoothing.familyId("ballpoint", smoothing))
        for (family in fountainFamilies[smoothing.ordinal]) put(family, StrokeSmoothing.familyId("fountain", smoothing))
        for (family in pressureFamilies[smoothing.ordinal]) put(family, StrokeSmoothing.familyId("pressure", smoothing))
      }
      put(highlighter, "highlighter")
    }

  /**
   * Names for the families, used in saved pages: `ballpoint`, `pressure`, `fountain`,
   * `highlighter`, plus `:off` / `:strong` for the smoothing levels other than Light (see
   * [StrokeSmoothing.familyId]). Never rename one: files on the tablet use these names.
   */
  fun idOf(family: BrushFamily): String = ids[family] ?: "pressure"

  /** The plain family name without the smoothing level: what plugins see (their API has only the four names). */
  fun baseIdOf(family: BrushFamily): String = StrokeSmoothing.baseOf(idOf(family))

  fun familyById(id: String): BrushFamily {
    val smoothing = StrokeSmoothing.ofFamilyId(id).ordinal
    return when (StrokeSmoothing.baseOf(id)) {
      "ballpoint" -> ballpoints[smoothing]
      "fountain" -> fountainFamilies[smoothing][DEFAULT_PRESSURE_SENSITIVITY.ordinal]
      "highlighter" -> highlighter
      else -> pressureFamilies[smoothing][DEFAULT_PRESSURE_SENSITIVITY.ordinal]
    }
  }

  fun familyFor(
    tool: InkTool,
    sensitivity: PressureSensitivity = DEFAULT_PRESSURE_SENSITIVITY,
    smoothing: StrokeSmoothing = DEFAULT_STROKE_SMOOTHING,
  ): BrushFamily =
    when {
      tool.isHighlighter -> highlighter
      tool.style == PenStyle.BALLPOINT -> ballpoints[smoothing.ordinal]
      tool.style == PenStyle.FOUNTAIN -> fountainFamilies[smoothing.ordinal][sensitivity.ordinal]
      else -> pressureFamilies[smoothing.ordinal][sensitivity.ordinal]
    }

  /** Nib thickness as a share of its width: smaller = more contrast between thick and thin. */
  private const val NIB_THICKNESS = 0.3f

  /**
   * How the nib is turned: the classic italic-hand angle, so strokes rising to the right are
   * hairlines and strokes falling to the right are broad. (Negative because y grows downwards
   * on a screen.)
   */
  private const val NIB_ANGLE_DEGREES = -45f
}
