package savah.assistant.tools

import savah.assistant.shizuku.Shell
import savah.assistant.shizuku.ShellCommands
import savah.assistant.shizuku.ShizukuState

/** Roadmap Step 3.3: a few fixed commands through Shizuku. MEDIUM risk: key and open_settings change what is on the screen. */
class ShizukuCommandTool(private val shell: Shell) : Tool {
    override val spec = ToolSpec(
        name = "shizuku_command",
        description = "Runs one command from a fixed list with adb rights through Shizuku. Back, Home and Recents fall back to Accessibility.",
        args = listOf(
            ArgSpec("command", ArgType.STRING, "What to do", allowed = ShellCommands.COMMANDS),
            ArgSpec("key", ArgType.STRING, "Only for command key", required = false, allowed = ShellCommands.KEYS.keys.toList()),
            ArgSpec("setting", ArgType.STRING, "Only for command get_setting", required = false, allowed = ShellCommands.SETTINGS.keys.toList())
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The command ran and its output is in the result.",
        timeoutMs = 20_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val command = args["command"] as? String ?: ""
        val key = args["key"] as? String
        val argv = ShellCommands.argv(command, key, args["setting"] as? String)
            ?: return ToolResult.Failure(if (command == "key") "Command key also needs \"key\": home, back or recents." else "Command get_setting also needs \"setting\".")
        val state = shell.state()
        if (state == ShizukuState.READY) {
            val result = shell.run(argv)
            if (result != null) {
                val text = "Shizuku: ${argv.joinToString(" ")}\nexit ${result.exitCode}\n${result.output}".trim()
                shell.show(text)
                return if (result.exitCode == 0) ToolResult.Success(text) else ToolResult.Failure(text)
            }
        }
        val why = if (state == ShizukuState.READY) "Savah could not connect to Shizuku." else state.help
        if (command != "key" || key == null) return ToolResult.Failure(why)
        // Nothing ran through Shizuku, so the fallback cannot press the key twice.
        return when (shell.accessibilityKey(key)) {
            true -> ToolResult.Success("Pressed $key through Accessibility instead. $why").also { shell.show(it.message) }
            false -> ToolResult.Failure("$why Accessibility could not press $key either.")
            null -> ToolResult.Failure("$why Accessibility is off too.")
        }
    }
}
