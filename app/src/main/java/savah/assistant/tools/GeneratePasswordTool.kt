package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Strong password, kept out of history. */
object GeneratePasswordTool : Tool {
    override val spec = ToolSpec(
        name = "generate_password",
        description = "Makes a strong random password. It is not kept in the history.",
        args = listOf(ArgSpec("length", ArgType.INTEGER, "8 to 64", min = 8.0, max = 64.0)),
        risk = RiskLevel.LOW,
        expect = "A new password."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!@#%*-_"
            val random = java.security.SecureRandom()
            val word = (1..(args["length"] as Long).toInt()).map { chars[random.nextInt(chars.length)] }.joinToString("")
            ToolResult.Success(word, historyMessage = "Password made (not kept).")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
