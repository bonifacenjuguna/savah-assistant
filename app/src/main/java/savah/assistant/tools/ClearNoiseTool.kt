package savah.assistant.tools

import savah.assistant.notifrules.Inbox
import savah.assistant.notifrules.SavahNotificationListener

object ClearNoiseTool : Tool {
    override val spec = ToolSpec(name = "clear_notifications", description = "Clears low-priority notifications. Keeps codes, people and alerts.", risk = RiskLevel.MEDIUM, expect = "Says how many were cleared.")
    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val noise = Inbox.noise(SavahNotificationListener.inbox() ?: return ToolResult.Failure(NO_ACCESS))
        val cleared = noise.count { SavahNotificationListener.dismiss(it.key) }
        return ToolResult.Success("Cleared $cleared.")
    }
}
