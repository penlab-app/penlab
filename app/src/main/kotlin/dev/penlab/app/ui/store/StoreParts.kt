package dev.penlab.app.ui.store

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.penlab.app.plugins.catalog.CatalogAction
import dev.penlab.app.plugins.catalog.CatalogController
import dev.penlab.app.plugins.catalog.CatalogController.NoteKind
import dev.penlab.app.plugins.catalog.CatalogImage
import dev.penlab.app.plugins.catalog.CatalogPage
import dev.penlab.app.plugins.catalog.CatalogPlugin
import dev.penlab.app.plugins.catalog.CatalogStore
import dev.penlab.app.plugins.catalog.CatalogStore.Button
import dev.penlab.app.plugins.catalog.CatalogStore.CheckState
import dev.penlab.app.plugins.catalog.CatalogStore.Mark
import dev.penlab.app.plugins.catalog.InstallStep
import dev.penlab.app.ui.Motion
import dev.penlab.app.ui.PenLabIcons
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles

/**
 * What one plugin's card (or page header) needs to know besides the plugin itself, gathered once by the sheet from
 * the controller, so cards stay plain functions of their inputs. The debug state preview builds these by hand.
 */
class StoreItemState(
  val action: CatalogAction,
  /** The running install's step when this plugin is the one installing. */
  val step: InstallStep?,
  val note: CatalogController.Note?,
  val installedVersionName: String?,
  val switchedOff: Boolean,
  val hasSettings: Boolean,
  /** Another plugin is installing: Get waits (one install at a time). */
  val otherBusy: Boolean,
) {
  val failed: Boolean get() = CatalogStore.failed(note?.kind, action)

  fun button(plugin: CatalogPlugin): Button = CatalogStore.button(action, plugin.versionName, step, failed, hasSettings)

  /** Starting an install waits while another plugin installs (one at a time); everything else always works. */
  fun buttonEnabled(button: Button): Boolean = !(otherBusy && (button == Button.Get || button is Button.Update || button == Button.Retry))

  /** Can be ticked in select mode: not installed (or out of date) and not installing. */
  val selectable: Boolean get() = step == null && (action == CatalogAction.INSTALL || action == CatalogAction.UPDATE)
}

/** Store pictures: the controller that fetches them and the pixel sizes to decode to, worked out once per sheet. */
class StorePictures(val catalog: CatalogController, val iconPx: Int, val shotPx: Int)

// ---- Chip -----------------------------------------------------------------------------------------------------------

/**
 * The store's one chip: a permission on a card, a permission with its reason on a plugin's page, the header's facts.
 * Outlined for what the plugin asks for (design pick 8 and 5), filled for plain facts, so both read as one family.
 */
@Composable
fun StoreChip(label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, filled: Boolean = false) {
  val scheme = MaterialTheme.colorScheme
  val shape = PenLabShapes.pill
  Row(
    modifier =
      modifier
        .heightIn(min = CHIP_HEIGHT)
        .clip(shape)
        .then(if (filled) Modifier.background(PenLabComponentTokens.chipIdleBg) else Modifier.border(PenLabLayout.hairline, scheme.outline, shape))
        .padding(horizontal = PenLabSpacing.sm + PenLabSpacing.xs / 2),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (icon != null) {
      Icon(icon, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconSmall))
      Spacer(Modifier.width(PenLabSpacing.xs + PenLabSpacing.xs / 2))
    }
    Text(label, color = scheme.onSurface, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** The "+2" after the chips that fit. */
@Composable
fun MoreChipsLabel(count: Int) {
  Text(
    "+$count",
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = PenLabTextStyles.tabularMedium,
    modifier = Modifier.padding(horizontal = PenLabSpacing.xs).semantics { contentDescription = "and $count more" },
  )
}

// ---- The install button ---------------------------------------------------------------------------------------------

/**
 * The one install button, on cards (full width) and in a plugin's page header. Its face follows [button]: Get and
 * Update are solid accent; while downloading it fills from the left with the accent and shows the percentage; Checking
 * and Installing are the pale accent and only wait; Settings / Open are neutral; Retry is outlined. Colours are the
 * look's tokens, so Blueprint and Copper, light and dark, all come from the theme.
 *
 * [progress] is read only where it is drawn (the fill in the draw phase, the percentage in its own small scope), so a
 * download tick never recomposes the card around it.
 */
@Composable
fun StoreActionButton(
  button: Button,
  description: String,
  progress: () -> Float,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  /** Words other than the button's own (the select bar's "Install 3 plugins"). */
  label: String? = null,
) {
  val scheme = MaterialTheme.colorScheme
  val face = faceOf(button, enabled)
  val container by animateColorAsState(face.container, Motion.tween(160), label = "storeButtonBg")
  val shape = PenLabShapes.pill
  val acts = enabled && CatalogStore.acts(button)
  Box(
    modifier =
      modifier
        .heightIn(min = PenLabSpacing.touchTarget)
        .clip(shape)
        .drawBehind { drawRect(container) }
        .then(if (button == Button.Retry) Modifier.border(PenLabLayout.hairline, scheme.outline, shape) else Modifier)
        .clickable(enabled = acts, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    if (button == Button.Downloading) {
      // Two copies of the percentage: pale on the track, and accent-on-accent inside the fill, which is clipped to the
      // download's fraction in the draw phase. The label stays readable wherever the fill's edge is.
      PercentLabel(progress, scheme.onPrimaryContainer)
      Box(
        Modifier
          .matchParentSize()
          .drawWithContent { clipRect(right = size.width * progress().coerceIn(0f, 1f)) { this@drawWithContent.drawContent() } }
          .background(scheme.primary),
        contentAlignment = Alignment.Center,
      ) {
        PercentLabel(progress, scheme.onPrimary)
      }
    } else {
      AnimatedContent(
        targetState = button,
        contentKey = { it::class },
        transitionSpec = { fadeIn(Motion.tween(140)) togetherWith fadeOut(Motion.tween(90)) },
        label = "storeButtonFace",
        modifier = Modifier.padding(horizontal = PenLabSpacing.lg),
      ) { shown ->
        val content = faceOf(shown, enabled).content
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
          if (shown == Button.Settings || shown == Button.Manage) {
            Icon(PenLabIcons.Settings, contentDescription = null, tint = content, modifier = Modifier.size(PenLabLayout.iconMedium))
            Spacer(Modifier.width(PenLabSpacing.sm))
          }
          Text(label ?: CatalogStore.label(shown), color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

/** "42%": its own scope, so only this text recomposes as the download moves (at most once per percent). */
@Composable
private fun PercentLabel(progress: () -> Float, color: Color) {
  val percent = (progress() * 100).toInt().coerceIn(0, 100)
  Text(
    "$percent%",
    color = color,
    style = PenLabTextStyles.tabularLabel,
    textAlign = TextAlign.Center,
    modifier = Modifier.clearAndSetSemantics { stateDescription = "$percent percent" },
  )
}

private class Face(val container: Color, val content: Color)

@Composable
private fun faceOf(button: Button, enabled: Boolean): Face {
  val scheme = MaterialTheme.colorScheme
  if (!enabled) return Face(PenLabComponentTokens.chipIdleBg, scheme.onSurfaceVariant)
  return when (button) {
    Button.Get, is Button.Update -> Face(scheme.primary, scheme.onPrimary)
    Button.Downloading, Button.Checking, Button.Installing -> Face(scheme.primaryContainer, scheme.onPrimaryContainer)
    Button.Settings, Button.Open, Button.Manage -> Face(PenLabComponentTokens.chipIdleBg, scheme.onSurface)
    Button.Retry -> Face(Color.Transparent, scheme.primary)
  }
}

// ---- The line under or above the button -------------------------------------------------------------------------

/**
 * What is happening with a plugin, in the space next to its button: the download's size and Cancel, the three checks
 * ticking one by one (the card opens to show them, design pick 10), "Android asks to confirm", "Failed. Nothing
 * installed." with the reason, the last outcome, or, at rest, the installed version or (cards only) what an update
 * brings. Height changes are animated, critically damped, through [Motion].
 */
@Composable
fun StoreStatus(
  plugin: CatalogPlugin,
  state: StoreItemState,
  progress: () -> Float,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
  /** Cards show an update's first change here; the page has a What's new section instead. */
  showWhatsNew: Boolean = true,
) {
  val scheme = MaterialTheme.colorScheme
  val colors = LocalPenLabColors.current
  Column(modifier.fillMaxWidth().animateContentSize(Motion.spring(dampingRatio = 1f, stiffness = 700f))) {
    val step = state.step
    val note = state.note
    when {
      step is InstallStep.Downloading ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          DownloadedLabel(progress, plugin.sizeBytes, Modifier.weight(1f))
          CancelButton(plugin.name, onCancel)
        }
      step is InstallStep.Checking -> {
        Text("Checked before install", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.size(PenLabSpacing.xs))
        CatalogStore.checkLines(plugin.sizeBytes, step).forEach { (text, check) -> CheckLine(text, check) }
      }
      step is InstallStep.WithAndroid ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Android asks to confirm", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
          CancelButton(plugin.name, onCancel)
        }
      state.failed && note != null ->
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
          Text("Failed. Nothing installed.", color = scheme.error, style = MaterialTheme.typography.labelLarge)
          Text(note.text, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
      note != null -> {
        val color =
          when (note.kind) {
            NoteKind.DONE -> colors.success
            NoteKind.INFO -> scheme.onSurfaceVariant
            NoteKind.WARNING -> colors.warning
            NoteKind.ERROR -> scheme.error
          }
        Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.Top) {
          if (note.kind == NoteKind.DONE) {
            Icon(PenLabIcons.CheckCircle, contentDescription = null, tint = color, modifier = Modifier.padding(top = 1.dp).size(PenLabLayout.iconSmall))
            Spacer(Modifier.width(PenLabSpacing.xs + PenLabSpacing.xs / 2))
          }
          Text(note.text, color = color, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
      }
      state.action == CatalogAction.UPDATE && showWhatsNew && CatalogStore.whatsNewLine(plugin) != null -> WhatsNewInset(plugin)
      state.action == CatalogAction.UPDATE ->
        CatalogStore.updateLine(state.installedVersionName, plugin.versionName)?.let {
          Text(it, color = scheme.onSurfaceVariant, style = PenLabTextStyles.tabularSmall)
        }
      state.action == CatalogAction.INSTALLED || state.action == CatalogAction.OPEN ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(PenLabIcons.CheckCircle, contentDescription = null, tint = colors.success, modifier = Modifier.size(PenLabLayout.iconSmall))
          Spacer(Modifier.width(PenLabSpacing.xs + PenLabSpacing.xs / 2))
          Text(
            CatalogStore.installedLine(state.installedVersionName ?: plugin.versionName, state.switchedOff),
            color = scheme.onSurfaceVariant,
            style = PenLabTextStyles.tabularSmall,
          )
        }
      else -> Unit
    }
  }
}

/** Pick 7's inset: "New in 1.0 · It won't start while ...", on the card of a plugin with an update. */
@Composable
private fun WhatsNewInset(plugin: CatalogPlugin) {
  val scheme = MaterialTheme.colorScheme
  val news = CatalogPage.whatsNew(plugin) ?: return
  Text(
    buildAnnotatedString {
      withStyle(SpanStyle(color = scheme.onSurface, fontWeight = FontWeight.SemiBold)) { append("New in ${news.version}") }
      append(" · ")
      append(news.items.first())
    },
    color = scheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
    maxLines = 3,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.fillMaxWidth().clip(PenLabShapes.small).background(PenLabComponentTokens.chipIdleBg).padding(PenLabSpacing.sm + PenLabSpacing.xs / 2),
  )
}

/** "2.2 of 5.3 MB": recomposes alone as the download moves. */
@Composable
private fun DownloadedLabel(progress: () -> Float, sizeBytes: Long, modifier: Modifier) {
  Text(CatalogStore.downloadedLine(progress(), sizeBytes), color = MaterialTheme.colorScheme.onSurfaceVariant, style = PenLabTextStyles.tabularSmall, modifier = modifier)
}

@Composable
private fun CancelButton(name: String, onCancel: () -> Unit) {
  TextButton(
    onClick = onCancel,
    contentPadding = PaddingValues(horizontal = PenLabSpacing.md),
    modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).semantics { contentDescription = "Cancel installing $name" },
  ) {
    Text("Cancel", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun CheckLine(text: String, state: CheckState) {
  val scheme = MaterialTheme.colorScheme
  val colors = LocalPenLabColors.current
  val stateWord =
    when (state) {
      CheckState.PASSED -> "passed"
      CheckState.RUNNING -> "checking"
      CheckState.WAITING -> "waiting"
      CheckState.LATER -> "after install"
    }
  Row(
    Modifier.heightIn(min = CHECK_ROW).clearAndSetSemantics { contentDescription = "$text, $stateWord" },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(PenLabLayout.iconSmall), contentAlignment = Alignment.Center) {
      when (state) {
        CheckState.PASSED -> Icon(PenLabIcons.CheckBare, contentDescription = null, tint = colors.success, modifier = Modifier.size(PenLabLayout.iconSmall))
        CheckState.RUNNING -> CircularProgressIndicator(modifier = Modifier.size(PenLabSpacing.md), strokeWidth = PenLabLayout.ringSelected, color = scheme.primary)
        CheckState.WAITING -> Icon(PenLabIcons.CircleDashed, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconSmall))
        CheckState.LATER -> Icon(PenLabIcons.Clock, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconSmall))
      }
    }
    Spacer(Modifier.width(PenLabSpacing.sm))
    Text(
      text,
      color = if (state == CheckState.PASSED) scheme.onSurface else scheme.onSurfaceVariant,
      style = PenLabTextStyles.tabularSmall,
    )
  }
}

// ---- Icon tile and pictures -----------------------------------------------------------------------------------------

/**
 * The plugin's icon from the catalog when it has one, else a mark for its category, on a tinted square. Decorative:
 * the plugin's name is always next to it.
 */
@Composable
fun PluginIconTile(plugin: CatalogPlugin, pictures: StorePictures, size: Dp) {
  val scheme = MaterialTheme.colorScheme
  val icon = plugin.listing?.icon
  val mark = packageIcon(plugin.packageName) ?: categoryIcon(CatalogPage.category(plugin))
  Box(
    Modifier.size(size).clip(PenLabShapes.medium).background(scheme.primary.copy(alpha = ICON_TINT)),
    contentAlignment = Alignment.Center,
  ) {
    if (icon != null) {
      CatalogPicture(icon, pictures, pictures.iconPx, contentDescription = null, modifier = Modifier.size(size), fallback = mark)
    } else {
      Icon(mark, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(size * 0.5f))
    }
  }
}

/**
 * A picture from the catalog, fetched and decoded off the main thread by the controller (which checks the address
 * against the catalog's URL policy). Until it arrives the space it will take is already there, so nothing jumps.
 */
@Composable
fun CatalogPicture(
  image: CatalogImage,
  pictures: StorePictures,
  maxSidePx: Int,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  fallback: ImageVector? = null,
) {
  val bitmap by produceState<ImageBitmap?>(null, image.url, maxSidePx) {
    pictures.catalog.loadPicture(image.url, maxSidePx) { value = it?.asImageBitmap() }
  }
  val described = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
  Box(modifier.then(described), contentAlignment = Alignment.Center) {
    val shown = bitmap
    if (shown != null) {
      Image(shown, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
    } else if (fallback != null) {
      Icon(fallback, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(PenLabLayout.iconLarge))
    }
  }
}

/** A dashed outline (the "Install from a file" tile), its path effect made once per size. */
fun Modifier.dashedOutline(color: Color, radius: Dp): Modifier =
  drawWithCache {
    val stroke = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
    val r = CornerRadius(radius.toPx())
    onDrawBehind { drawRoundRect(color, cornerRadius = r, style = stroke) }
  }

/** The Phosphor icon for a store mark. */
fun markIcon(mark: Mark): ImageVector =
  when (mark) {
    Mark.MICROPHONE -> PenLabIcons.Microphone
    Mark.NOTIFICATIONS -> PenLabIcons.Bell
    Mark.SCREEN -> PenLabIcons.Screencast
    Mark.INTERNET -> PenLabIcons.Globe
    Mark.CAMERA -> PenLabIcons.Camera
    Mark.FILES -> PenLabIcons.Folder
    Mark.SHIELD -> PenLabIcons.ShieldCheck
    Mark.PAGE -> PenLabIcons.FrameCorners
    Mark.PAUSE -> PenLabIcons.Pause
    Mark.OFFLINE -> PenLabIcons.Offline
    Mark.KEY -> PenLabIcons.Key
    Mark.MATHS -> PenLabIcons.Function
    Mark.IMAGE -> PenLabIcons.Image
    Mark.AI -> PenLabIcons.Sparkles
    Mark.IMPORT -> PenLabIcons.FilePlus
    Mark.PEN -> PenLabIcons.Pen
    Mark.CLOCK -> PenLabIcons.Clock
    Mark.VIDEO -> PenLabIcons.VideoCamera
    Mark.SETTINGS -> PenLabIcons.Settings
    Mark.CHECK -> PenLabIcons.CheckBare
  }

/**
 * A mark for one of the plugins from the PenLab plugins repository whose category mark would be misleading: the
 * screen recorder shares the "Recording" category with lecture audio, but records video. Null for everything else,
 * which then gets its category's mark. A picture in the listing (icon) always wins over both.
 */
private fun packageIcon(packageName: String): ImageVector? =
  when (packageName) {
    "dev.penlab.recorder" -> PenLabIcons.VideoCamera
    else -> null
  }

/**
 * A mark for a category name from the catalog. Generic on purpose: the categories are the plugin authors' words,
 * and an unknown one gets the plugin mark.
 */
fun categoryIcon(category: String?): ImageVector =
  when (category?.trim()?.lowercase()) {
    null -> PenLabIcons.GridView
    "import" -> PenLabIcons.FilePlus
    "export" -> PenLabIcons.Export
    "images", "pictures", "photos" -> PenLabIcons.Image
    "recording", "audio" -> PenLabIcons.Microphone
    "video" -> PenLabIcons.VideoCamera
    "handwriting", "writing" -> PenLabIcons.Pen
    "maths", "math" -> PenLabIcons.Function
    "ai" -> PenLabIcons.Sparkles
    else -> PenLabIcons.Plugin
  }

/** Chip height: smaller than a control on purpose, chips here are not tappable. */
private val CHIP_HEIGHT = 28.dp

/** One line of the checks list. */
private val CHECK_ROW = 22.dp

/** How strongly the icon square is tinted with the accent. */
private const val ICON_TINT = 0.14f
