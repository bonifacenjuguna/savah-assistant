package savah.assistant.tools

import savah.assistant.core.AppLog
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The tools Savah starts with: four small ones that prove the contract (one of each risk level) and the first real one, `open_app`
 * (see OpenAppTool.kt). The rest of the list in PROJECT_SPEC.md arrives in its own steps.
 */
object BuiltInTools {

    fun all(launcher: AppLauncher): List<Tool> = listOf(Echo, GetTime, LogNote, TestDangerous, OpenAppTool(launcher))

    /** LOW: repeats a text. Changes nothing. */
    object Echo : Tool {
        override val spec = ToolSpec(
            name = "echo",
            description = "Repeats a text back. Changes nothing on the phone. Used to test the tool pipeline.",
            args = listOf(
                ArgSpec("text", ArgType.STRING, "The text to repeat", maxLength = 200),
                ArgSpec("times", ArgType.INTEGER, "How many times to repeat it (1 to 5)", required = false, min = 1.0, max = 5.0),
                ArgSpec("shout", ArgType.BOOLEAN, "Write it in capital letters", required = false)
            ),
            risk = RiskLevel.LOW,
            expect = "The result message contains the text."
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult = perform(args)

        internal fun perform(args: Map<String, Any?>): ToolResult {
            val text = (args["text"] as? String).orEmpty()
            val times = ((args["times"] as? Long) ?: 1L).toInt()
            val out = List(times) { if (args["shout"] == true) text.uppercase() else text }.joinToString(" ")
            return ToolResult.Success(out)
        }
    }

    /** LOW: tells the time. Changes nothing. */
    object GetTime : Tool {
        override val spec = ToolSpec(
            name = "get_time",
            description = "Tells the current date and time on the phone.",
            args = listOf(ArgSpec("format", ArgType.STRING, "How to write it", required = false, allowed = listOf("iso", "time", "date"))),
            risk = RiskLevel.LOW,
            expect = "The result message holds the current time."
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult = perform(args, LocalDateTime.now())

        internal fun perform(args: Map<String, Any?>, now: LocalDateTime): ToolResult {
            val text = when (args["format"] as? String ?: "iso") {
                "time" -> now.format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                "date" -> now.format(DateTimeFormatter.ISO_LOCAL_DATE)
                else -> now.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            }
            return ToolResult.Success(text)
        }
    }

    /** MEDIUM: writes one line to Savah's own log. The only side effect is that line. */
    object LogNote : Tool {
        override val spec = ToolSpec(
            name = "log_note",
            description = "Writes a note into Savah's own log (Dev Console). Medium risk, so it is logged prominently.",
            args = listOf(ArgSpec("text", ArgType.STRING, "The note", maxLength = 200)),
            risk = RiskLevel.MEDIUM,
            expect = "A line with the note appears in the Dev Console."
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult {
            AppLog.w("Tool", "log_note: ${(args["text"] as? String).orEmpty()}")
            return ToolResult.Success("Noted.")
        }
    }

    /**
     * HIGH: a test tool that does nothing at all. It exists so the confirmation gate (Step 1.3) has something to guard.
     * Even if it were run by mistake, it would only say so.
     */
    object TestDangerous : Tool {
        override val spec = ToolSpec(
            name = "test_dangerous",
            description = "Test tool that pretends to be dangerous. Does nothing. Used to prove that high-risk tools need a confirmation.",
            args = listOf(ArgSpec("label", ArgType.STRING, "A name for this pretend action", maxLength = 60)),
            risk = RiskLevel.HIGH,
            expect = "Nothing changes."
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult =
            ToolResult.Success("Pretended to run '${(args["label"] as? String).orEmpty()}'. Nothing was changed.")
    }
}
