package savah.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import savah.assistant.core.AppLog
import savah.assistant.tools.Approver
import savah.assistant.tools.ConfirmationRequest
import savah.assistant.tools.RiskGate

/** A confirmation waiting for the person. Completing [answer] with true is the only way a high-risk tool runs. */
class PendingApproval(val request: ConfirmationRequest, val answer: CompletableDeferred<Boolean>)

/**
 * The one way a person approves a high-risk tool: [approver] shows [pending] and waits. Anything but a tap on "Run it" is a no
 * (Cancel, closing the box, leaving the screen, waiting too long). Shared by the Tools screen and by Replay in Developer > History,
 * so a replayed high-risk action asks again.
 */
class ApprovalState(private val source: String) {
    var pending by mutableStateOf<PendingApproval?>(null)
        private set

    val approver = Approver { request ->
        val answer = CompletableDeferred<Boolean>()
        pending = PendingApproval(request, answer)
        AppLog.w(source, "${request.tool} is high risk: asked for confirmation")
        try { answer.await() } finally { pending = null }
    }
}

@Composable
fun rememberApprovalState(source: String = "Tools"): ApprovalState = remember { ApprovalState(source) }

/** The confirmation box. Put it once in a screen that uses [ApprovalState.approver]. */
@Composable
fun ApprovalDialog(state: ApprovalState) {
    val p = state.pending ?: return
    AlertDialog(
        onDismissRequest = { p.answer.complete(false) },
        title = { Text("Confirm a high-risk tool") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                p.request.lines().forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(
                    "Nothing runs unless you tap Run it. Cancel, closing this box or waiting ${RiskGate.DEFAULT_APPROVAL_TIMEOUT_MS / 1000} seconds runs nothing.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = { p.answer.complete(true) }) { Text("Run it") } },
        dismissButton = { TextButton(onClick = { p.answer.complete(false) }) { Text("Cancel") } }
    )
}
