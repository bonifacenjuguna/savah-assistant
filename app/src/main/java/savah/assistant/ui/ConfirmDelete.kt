package savah.assistant.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** The one "are you sure" box for removing something saved. Closing it in any way other than the action button keeps the thing. */
@Composable
fun ConfirmDelete(
    what: String, onDismiss: () -> Unit,
    title: String = "Delete?", message: String = "\"${what.take(80)}\" will be deleted. This cannot be undone.", button: String = "Delete",
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(button) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private class Ask(val title: String, val message: String, val button: String, val action: () -> Unit)

/** For a page with several remove buttons: `ask("Clear the log?", "...", "Clear") { ... }` shows the box and runs only on a yes. */
@Composable
fun rememberConfirm(): (String, String, String, () -> Unit) -> Unit {
    var pending by remember { mutableStateOf<Ask?>(null) }
    pending?.let { a ->
        ConfirmDelete("", { pending = null }, title = a.title, message = a.message, button = a.button) { pending = null; a.action() }
    }
    return { title, message, button, action -> pending = Ask(title, message, button, action) }
}
