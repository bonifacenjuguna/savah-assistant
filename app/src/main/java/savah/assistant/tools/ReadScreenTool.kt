package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.screen.ScreenRead
import savah.assistant.screen.ScreenReader
import savah.assistant.screen.ScreenTree

/** Roadmap Step 3.2: the elements on the screen as a tree. LOW risk: changes nothing. */
class ReadScreenTool(private val screen: ScreenReader) : Tool {
    override val spec = ToolSpec(
        name = "read_screen",
        description = "Reads the elements on the screen of a supported app as a tree. Changes nothing.",
        args = listOf(ArgSpec("delay_seconds", ArgType.INTEGER, "Wait first, so you can switch to another app (0 to 10, default 0)", required = false, min = 0.0, max = 10.0),
            ArgSpec("use_ocr", ArgType.BOOLEAN, "Also read the words from a picture of the screen (automatic when the tree is weak)", required = false)),
        risk = RiskLevel.LOW,
        expect = "The result holds the elements on the screen.",
        timeoutMs = 20_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        screen.pause(((args["delay_seconds"] as? Long) ?: 0L) * 1000)
        val read = withContext(Dispatchers.Default) { screen.read() }
        return when (read) {
            ScreenRead.ServiceOff -> ToolResult.Failure("Accessibility is off, so Savah cannot see the screen. Turn it on (Privilege Status shows how).")
            ScreenRead.EngineOff -> ToolResult.Failure("The Accessibility engine or the master switch is off in Savah. Turn it on and try again.")
            ScreenRead.NoWindow -> ToolResult.Failure("Android gave no window to read. Try again with the app fully open.")
            ScreenRead.OwnApp -> ToolResult.Failure("Savah itself is in front. Use delay_seconds (for example 5) and switch to the app you want read.")
            is ScreenRead.NotSupported -> ToolResult.Failure("${read.packageName} is not in Supported Apps. Add it there first.")
            is ScreenRead.Ok -> {
                val tree = ScreenTree.build(read.nodes)
                var head = "${read.packageName}: ${tree.useful} element(s) of ${tree.total}"
                if (tree.weak) head += ". Weak tree: this app tells Accessibility very little"
                val more = if (tree.useful > tree.lines.size) "\n... and ${tree.useful - tree.lines.size} more." else ""
                var text = head + "\n" + tree.lines.joinToString("\n") + more
                // Fallback vision (Step 4.3): the same on-device reader that flows use.
                if (tree.weak || args["use_ocr"] == true) {
                    val words = screen.ocr()
                    if (words.isNullOrBlank()) {
                        head += ". OCR read nothing"
                        text += "\nOCR read nothing (needs Android 11 or newer; some apps block screenshots)."
                    } else {
                        head += ". OCR used"
                        text += "\nWords seen by OCR (up to 2000 characters):\n" + words
                    }
                }
                screen.show(text)
                // The saved history gets the summary only, never the words that were on the screen.
                ToolResult.Success(text, mapOf("package" to read.packageName, "count" to tree.useful), historyMessage = head)
            }
        }
    }
}
