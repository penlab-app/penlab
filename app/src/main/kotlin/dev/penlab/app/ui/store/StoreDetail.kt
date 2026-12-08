package dev.penlab.app.ui.store

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.penlab.app.plugins.catalog.CatalogAction
import dev.penlab.app.plugins.catalog.CatalogChecks
import dev.penlab.app.plugins.catalog.CatalogClip
import dev.penlab.app.plugins.catalog.CatalogImage
import dev.penlab.app.plugins.catalog.CatalogPage
import dev.penlab.app.plugins.catalog.CatalogPlugin
import dev.penlab.app.plugins.catalog.CatalogStore
import dev.penlab.app.ui.PenLabIcons
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles
import dev.penlab.app.ui.theme.TitleFont

/**
 * A plugin's page (design pick 4, "hero band, two columns", with pick 5's capability grid and chips). The band
 * carries the icon, name, line, facts as chips and the same install button as the cards, with its status under it.
 * Left column: screenshots when the listing has any, About, "What it can do" as tiles. Right column: permissions
 * (the cards' chip, with the reason under it), what's new, details and what PenLab checks before installing.
 * Sections the catalog says nothing about are left out. A narrow window stacks everything in one column.
 */
@Composable
fun StoreDetail(
  plugin: CatalogPlugin,
  state: StoreItemState,
  pictures: StorePictures,
  publisher: String?,
  narrow: Boolean,
  progress: () -> Float,
  onAction: () -> Unit,
  onCancel: () -> Unit,
  onBack: () -> Unit,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().padding(start = PenLabSpacing.xs, end = PenLabSpacing.md, top = PenLabSpacing.sm, bottom = PenLabSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
      TextButton(onClick = onBack, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget), contentPadding = PaddingValues(horizontal = PenLabSpacing.md)) {
        Icon(PenLabIcons.Back, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(PenLabLayout.iconMedium))
        Spacer(Modifier.width(PenLabSpacing.sm))
        Text("Get plugins", color = scheme.onSurface, style = MaterialTheme.typography.labelLarge)
      }
      Spacer(Modifier.weight(1f))
      PenLabIconButton(icon = PenLabIcons.Close, contentDescription = "Close Get plugins", onClick = onDismiss)
    }
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
      Hero(plugin, state, pictures, publisher, narrow, progress, onAction, onCancel)
      HorizontalDivider(color = scheme.outlineVariant, thickness = PenLabLayout.hairline)
      if (narrow) {
        Column(Modifier.padding(PenLabSpacing.xl)) {
          LeftColumn(plugin, pictures, tilesPerRow = 2)
          RightColumn(plugin, state, publisher)
        }
      } else {
        Row(Modifier.padding(horizontal = PenLabSpacing.xl, vertical = PenLabSpacing.lg), horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.xxl)) {
          Column(Modifier.weight(0.62f)) { LeftColumn(plugin, pictures, tilesPerRow = 3) }
          Column(Modifier.weight(0.38f)) { RightColumn(plugin, state, publisher) }
        }
      }
      Spacer(Modifier.height(PenLabSpacing.lg))
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(
  plugin: CatalogPlugin,
  state: StoreItemState,
  pictures: StorePictures,
  publisher: String?,
  narrow: Boolean,
  progress: () -> Float,
  onAction: () -> Unit,
  onCancel: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val action: @Composable (Modifier) -> Unit = { m -> HeroAction(plugin, state, progress, onAction, onCancel, m) }
  Column(Modifier.fillMaxWidth().background(scheme.surfaceContainer).padding(horizontal = PenLabSpacing.xl, vertical = PenLabSpacing.xl)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      PluginIconTile(plugin, pictures, HERO_ICON)
      Spacer(Modifier.width(PenLabSpacing.xl))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PenLabSpacing.xs)) {
        Text(
          plugin.name,
          color = scheme.onSurface,
          style = MaterialTheme.typography.headlineMedium.copy(fontFamily = TitleFont),
          modifier = Modifier.semantics { heading() },
        )
        CatalogPage.cardLine(plugin).takeIf { it.isNotEmpty() }?.let {
          Text(it, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(PenLabSpacing.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.sm), verticalArrangement = Arrangement.spacedBy(PenLabSpacing.xs)) {
          CatalogPage.category(plugin).takeIf { it.isNotEmpty() }?.let { StoreChip(it, filled = true) }
          StoreChip(plugin.versionName, filled = true)
          StoreChip(CatalogChecks.sizeLabel(plugin.sizeBytes), filled = true)
          publisher?.let { StoreChip(it, filled = true) }
        }
      }
      if (!narrow) {
        Spacer(Modifier.width(PenLabSpacing.xl))
        action(Modifier.width(HERO_ACTION))
      }
    }
    if (narrow) {
      Spacer(Modifier.height(PenLabSpacing.lg))
      action(Modifier.fillMaxWidth())
    }
  }
}

/** The button, and under it what is happening (or what to expect: Android's own confirm). */
@Composable
private fun HeroAction(plugin: CatalogPlugin, state: StoreItemState, progress: () -> Float, onAction: () -> Unit, onCancel: () -> Unit, modifier: Modifier) {
  val scheme = MaterialTheme.colorScheme
  val button = state.button(plugin)
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    StoreActionButton(
      button = button,
      description = CatalogStore.description(button, plugin.name, plugin.sizeBytes),
      progress = progress,
      onClick = if (button == CatalogStore.Button.Downloading) onCancel else onAction,
      enabled = state.buttonEnabled(button),
      modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(PenLabSpacing.sm))
    if (state.step == null && state.note == null && state.action == CatalogAction.INSTALL) {
      Text("Android asks to confirm", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    } else {
      StoreStatus(plugin, state, progress, onCancel, showWhatsNew = false)
    }
    if (state.switchedOff && state.step == null) {
      Text("Switch it on in Settings › Plugins.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = PenLabSpacing.xs))
    }
  }
}

@Composable
private fun LeftColumn(plugin: CatalogPlugin, pictures: StorePictures, tilesPerRow: Int) {
  val scheme = MaterialTheme.colorScheme
  val listing = plugin.listing
  val shots = listing?.screenshots.orEmpty()
  val clips = listing?.clips.orEmpty()
  val noMedia = shots.isEmpty() && clips.isEmpty()
  if (!noMedia) {
    ScreenshotStrip(clips, shots, plugin.name, pictures)
  }
  val paragraphs = CatalogPage.paragraphs(plugin)
  if (paragraphs.isNotEmpty()) {
    SectionTitle("About", first = noMedia)
    Column(verticalArrangement = Arrangement.spacedBy(PenLabSpacing.md), modifier = Modifier.widthIn(max = MEASURE)) {
      paragraphs.forEach { Text(it, color = scheme.onSurface, style = MaterialTheme.typography.bodyMedium) }
    }
  }
  listing?.features?.takeIf { it.isNotEmpty() }?.let { features ->
    SectionTitle("What it can do", first = noMedia && paragraphs.isEmpty())
    CapabilityGrid(features, tilesPerRow)
  }
  listing?.sourceUrl?.let { url ->
    val uri = LocalUriHandler.current
    TextButton(onClick = { runCatching { uri.openUri(url) } }, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget), contentPadding = PaddingValues(horizontal = 0.dp)) {
      Text("View the source code", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
    }
  }
}

/** Pick 5's tiles: a mark and one line each, [perRow] across, every tile in a row as tall as the tallest. */
@Composable
private fun CapabilityGrid(features: List<String>, perRow: Int) {
  val scheme = MaterialTheme.colorScheme
  Column(verticalArrangement = Arrangement.spacedBy(GRID_GAP)) {
    features.chunked(perRow).forEach { row ->
      Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(GRID_GAP)) {
        row.forEach { feature ->
          Column(Modifier.weight(1f).fillMaxHeight().clip(PenLabShapes.medium).background(storeCardBg()).padding(PenLabSpacing.md)) {
            Icon(markIcon(CatalogStore.featureMark(feature)), contentDescription = null, tint = scheme.primary, modifier = Modifier.size(PenLabLayout.iconMedium))
            Spacer(Modifier.height(PenLabSpacing.sm))
            Text(feature, color = scheme.onSurface, style = MaterialTheme.typography.bodySmall)
          }
        }
        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
      }
    }
  }
}

@Composable
private fun RightColumn(plugin: CatalogPlugin, state: StoreItemState, publisher: String?) {
  val scheme = MaterialTheme.colorScheme
  var first = true
  fun takeFirst(): Boolean = first.also { first = false }
  when (val permissions = CatalogPage.permissions(plugin)) {
    is CatalogPage.Permissions.Listed -> {
      SectionTitle("Permissions", first = takeFirst())
      Column(verticalArrangement = Arrangement.spacedBy(PenLabSpacing.md)) {
        permissions.notes.forEach { note ->
          Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(PenLabSpacing.xs + PenLabSpacing.xs / 2)) {
            StoreChip(note.label, icon = markIcon(CatalogStore.permissionMark(note.name)))
            Text(note.why, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
    is CatalogPage.Permissions.None -> {
      SectionTitle("Permissions", first = takeFirst())
      Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(PenLabSpacing.xs + PenLabSpacing.xs / 2)) {
        StoreChip("No permissions", icon = PenLabIcons.ShieldCheck)
        Text(permissions.text, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
      }
    }
    CatalogPage.Permissions.Unknown -> Unit
  }

  CatalogPage.whatsNew(plugin)?.let { news ->
    SectionTitle("What's new in ${news.version}", first = takeFirst())
    Column(verticalArrangement = Arrangement.spacedBy(PenLabSpacing.sm)) {
      news.items.forEach { item ->
        Row {
          Text("–", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(PenLabSpacing.md).clearAndSetSemantics {})
          Text(item, color = scheme.onSurface, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        }
      }
    }
  }

  SectionTitle("Details", first = takeFirst())
  Column(verticalArrangement = Arrangement.spacedBy(PenLabSpacing.sm)) {
    val facts = CatalogPage.facts(plugin, state.installedVersionName) + listOfNotNull(publisher?.let { CatalogPage.Fact("Publisher", it) })
    facts.forEach { fact ->
      Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(fact.label, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(FACT_LABEL).alignByBaseline())
        Column(Modifier.weight(1f).alignByBaseline(), verticalArrangement = Arrangement.spacedBy(PenLabSpacing.xs)) {
          val bullet = if (fact.lines.size > 1) "•  " else ""
          fact.lines.forEach { Text(bullet + it, color = scheme.onSurface, style = PenLabTextStyles.tabularBody.merge(MaterialTheme.typography.bodySmall)) }
        }
      }
    }
  }
  Spacer(Modifier.height(PenLabSpacing.lg))
  Text(
    buildAnnotatedString {
      append("Checked before install: ")
      withStyle(SpanStyle(color = scheme.onSurface, fontWeight = FontWeight.SemiBold)) { append("size, SHA-256, signing certificate") }
      append(". Android asks before anything is installed.")
    },
    color = scheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
  )
}

@Composable
private fun SectionTitle(text: String, first: Boolean) {
  Text(
    text,
    color = MaterialTheme.colorScheme.onSurface,
    style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.padding(top = if (first) PenLabSpacing.sm else PenLabSpacing.xl, bottom = PenLabSpacing.md).semantics { heading() },
  )
}

/**
 * The example clips first, then the screenshots, in the listing's order, at one height; each keeps its own shape and
 * has its caption under it. Only the clip most in view plays (see [ClipStripState]).
 */
@Composable
private fun ScreenshotStrip(clips: List<CatalogClip>, shots: List<CatalogImage>, name: String, pictures: StorePictures) {
  val scheme = MaterialTheme.colorScheme
  val strip = remember(clips) { ClipStripState() }
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = PenLabSpacing.sm), horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.md)) {
    clips.forEachIndexed { i, clip ->
      StoreClip(clip, i, clips.size, name, pictures, strip, SHOT_HEIGHT)
    }
    shots.forEachIndexed { i, shot ->
      val aspect = shot.width.toFloat() / shot.height
      val width = SHOT_HEIGHT * aspect
      val maxSide = if (aspect >= 1f) (pictures.shotPx * aspect).toInt() else pictures.shotPx
      Column(Modifier.width(width)) {
        CatalogPicture(
          image = shot,
          pictures = pictures,
          maxSidePx = maxSide,
          contentDescription = shot.caption.ifEmpty { "$name, screenshot ${i + 1} of ${shots.size}" },
          modifier = Modifier.width(width).height(SHOT_HEIGHT).clip(PenLabShapes.medium).background(storeCardBg()),
        )
        if (shot.caption.isNotEmpty()) {
          Text(
            shot.caption,
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = PenLabSpacing.xs).clearAndSetSemantics {},
          )
        }
      }
    }
  }
}

/** Icon size in the hero band. */
private val HERO_ICON = 88.dp

/** Width of the hero's button column. */
private val HERO_ACTION = 220.dp

/** Height of the screenshots strip (the pixel size to decode to is worked out from it once per sheet). */
val SHOT_HEIGHT = 200.dp

/** Longest line of the page's text (about 75 characters of body text). */
private val MEASURE = 600.dp

/** Width of the label column in Details. */
private val FACT_LABEL = 112.dp
