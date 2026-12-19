package savah.assistant.tools

/** Roadmap Step 1.2: opens an installed app by name or package. LOW risk: it only opens a screen. */
class OpenAppTool(
    private val launcher: AppLauncher,
    private val verifyPollMs: Long = 250,
    private val verifyWindowMs: Long = 2_500
) : Tool {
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

    /** Step 1.4: the app named in the result must really come to the front. Looks for up to [verifyWindowMs]. */
    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success): Verification {
        val pkg = result.data["package"] as? String ?: return Verification.NotChecked("The result named no package.")
        val label = result.data["label"] as? String ?: pkg
        var front = launcher.foregroundPackage()
            ?: return Verification.NotChecked("Savah cannot see which app is in front (turn Accessibility on to get this check).")
        var waited = 0L
        while (front != pkg && waited < verifyWindowMs) {
            kotlinx.coroutines.delay(verifyPollMs)
            waited += verifyPollMs
            front = launcher.foregroundPackage() ?: return Verification.NotChecked("Savah can no longer see which app is in front.")
        }
        return if (front == pkg) Verification.Verified("$label is in front.")
        else Verification.NotVerified("Android was asked to open $label, but $front is in front after ${waited / 1000.0} s.")
    }
}
