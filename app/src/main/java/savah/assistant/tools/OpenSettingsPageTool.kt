package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opens a settings page. */
class OpenSettingsPageTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "open_settings_page",
        description = "Opens a page of the phone settings.",
        args = listOf(ArgSpec("page", ArgType.STRING, "Which page", allowed = listOf("wifi", "bluetooth", "battery", "display", "sound", "apps", "location"))),
        risk = RiskLevel.MEDIUM,
        expect = "The page opens."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.settingsPage(args["page"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
