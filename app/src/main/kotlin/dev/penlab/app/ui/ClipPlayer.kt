package dev.penlab.app.ui

import android.content.Context
import android.graphics.Outline
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Short, silent, looping example clips: the tool demos in the hover card, and the
 * example clips on a plugin's page in Get plugins.
 *
 * Android's own MediaPlayer on a TextureView: no extra library, hardware decoding, and a view that
 * clips and fades with the card (a SurfaceView would not). Nothing is decoded until a clip is
 * shown, the player is released when the clip leaves the screen, and clips never have sound.
 *
 * A clip comes from the app's assets or from a local file only. The store must download a
 * listing's clip with its own checked downloader (address rule, redirects, size cap) and hand
 * the file here; MediaPlayer never fetches a URL itself.
 */
sealed interface ClipSource {
  data class Asset(val path: String) : ClipSource

  data class LocalFile(val file: File) : ClipSource
}

/**
 * One MediaPlayer drawing into one TextureView. Plays [ClipSource]s in turn (one loops);
 * [view] stays transparent until the first frame is on screen, so whatever is behind it (a
 * poster) shows meanwhile.
 */
class ClipPlayer(private val context: Context) : TextureView.SurfaceTextureListener {
  val view: TextureView = TextureView(context).apply {
    surfaceTextureListener = this@ClipPlayer
    isOpaque = false
    alpha = 0f
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
  }

  private var player: MediaPlayer? = null
  private var surface: Surface? = null
  private var sources: List<ClipSource> = emptyList()
  private var index = 0
  private var released = false

  /** Shows [clips] (in turn, looping). The same list again does nothing. */
  fun play(clips: List<ClipSource>) {
    if (clips == sources || released) return
    sources = clips
    index = 0
    view.alpha = 0f
    if (clips.isEmpty()) player?.reset() else if (surface != null) start()
    // (An empty list also clears [sources], so showing the same clip again later restarts it instead of being
    // taken for "the same list again".)
  }

  fun release() {
    released = true
    player?.release()
    player = null
    surface?.release()
    surface = null
  }

  private fun start() {
    val source = sources.getOrNull(index) ?: return
    val mp = player ?: MediaPlayer().also { mp ->
      player = mp
      mp.setOnPreparedListener { it.start() }
      mp.setOnInfoListener { _, what, _ ->
        if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) view.alpha = 1f
        false
      }
      mp.setOnCompletionListener {
        // Several clips: the next one (a single clip loops on its own and never completes).
        index = (index + 1) % sources.size
        start()
      }
      mp.setOnErrorListener { _, what, extra ->
        Log.w(TAG, "clip failed ($what/$extra): ${sources.getOrNull(index)}")
        view.alpha = 0f
        true
      }
    }
    try {
      mp.reset()
      when (source) {
        is ClipSource.Asset -> context.assets.openFd(source.path).use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        is ClipSource.LocalFile -> mp.setDataSource(source.file.path)
      }
      mp.setSurface(surface)
      mp.setVolume(0f, 0f) // clips are silent; this keeps a stray audio track silent too
      mp.isLooping = sources.size == 1
      mp.prepareAsync()
    } catch (e: Exception) {
      Log.w(TAG, "cannot play $source", e)
      view.alpha = 0f
    }
  }

  override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
    if (released) return
    surface = Surface(texture)
    if (sources.isNotEmpty()) start()
  }

  override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
    player?.setSurface(null)
    surface?.release()
    surface = null
    return true
  }

  override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

  override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

  companion object {
    private const val TAG = "PenLabClip"
  }
}

/**
 * A clip in a Compose layout, for the plugin page's screenshot strip (inside the Settings dialog,
 * where it may take touches like any picture). Muted, looping; [still] (reduced motion) shows
 * only [poster]. The player exists only while this is on screen.
 */
@Composable
fun LoopingClip(
  clips: List<ClipSource>,
  modifier: Modifier = Modifier,
  still: Boolean = !Motion.enabled,
  poster: ImageBitmap? = null,
  contentDescription: String? = null,
) {
  Box(modifier.then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier.clearAndSetSemantics {})) {
    if (poster != null) Image(poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    if (!still && clips.isNotEmpty()) {
      val context = LocalContext.current
      val player = remember { ClipPlayer(context) }
      DisposableEffect(player) { onDispose { player.release() } }
      AndroidView(factory = { player.view }, modifier = Modifier.fillMaxSize(), update = { player.play(clips) })
    }
  }
}

/**
 * The hover card's clip surface. It lives in the activity's content frame, above the Compose
 * view, NOT inside Compose: an AndroidView in the card would take part in Compose's hit testing
 * and swallow a pen that lands on the card, so the start of a stroke could be lost. A plain view
 * that is not clickable passes every touch and hover on to the views below it.
 */
class ClipOverlay(private val content: ViewGroup, cornerRadiusPx: Float) {
  val player = ClipPlayer(content.context)

  init {
    player.view.apply {
      isClickable = false
      isFocusable = false
      outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
      }
      clipToOutline = true
    }
  }

  /** Places the surface over window rect ([left], [top], [width] x [height]). */
  fun place(left: Int, top: Int, width: Int, height: Int) {
    val v = player.view
    if (v.parent == null) content.addView(v, FrameLayout.LayoutParams(width, height))
    val loc = IntArray(2)
    content.getLocationInWindow(loc)
    val lp = v.layoutParams
    if (lp.width != width || lp.height != height) {
      lp.width = width
      lp.height = height
      v.layoutParams = lp
    }
    v.translationX = (left - loc[0]).toFloat()
    v.translationY = (top - loc[1]).toFloat()
  }

  /**
   * Stops the clip and hides the surface until the next [ClipPlayer.play] (whose first frame shows it again). For
   * a card that stays up but no longer has a clip window, e.g. after moving to a text-only tool.
   */
  fun hide() {
    player.play(emptyList())
    player.view.alpha = 0f
  }

  fun release() {
    player.release()
    (player.view.parent as? ViewGroup)?.removeView(player.view)
  }
}

/** A poster frame from the app's assets, decoded off the main thread; null while loading or when missing. */
@Composable
internal fun rememberAssetPoster(path: String?): ImageBitmap? {
  val context = LocalContext.current
  var bitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }
  LaunchedEffect(path) {
    if (path == null) return@LaunchedEffect
    bitmap = withContext(Dispatchers.IO) {
      runCatching { context.assets.open(path).use { android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
    }
  }
  return bitmap
}
