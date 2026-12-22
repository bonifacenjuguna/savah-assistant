package savah.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.widget.Toast
import savah.assistant.accessibility.SavahAccessibilityService
import savah.assistant.core.AppLog
import savah.assistant.core.Core
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.RunReport
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolResult
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.Tools
import savah.assistant.core.CoreEvent
import savah.assistant.debug.DeviceIO
import savah.assistant.debug.ElementRead
import savah.assistant.debug.RunObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The real phone, as the flow interpreter sees it (v0.0.4). Every call is the same call the engine made before the interpreter was
 * shared with the debugger, so a normal run behaves exactly as it did.
 */
class AndroidDeviceIO(private val ctx: Context) : DeviceIO {
    private fun a11y() = SavahAccessibilityService.instance

    /** No approver is passed, so the risk gate refuses every high-risk tool: nobody is there to say yes. */
    override suspend fun runTool(call: ToolCall): Pair<Boolean, String> = withContext(Dispatchers.Default) {
        val report = ToolRunner.run(Tools.get(ctx), call, recorder = ActionLogs.get(ctx))
        AppLog.i("Tools", report.logLine())
        val done = report as? RunReport.Done
        val answer = (done?.result as? ToolResult.Success)?.message ?: report.text()
        report.ok to answer
    }

    override fun connected() = a11y() != null
    override fun activePackage() = a11y()?.activePackage().orEmpty()

    override fun click(target: String) = a11y()?.clickNode(target) == true
    override fun scroll(target: String, forward: Boolean) = a11y()?.scrollNode(target, forward) == true

    override fun launch(pkg: String): Boolean {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(intent) }.isSuccess
    }
    override fun canLaunch(pkg: String) = pkg.isNotBlank() && ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    override fun screenshot() { Core.emit(CoreEvent.RequestScreenshot) }
    override suspend fun message(text: String) {
        withContext(Dispatchers.Main) { Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show() }
    }

    override fun back() = a11y()?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) == true
    override fun home() = a11y()?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) == true

    override fun readElement(selector: String): ElementRead {
        val node = a11y()?.findNode(selector) ?: return ElementRead.Missing
        if (node.isPassword) return ElementRead.Secret          // what is typed into a password field is never read
        val text = (node.text ?: node.contentDescription)?.toString() ?: return ElementRead.Empty
        return ElementRead.Text(text)
    }

    override suspend fun readScreenText(): String? {
        val s = a11y() ?: return null
        return OcrReader.read(s, s.activePackage())
    }

    override fun elementExists(label: String) = a11y()?.findNode(label) != null
    override fun elementText(label: String) = a11y()?.findNode(label)?.text?.toString()

    /** Words on the screen for "did you mean". Passwords are already masked by the inspector's tree walk; masked entries are dropped. */
    override fun visibleLabels(limit: Int): List<String> =
        runCatching {
            a11y()?.snapshotTree().orEmpty()
                .flatMap { listOfNotNull(it.text, it.description, it.viewId?.substringAfter(":id/")) }
                .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("••") }
                .distinct().take(limit)
        }.getOrDefault(emptyList())
}

/** Hands node highlighting to the screen: the active node and how finished nodes went. */
object CoreObserver : RunObserver {
    private val states = HashMap<String, Int>()

    fun reset() { synchronized(states) { states.clear() }; Core.nodeStates.value = emptyMap(); Core.activeNodeId.value = null }
    override fun active(nodeId: String?) { Core.activeNodeId.value = nodeId }
    override fun state(nodeId: String, state: Int) {
        val copy = synchronized(states) { states[nodeId] = state; HashMap(states) }
        Core.nodeStates.value = copy
    }
}
