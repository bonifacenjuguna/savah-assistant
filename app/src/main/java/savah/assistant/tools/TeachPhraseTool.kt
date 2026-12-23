package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.brain.RuleBrain
import savah.assistant.speech.Words

class TeachPhraseTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "teach_phrase",
        description = "Teaches Savah a phrase: when you say it, the meaning is done instead. One * stands for any words.",
        args = listOf(ArgSpec("phrase", ArgType.STRING, "What you will say", maxLength = 80), ArgSpec("means", ArgType.STRING, "The command it stands for", maxLength = 200)),
        risk = RiskLevel.MEDIUM,
        expect = "Saying the phrase does what it means."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The phrase book is not available in this registry.")
        val phrase = args["phrase"] as String
        val means = args["means"] as String
        return withContext(Dispatchers.IO) {
            val read = Understand.read(means.replace("*", "5"), RuleBrain())
            if (read.calls.isEmpty() || read.calls.any { it.tool == "teach_phrase" })
                return@withContext ToolResult.Failure("I do not understand \"$means\" yet, so I did not learn it. Use a command from the Say tab.")
            w.phrases.add(phrase, means)?.let { ToolResult.Failure(it) } ?: ToolResult.Success("Learned: \"$phrase\" means \"$means\".")
        }
    }
}
