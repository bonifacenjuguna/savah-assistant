package savah.assistant.ui

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** What the Tools screen is running and last showed. Lives as long as the app, so leaving or rebuilding the screen loses nothing. */
object ToolRuns {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val scenarios = mutableStateOf(emptyList<savah.assistant.tools.ScenarioResult>())
    val busy = mutableStateOf(false)
    val runText = mutableStateOf<String?>(null)
    val runOk = mutableStateOf(true)
    val verdict = mutableStateOf<String?>(null)
    val verdictOk = mutableStateOf(true)
}
