package dev.penlab.app.demo

import dev.penlab.app.ink.InkTool
import dev.penlab.app.ink.PenStyle

/**
 * The tool demo clips as scripts (debug builds only). Each one runs on a 960 x 600 px "stage"
 * in the middle of the canvas; the recording is cropped to exactly that area and scaled to
 * 480 x 300 (see tools/demos/). A script starts on a blank page and ends holding the result;
 * the player clears the page afterwards, and the clip's last half second fades to blank so it
 * loops without a jump.
 *
 * Plain Kotlin (InkTool is a plain data class), so tests can check every script on the JVM.
 */
object DemoScripts {
  const val STAGE_W = 960f
  const val STAGE_H = 600f

  /** Ink colours are paper colours: shown lightness-inverted on the dark page (black reads as white). */
  private const val BLACK = 0xFF111111.toInt()
  private const val BLUE = 0xFF1565C0.toInt()
  private const val YELLOW = 0x66FFD600

  val pen = InkTool(InkTool.Kind.PEN, BLACK, 2.6f, PenStyle.PRESSURE)
  private val fountainBlue = InkTool(InkTool.Kind.PEN, BLUE, 3.4f, PenStyle.FOUNTAIN)
  private val highlighter = InkTool(InkTool.Kind.HIGHLIGHTER, YELLOW, 24f)
  private val areaEraser = InkTool(InkTool.Kind.ERASER, 0, 14f, partialErase = false)
  private val partialEraser = InkTool(InkTool.Kind.ERASER, 0, 8f, partialErase = true)
  private val lasso = InkTool(InkTool.Kind.LASSO, 0, 0f)

  private const val X_HEIGHT = 90f
  private const val BASELINE = 345f
  private const val HOLD_MS = 900L // the last 450 ms of it fade out in the clip

  /** Every script by name (the name is also the clip's file name: `demos/<name>.mp4`). */
  val all: Map<String, DemoScript> by lazy {
    listOf(pens(), highlighter(), eraser(), partialEraser(), lasso(), shapes(), laser(), ruler()).associateBy { it.name }
  }

  /** "ideas", centred on the stage; returns the strokes and where each letter group ended. */
  private fun ideas(t: InkTimeline, speed: Float = 1f): Float {
    val width = 5.6f * X_HEIGHT
    return t.write("ideas", (STAGE_W - width) / 2f, BASELINE, X_HEIGHT, speed)
  }

  private fun pens() = DemoScript(
    "pens",
    listOf(
      DemoStep.UseTool(pen),
      DemoStep.Draw(InkTimeline(Hand(seed = 11)).apply { ideas(this, speed = 1.35f) }.strokes),
      DemoStep.UseTool(fountainBlue),
      DemoStep.Draw(
        InkTimeline(Hand(seed = 12)).apply {
          path(listOf(Pt(215f, 400f), Pt(380f, 412f), Pt(560f, 404f), Pt(760f, 388f)), speed = 1.9f)
        }.strokes,
      ),
      DemoStep.Wait(HOLD_MS),
    ),
  )

  private fun highlighter() = DemoScript(
    "highlighter",
    listOf(
      DemoStep.UseTool(pen),
      DemoStep.Draw(InkTimeline(Hand(seed = 21)).apply { write("notes", 250f, BASELINE, X_HEIGHT, speed = 1.7f) }.strokes),
      DemoStep.Wait(250),
      DemoStep.UseTool(highlighter),
      DemoStep.Draw(
        InkTimeline(Hand(seed = 22)).apply {
          path(listOf(Pt(225f, BASELINE - 40f), Pt(450f, BASELINE - 44f), Pt(735f, BASELINE - 38f)), speed = 1.2f, pressure = 0.5f)
        }.strokes,
      ),
      DemoStep.Wait(HOLD_MS),
    ),
  )

  private fun eraser() = DemoScript(
    "eraser",
    listOf(
      DemoStep.UseTool(pen),
      DemoStep.Draw(InkTimeline(Hand(seed = 31)).apply { ideas(this, speed = 1.9f) }.strokes),
      DemoStep.Wait(250),
      DemoStep.UseTool(areaEraser),
      DemoStep.Draw(
        InkTimeline(Hand(seed = 32)).apply {
          val zig = listOf(560f to 270f, 600f to 360f, 640f to 262f, 680f to 362f, 720f to 268f, 750f to 350f)
          path(zig.map { Pt(it.first, it.second) }, speed = 1.5f)
        }.strokes,
      ),
      DemoStep.Wait(HOLD_MS),
    ),
  )

  private fun partialEraser() = DemoScript(
    "partial-eraser",
    listOf(
      DemoStep.UseTool(pen),
      DemoStep.Draw(InkTimeline(Hand(seed = 41)).apply { ideas(this, speed = 1.9f) }.strokes),
      DemoStep.Wait(250),
      DemoStep.UseTool(partialEraser),
      DemoStep.Draw(
        InkTimeline(Hand(seed = 42)).apply {
          path(listOf(Pt(200f, BASELINE - 42f), Pt(480f, BASELINE - 46f), Pt(770f, BASELINE - 40f)), speed = 1.1f)
        }.strokes,
      ),
      DemoStep.Wait(HOLD_MS),
    ),
  )

  private fun lasso(): DemoScript {
    val write = InkTimeline(Hand(seed = 51))
    val start = 255f
    val bStart = write.write("a + ", start, BASELINE, X_HEIGHT, speed = 1.9f)
    val bEnd = write.write("b", bStart, BASELINE, X_HEIGHT, speed = 1.9f)
    val cx = (bStart + bEnd) / 2f
    val cy = BASELINE - 0.85f * X_HEIGHT
    val loop = InkTimeline(Hand(seed = 52)).apply { path(looseLoop(cx, cy, 78f, 118f), speed = 1.5f) }
    val move = InkTimeline(Hand(seed = 53)).apply {
      path(listOf(Pt(cx, cy), Pt(cx + 40f, cy + 15f), Pt(cx + 95f, cy + 30f)), speed = 0.7f, holdAtEndMs = 120.0)
    }
    return DemoScript(
      "lasso",
      listOf(
        DemoStep.UseTool(pen),
        DemoStep.Draw(write.strokes),
        DemoStep.Wait(250),
        DemoStep.UseTool(lasso),
        DemoStep.Draw(loop.strokes),
        DemoStep.Wait(250),
        DemoStep.Draw(move.strokes),
        DemoStep.Wait(200),
        // Resize from the selection's bottom-right handle, wherever the box ended up.
        DemoStep.Dynamic { ctx ->
          val box = ctx.selection ?: return@Dynamic emptyList()
          val corner = Pt(box.right, box.bottom)
          InkTimeline(Hand(seed = 54)).apply {
            path(listOf(corner, Pt(corner.x + 30f, corner.y + 28f), Pt(corner.x + 70f, corner.y + 62f)), speed = 0.6f, holdAtEndMs = 120.0)
          }.strokes
        },
        DemoStep.Wait(HOLD_MS),
      ),
    )
  }

  private fun shapes(): DemoScript {
    val circle = InkTimeline(Hand(seed = 61, wobble = 0f)).apply {
      // A rough circle that overshoots its start, then the pen holds still: it snaps to a circle.
      path(looseLoop(320f, 300f, 120f, 112f, seed = 62, points = 12), speed = 1.7f, holdAtEndMs = 650.0)
    }
    val triangle = InkTimeline(Hand(seed = 63)).apply {
      path(
        listOf(Pt(560f, 410f), Pt(632f, 300f), Pt(702f, 186f), Pt(770f, 298f), Pt(838f, 408f), Pt(700f, 413f), Pt(556f, 407f)),
        speed = 1.6f,
        holdAtEndMs = 650.0,
      )
    }
    return DemoScript(
      "shapes",
      listOf(
        DemoStep.UseTool(pen),
        DemoStep.Draw(circle.strokes),
        DemoStep.Wait(200),
        DemoStep.Draw(triangle.strokes),
        DemoStep.Wait(HOLD_MS),
      ),
    )
  }

  private fun laser() = DemoScript(
    "laser",
    listOf(
      DemoStep.UseTool(pen),
      DemoStep.Draw(InkTimeline(Hand(seed = 71)).apply { ideas(this, speed = 2.0f) }.strokes),
      DemoStep.Wait(300),
      DemoStep.Laser(true),
      DemoStep.Draw(
        InkTimeline(Hand(seed = 72)).apply {
          path(listOf(Pt(230f, 420f), Pt(400f, 432f), Pt(560f, 425f), Pt(640f, 360f), Pt(600f, 250f), Pt(500f, 240f), Pt(470f, 320f), Pt(560f, 395f), Pt(720f, 410f)), speed = 1.3f, pressure = 0.4f)
        }.strokes,
      ),
      DemoStep.Wait(600),
      DemoStep.Laser(false),
      DemoStep.Wait(400), // the laser trail fades
    ),
  )

  private fun ruler() = DemoScript(
    "ruler",
    listOf(
      DemoStep.Ruler(true),
      DemoStep.Wait(300),
      DemoStep.UseTool(pen),
      // A loose freehand line along the ruler's top edge: the ink lands exactly on the edge.
      DemoStep.Dynamic { ctx ->
        val edge = ctx.rulerTopEdge ?: return@Dynamic emptyList()
        InkTimeline(Hand(seed = 81)).apply {
          path(listOf(Pt(170f, edge - 14f), Pt(380f, edge - 6f), Pt(600f, edge - 16f), Pt(800f, edge - 9f)), speed = 0.75f)
        }.strokes
      },
      DemoStep.Wait(HOLD_MS),
      // The ruler stays up: the clip loops back to the blank page *with* the ruler. The next
      // script puts it away (DemoPlayer.start).
    ),
    stageFollowsRuler = true,
  )
}

/** A named demo: the steps run one after another on a blank page. */
data class DemoScript(
  val name: String,
  val steps: List<DemoStep>,
  /** The stage is centred on the ruler instead of the canvas (the ruler appears where the canvas puts it). */
  val stageFollowsRuler: Boolean = false,
)

/** What a [DemoStep.Dynamic] step may read, in stage pixels. */
class DemoContext(val selection: Box?, val rulerTopEdge: Float?)

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)

sealed interface DemoStep {
  data class UseTool(val tool: InkTool) : DemoStep

  /** Strokes with their own timeline; played from this step's start, keeping the gaps between strokes. */
  data class Draw(val strokes: List<PenStroke>) : DemoStep

  data class Wait(val ms: Long) : DemoStep

  data class Laser(val on: Boolean) : DemoStep

  data class Ruler(val visible: Boolean) : DemoStep

  /** Strokes built when the step runs, from where things are on screen (a selection's handle, the ruler). */
  class Dynamic(val build: (DemoContext) -> List<PenStroke>) : DemoStep
}
