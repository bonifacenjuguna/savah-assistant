package savah.assistant.tools

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** What came back from asking the runner to run a call. */
sealed class RunReport {
    abstract val ok: Boolean
    abstract fun text(): String

    data class Rejected(val tool: String, val errors: List<ArgError>) : RunReport() {
        override val ok: Boolean = false
        override fun text() = "Not run. The call is invalid:\n" + errors.joinToString("\n") { "- ${it.message}" }
    }

    /** A high-risk tool. It is never run here: the confirmation dialog is Step 1.3. */
    data class NeedsConfirmation(val tool: String) : RunReport() {
        override val ok: Boolean = false
        override fun text() = "Not run. '$tool' is high risk and needs your confirmation first (the confirmation dialog arrives in Step 1.3)."
    }

    data class Done(val tool: String, val result: ToolResult, val millis: Long) : RunReport() {
        override val ok: Boolean get() = result is ToolResult.Success
        override fun text() = when (result) {
            is ToolResult.Success -> "${result.message} (${millis} ms)"
            is ToolResult.Failure -> "${result.reason} (${millis} ms)"
        }
    }

    /** One line for the Dev Console log. */
    fun logLine(): String = when (this) {
        is Rejected -> "$tool rejected: ${errors.first().message}"
        is NeedsConfirmation -> "$tool not run: needs confirmation"
        is Done -> if (ok) "$tool ok in $millis ms" else "$tool failed in $millis ms: ${(result as ToolResult.Failure).reason}"
    }
}

/**
 * The smallest safe way to run a tool from the debug box: validate, refuse anything that needs confirmation, then run with the
 * tool's own timeout and measure the time. A tool that throws or hangs becomes a normal failure, never a crash.
 * The full pipeline (approval, retry, verification) is Steps 1.3 and 1.4; this stays small on purpose.
 */
object ToolRunner {
    suspend fun run(registry: ToolRegistry, call: ToolCall, nanoTime: () -> Long = System::nanoTime): RunReport {
        val valid = when (val v = registry.validate(call)) {
            is Validation.Invalid -> return RunReport.Rejected(v.tool, v.errors)
            is Validation.Valid -> v
        }
        if (valid.spec.risk.needsConfirmation) return RunReport.NeedsConfirmation(valid.spec.name)
        val tool = registry.get(valid.spec.name) ?: return RunReport.Rejected(call.tool, emptyList())

        val start = nanoTime()
        val result: ToolResult = try {
            withTimeout(valid.spec.timeoutMs) { tool.execute(valid.args) }
        } catch (e: TimeoutCancellationException) {
            ToolResult.Failure("Took longer than ${valid.spec.timeoutMs} ms and was stopped.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolResult.Failure("Crashed inside the tool: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        }
        return RunReport.Done(valid.spec.name, result, (nanoTime() - start) / 1_000_000)
    }
}
