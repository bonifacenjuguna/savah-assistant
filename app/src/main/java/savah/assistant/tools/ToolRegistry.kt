package savah.assistant.tools

import java.util.TreeMap

/**
 * The list of tools that exist. A call for any name that is not here is rejected, and so is every call whose arguments do not
 * match the tool's spec. This is the one door between the Brain (rule-based or AI) and the phone.
 */
class ToolRegistry {
    private val tools = TreeMap<String, Tool>()   // sorted by name, so lists and schemas always come out in the same order

    /** Adds a tool. A second tool with the same name is an error, never a silent replacement. */
    @Synchronized fun register(tool: Tool) {
        val name = tool.spec.name
        require(!tools.containsKey(name)) { "A tool named '$name' is already registered" }
        tools[name] = tool
    }

    @Synchronized fun get(name: String): Tool? = tools[name]
    @Synchronized fun all(): List<Tool> = tools.values.toList()
    @Synchronized fun specs(): List<ToolSpec> = tools.values.map { it.spec }
    @Synchronized fun size(): Int = tools.size

    /** Checks a call. Never throws: a bad call is an [Validation.Invalid] with every problem listed. */
    fun validate(call: ToolCall): Validation {
        val tool = get(call.tool)
            ?: return Validation.Invalid(
                call.tool,
                listOf(ArgError(ErrorCode.UNKNOWN_TOOL, null, "Unknown tool '${call.tool}'" + ToolValidator.hint(call.tool, specs().map { it.name })))
            )
        return ToolValidator.check(tool.spec, call.args)
    }
}

/** The app's own registry, filled once with the built-in tools. Needs a Context for the tools that talk to Android. */
object Tools {
    @Volatile private var instance: ToolRegistry? = null

    fun get(context: android.content.Context): ToolRegistry = instance ?: synchronized(this) {
        instance ?: ToolRegistry().apply {
            BuiltInTools.all(AndroidAppLauncher(context.applicationContext), AndroidDataAccess(context.applicationContext), savah.assistant.screen.AndroidScreenReader(context.packageName), savah.assistant.shizuku.AndroidShell(context.applicationContext), AndroidPhoneControl(context.applicationContext), { ActionLogs.get(context.applicationContext) }, savah.assistant.speech.AndroidSpeech.get(context.applicationContext), savah.assistant.speech.AndroidWords.get(context.applicationContext), savah.assistant.speech.AndroidSpeaker.get(context.applicationContext).let { savah.assistant.speech.VoiceKit(it, it.store) }, savah.assistant.llm.AndroidModelBench(context.applicationContext)).forEach { register(it) }
        }.also { instance = it }
    }
}
