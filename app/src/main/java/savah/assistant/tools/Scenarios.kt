package savah.assistant.tools

/** Roadmap Step 4.4: the golden scenarios. Fixed calls, no AI. Every call goes through [ToolRunner]. */
/** [cleanup] calls always run afterwards, passed or not, to put the phone back. */
data class Scenario(val name: String, val calls: List<String>, val expect: String = "", val cleanup: List<String> = emptyList())

data class ScenarioResult(val name: String, val passed: Boolean, val detail: String, val millis: Long)

object Scenarios {
    private fun call(tool: String, args: String = "") = """{"tool": "$tool", "args": {$args}}"""
    private val settings = call("open_app", "\"name\": \"Settings\"")

    // Unit tests have no Android, so "not dark" is assumed there.
    private fun dark() = try { android.content.res.Resources.getSystem().configuration.uiMode and 0x30 == 0x20 } catch (e: Throwable) { false }
    private fun theme(dark: Boolean) = call("tap", "\"target\": \"${if (dark) "Dark" else "Light"} theme\", \"delay_seconds\": 2")

    /** Built each time, so the theme scenario starts from the theme the phone has now and ends on it. */
    val all: List<Scenario> get() = listOf(
        Scenario("Calculate", listOf(call("calculate", "\"sum\": \"(12+3)*4\"")), "60"),
        Scenario("Search Savah", listOf(call("search_everything", "\"query\": \"milk\""))),
        Scenario("Overdue tasks", listOf(call("overdue_tasks"))),
        Scenario("Next reminder", listOf(call("next_reminder"))),
        Scenario("Open Settings", listOf(settings)),
        Scenario("Read Settings", listOf(settings, call("read_screen", "\"delay_seconds\": 2"))),
        Scenario("Scroll Settings", listOf(settings, call("scroll", "\"direction\": \"forward\""), call("scroll", "\"direction\": \"back\""))),
        Scenario("Go to the home screen", listOf(settings, call("press_key", "\"key\": \"home\""))),
        Scenario("Change the theme and back", listOf(call("open_settings_page", "\"page\": \"display\""), theme(!dark())), cleanup = listOf(theme(dark()))),
        Scenario("Read a notification", listOf(
            call("show_notification", "\"title\": \"Savah scenario\", \"text\": \"Read me\""),
            call("press_key", "\"key\": \"notifications\""),
            call("wait_for", "\"text\": \"Savah scenario\", \"delay_seconds\": 1")
        ), cleanup = listOf(call("press_key", "\"key\": \"back\"")))
    )

    /** Stops a scenario at its first failed call. High-risk tools are refused, because nobody is asked. */
    suspend fun run(registry: ToolRegistry, scenarios: List<Scenario> = all, recorder: ActionRecorder = ActionRecorder.None): List<ScenarioResult> =
        scenarios.map { s ->
            val start = System.nanoTime()
            var passed = true
            var detail = ""
            for (json in s.calls) {
                val parsed = ToolCallParser.parse(json).first
                val report = if (parsed == null) null else ToolRunner.run(registry, parsed, recorder = recorder)
                detail = report?.text() ?: "The call could not be read."
                if (report?.ok != true) { passed = false; break }
            }
            if (passed && s.expect !in detail) passed = false
            for (json in s.cleanup) ToolCallParser.parse(json).first?.let { ToolRunner.run(registry, it, recorder = recorder) }
            ScenarioResult(s.name, passed, detail.lineSequence().take(2).joinToString(" "), (System.nanoTime() - start) / 1_000_000)
        }

    fun summary(results: List<ScenarioResult>): String {
        val ok = results.count { it.passed }
        return "$ok of ${results.size} passed (${if (results.isEmpty()) 0 else ok * 100 / results.size}%, target 95%)"
    }
}
