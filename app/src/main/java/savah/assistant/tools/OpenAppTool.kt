package savah.assistant.tools

/** Roadmap Step 1.2: opens an installed app by name or package. LOW risk: it only opens a screen. */
class OpenAppTool(private val launcher: AppLauncher) : Tool {
    override val spec = ToolSpec(
        name = "open_app",
        description = "Opens an installed app by its name (for example Chrome) or its package (for example com.android.chrome).",
        args = listOf(ArgSpec("name", ArgType.STRING, "App name or package name", maxLength = 100)),
        risk = RiskLevel.LOW,
        expect = "The app named in the result is on the screen.",
        timeoutMs = 5_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val query = (args["name"] as? String).orEmpty()
        return when (val match = AppResolver.resolve(query, launcher.installedApps())) {
            is AppMatch.NotFound -> ToolResult.Failure(
                "No installed app matches '$query'." +
                    if (match.suggestions.isEmpty()) "" else " Did you mean: " + match.suggestions.joinToString(", ") { it.label } + "?"
            )
            is AppMatch.Ambiguous -> ToolResult.Failure(
                "'$query' fits several apps: " + match.apps.joinToString("; ") { "${it.label} (${it.packageName})" } + ". Use the package name."
            )
            is AppMatch.Found -> when (val out = launcher.launch(match.app.packageName)) {
                LaunchOutcome.Started -> ToolResult.Success(
                    "Opened ${match.app.label} (${match.app.packageName})",
                    mapOf("package" to match.app.packageName, "label" to match.app.label)
                )
                LaunchOutcome.NoLaunchScreen -> ToolResult.Failure("${match.app.label} has no screen that can be opened.")
                is LaunchOutcome.Blocked -> ToolResult.Failure("Android would not let Savah open ${match.app.label}: ${out.reason}")
            }
        }
    }
}
