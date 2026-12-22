package savah.assistant.tools

import savah.assistant.notifrules.Inbox
import savah.assistant.notifrules.SavahNotificationListener

internal const val NO_ACCESS = "Allow notification access for Savah first."

object NotificationCenterTool : Tool {
    override val spec = ToolSpec(name = "notification_center", description = "Counts your current notifications by kind and app.", risk = RiskLevel.LOW, expect = "A count summary.")
    override suspend fun execute(args: Map<String, Any?>): ToolResult =
        SavahNotificationListener.inbox()?.let { ToolResult.Success(Inbox.digest(it)) } ?: ToolResult.Failure(NO_ACCESS)
}

