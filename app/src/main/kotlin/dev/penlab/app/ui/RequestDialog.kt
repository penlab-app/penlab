package dev.penlab.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextDecoration
import dev.penlab.app.notes.Request
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabSegmentedControl
import dev.penlab.app.ui.theme.PenLabColors
import dev.penlab.app.ui.theme.PenLabSpacing

/** How many of the earlier notes the form lists (the rest is in requests.md). */
private const val LISTED_REQUESTS = 12

/**
 * The quick form: bug or feature, one line about it, Send (saved here and shared). Underneath, the running list (open
 * items first), so it is clear what is already noted. Built on [PenLabDialog] like Rename and
 * New folder: pill primary (Save), text secondary (Cancel).
 */
@Composable
fun RequestDialog(where: String, existing: List<Request>, onDismiss: () -> Unit, onSave: (kind: String, text: String) -> Unit) {
  var kind by remember { mutableStateOf("Bug") }
  var text by remember { mutableStateOf("") }
  val open = existing.count { !it.done }
  PenLabDialog(
    title = "Note a bug or idea",
    onDismiss = onDismiss,
    primaryLabel = "Send",
    onPrimaryClick = { onSave(kind, text) },
    primaryEnabled = text.isNotBlank(),
  ) {
    PenLabSegmentedControl(options = listOf("Bug", "Feature"), selected = kind, onSelect = { kind = it }, label = { it })
    PenLabTextField(text, { text = it }, if (kind == "Bug") "What went wrong?" else "What should it do?", minLines = 3)
    Text("Location: $where", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    // On someone else's tablet the list below is invisible to the developers: Send hands the
    // note to the share sheet (WhatsApp, email) as well as keeping it here.
    Text(
      "Send keeps a copy here and lets you pick WhatsApp or email to send it to the developers.",
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = MaterialTheme.typography.bodySmall,
    )
    if (existing.isNotEmpty()) {
      Text("Your list · $open open", color = PenLabColors.icon, style = MaterialTheme.typography.titleSmall)
      // Plain rows: the dialog already scrolls, and a scrolling list inside it cannot size itself.
      val shown = existing.sortedBy { it.done }.take(LISTED_REQUESTS)
      Column(verticalArrangement = Arrangement.spacedBy(PenLabSpacing.xs)) {
        for (item in shown) {
          Text(
            "${item.kind} · ${item.text}",
            color = if (item.done) PenLabColors.iconDisabled else PenLabColors.icon,
            style = MaterialTheme.typography.bodyMedium.copy(textDecoration = if (item.done) TextDecoration.LineThrough else null),
          )
        }
        if (existing.size > shown.size) {
          Text("and ${existing.size - shown.size} more", color = PenLabColors.iconDisabled, style = MaterialTheme.typography.bodySmall)
        }
      }
    }
  }
}

/** Returns true when a text-box draft has non-whitespace content ready to add/save. */
internal fun canSubmitTextBox(text: String): Boolean = text.isNotBlank()

/** Typing or editing a text box using PenLabDialog with IME padding and blank validation. */
@Composable
fun TextBoxDialog(initial: String, isNew: Boolean, onDismiss: () -> Unit, onDone: (String) -> Unit) {
  var text by remember { mutableStateOf(initial) }
  PenLabDialog(
    title = if (isNew) "Add text" else "Edit text",
    onDismiss = onDismiss,
    primaryLabel = if (isNew) "Add" else "Save",
    onPrimaryClick = { onDone(text) },
    primaryEnabled = canSubmitTextBox(text),
  ) {
    PenLabTextField(
      value = text,
      onChange = { text = it },
      label = null,
      minLines = 3,
      placeholder = "Type text to place on page…",
      contentDescription = "Text box content",
    )
  }
}

/** A one-line name, e.g. renaming a notebook or layer, disabling Save when blank. */
@Composable
fun RenameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
  var text by remember { mutableStateOf(initial) }
  PenLabDialog(
    title = title,
    onDismiss = onDismiss,
    primaryLabel = "Save",
    primaryEnabled = canConfirmNamedInput(text),
    onPrimaryClick = { onDone(text.trim()) },
  ) {
    PenLabTextField(
      value = text,
      onChange = { text = it },
      label = "Name",
    )
  }
}
