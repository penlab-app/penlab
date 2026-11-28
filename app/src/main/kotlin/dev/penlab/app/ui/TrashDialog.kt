package dev.penlab.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import dev.penlab.app.notes.TrashedNotebook
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabEmptyState
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabLayout

/** What the user is being asked to confirm: one notebook gone for good, or the whole trash. */
private sealed interface TrashConfirm {
  data class One(val item: TrashedNotebook) : TrashConfirm

  data class All(val count: Int) : TrashConfirm
}

/**
 * The trash manager: every deleted notebook with Restore and Delete permanently, and Empty trash
 * on top. Restore is one tap (nothing is lost, so no question); anything that destroys data asks
 * first in a destructive-styled dialog. [items] is null while the trash is being read.
 * [message] is the result of the last Restore ("Restored “X” to Notebooks."): this dialog covers
 * the library's snackbar, so the answer is shown here.
 */
@Composable
fun TrashDialog(
  items: List<TrashedNotebook>?,
  message: String?,
  nowMs: Long,
  onRestore: (TrashedNotebook) -> Unit,
  onDeleteForever: (TrashedNotebook) -> Unit,
  onEmptyTrash: () -> Unit,
  onDismiss: () -> Unit,
) {
  var confirm by remember { mutableStateOf<TrashConfirm?>(null) }
  val scheme = MaterialTheme.colorScheme

  PenLabDialog(
    title = TRASH_TITLE,
    subtitle = TRASH_SUBTITLE,
    onDismiss = onDismiss,
    primaryLabel = "Done",
    onPrimaryClick = onDismiss,
    secondaryLabel = null,
    onSecondaryClick = null,
  ) {
    when {
      items == null -> Text("Reading the trash…", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      items.isEmpty() ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
          PenLabEmptyState(icon = PenLabIcons.Delete, title = TRASH_EMPTY_TITLE, description = TRASH_EMPTY_BODY)
        }
      else -> {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text(trashCountLabel(items.size), Modifier.weight(1f), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
          TextButton(onClick = { confirm = TrashConfirm.All(items.size) }, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget)) {
            Text("Empty trash", color = scheme.error, style = MaterialTheme.typography.labelLarge, maxLines = 1)
          }
        }
        for (item in items) {
          key(item.info.id) {
            TrashRow(item, nowMs, onRestore = { onRestore(item) }, onDeleteForever = { confirm = TrashConfirm.One(item) })
          }
        }
      }
    }
    if (message != null) {
      Text(message, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = PenLabSpacing.xs))
    }
  }

  when (val asking = confirm) {
    is TrashConfirm.One ->
      PenLabDialog(
        title = deleteForeverTitle(asking.item.info.title),
        onDismiss = { confirm = null },
        primaryLabel = "Delete permanently",
        destructive = true,
        onPrimaryClick = {
          confirm = null
          onDeleteForever(asking.item)
        },
      ) {
        Text(DELETE_FOREVER_BODY, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      }
    is TrashConfirm.All ->
      PenLabDialog(
        title = "Empty the trash?",
        onDismiss = { confirm = null },
        primaryLabel = "Empty trash",
        destructive = true,
        onPrimaryClick = {
          confirm = null
          onEmptyTrash()
        },
      ) {
        Text(emptyTrashBody(asking.count), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      }
    null -> Unit
  }
}

/** One trashed notebook: title and details on the left, Restore and a red delete button on the right (both 48dp). */
@Composable
private fun TrashRow(item: TrashedNotebook, nowMs: Long, onRestore: () -> Unit, onDeleteForever: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val title = item.info.title
  Row(Modifier.fillMaxWidth().heightIn(min = PenLabSpacing.touchTarget), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PenLabSpacing.xs)) {
      Text(title, color = scheme.onSurface, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(trashMeta(item, nowMs), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2)
    }
    Spacer(Modifier.width(PenLabSpacing.sm))
    TextButton(
      onClick = onRestore,
      modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).semantics { contentDescription = "Restore “$title”" },
    ) {
      Icon(PenLabIcons.Restore, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(PenLabLayout.iconMedium))
      Spacer(Modifier.width(PenLabSpacing.sm))
      Text("Restore", color = scheme.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
    PenLabIconButton(
      icon = PenLabIcons.Delete,
      contentDescription = "Delete “$title” permanently",
      tint = scheme.error,
      onClick = onDeleteForever,
    )
  }
}
