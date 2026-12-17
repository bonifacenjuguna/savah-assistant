package savah.assistant.debug

import savah.assistant.core.LogRedactor

/**
 * The execution trace as plain text for a bug report. Every line goes through [LogRedactor]. Variable values are never included: only
 * names, where they came from and how long they are. With [anonymise] the flow name and the targets of steps are left out too.
 */
object DebugExport {
    fun trace(state: DebugState, trace: List<TraceEvent>, anonymise: Boolean): String {
        val sb = StringBuilder("Savah debug trace\n")
        sb.append("Mode: ${state.mode.label}\n")
        sb.append("Flow: ${if (anonymise) "(hidden)" else LogRedactor.redact(state.flowName)}\n")
        state.end?.let { e ->
            sb.append("Result: ${if (e.ok) "finished" else if (e.stoppedByYou) "stopped" else "failed"} — ${LogRedactor.redact(e.detail)}\n")
            sb.append("Running time: ${e.activeMs} ms, steps run: ${e.nodesRun}\n")
            e.failure?.let { f ->
                sb.append("Diagnosis: ${f.title}\n")
                f.causes.forEach { sb.append("  - likely: ${LogRedactor.redact(it)}\n") }
            }
        }
        sb.append('\n')
        for (t in trace) {
            val title = if (anonymise) t.title.substringBefore(':') else t.title
            sb.append("+%.2fs  %-10s %s".format(java.util.Locale.US, t.atMs / 1000.0, t.kind.label, LogRedactor.redact(title)))
            if (t.detail.isNotBlank() && !anonymise) sb.append("  ").append(LogRedactor.redact(t.detail))
            if (t.result != 0) sb.append("  [").append(when (t.result) { 1 -> "done"; 2 -> "FAILED"; else -> "skipped" }).append(']')
            if (t.durationMs > 0) sb.append(" ${t.durationMs} ms")
            sb.append('\n')
        }
        if (state.variables.isNotEmpty()) {
            sb.append("\nVariables at the end (values are never exported)\n")
            state.variables.filter { it.origin != VarOrigin.SYSTEM }.forEach {
                sb.append("  ${if (anonymise) "(name)" else it.name}: ${it.origin.label}, ${it.kind}, ${it.length} characters\n")
            }
        }
        return sb.toString()
    }
}
