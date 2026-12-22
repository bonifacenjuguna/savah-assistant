package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** SHA-256 of a text. */
object HashTextTool : Tool {
    override val spec = ToolSpec(
        name = "hash_text",
        description = "SHA-256 fingerprint of a text.",
        args = listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 500)),
        risk = RiskLevel.LOW,
        expect = "A 64 character code."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(java.security.MessageDigest.getInstance("SHA-256").digest((args["text"] as String).toByteArray()).joinToString("") { "%02x".format(it) })
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
