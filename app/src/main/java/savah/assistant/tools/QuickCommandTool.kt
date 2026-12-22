package savah.assistant.tools

/** Turns a plain sentence into a call. Offline pattern rules, no AI. */
object CommandParser {
    class Match(private val m: MatchResult) {
        fun g(i: Int): String? = m.groupValues.getOrNull(i)?.takeIf { it.isNotEmpty() }
        fun n(i: Int): Number? = g(i)?.replace(",", "")?.let { it.toLongOrNull() ?: it.toDoubleOrNull() }
    }

    private class Rule(pattern: String, val tool: String, val args: Match.() -> Map<String, Any?>) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    private val units = mapOf("miles" to "mi", "foot" to "ft", "meter" to "m", "metre" to "m", "kilometer" to "km", "kilometre" to "km", "pound" to "lb", "kilo" to "kg", "kgs" to "kg", "gram" to "g", "ounce" to "oz", "litre" to "l", "liter" to "l", "gallon" to "gal", "mile" to "mi", "kilometers" to "km", "kilometres" to "km", "meters" to "m", "metres" to "m", "feet" to "ft", "inches" to "in", "inch" to "in", "pounds" to "lb", "lbs" to "lb", "kilos" to "kg", "grams" to "g", "ounces" to "oz", "litres" to "l", "liters" to "l", "gallons" to "gal", "cups" to "cup", "celsius" to "c", "fahrenheit" to "f", "km/h" to "kmh")

    private fun unit(u: String?): String? = u?.lowercase()?.let { units[it] ?: it }

    private val rules = listOf(
        Rule("""split ([\d,]*\.?\d+) (?:between|by|among) (\d+)(?: people)?(?: (?:with|plus) ([\d,]*\.?\d+) ?% tip)?""", "split_bill") { mapOf("total" to n(1), "people" to n(2), "tip_percent" to n(3)) },
        Rule("""([\d,]*\.?\d+) ?% off ([\d,]*\.?\d+)""", "discount_price") { mapOf("percent" to n(1), "price" to n(2)) },
        Rule("""(?:what percent(?:age)? is )?([\d,]*\.?\d+) (?:out )?of ([\d,]*\.?\d+)""", "percent_of") { mapOf("part" to n(1), "whole" to n(2)) },
        Rule("""(?:convert )?(-?([\d,]*\.?\d+)) ?([a-z/]+) (?:to|in|into) ([a-z/]+)""", "convert_units") { mapOf("value" to g(1)?.replace(",", ""), "from" to unit(g(3)), "to" to unit(g(4))) },
        Rule("""save ([\d,]*\.?\d+) (?:at|with) ([\d,]*\.?\d+) (?:a|per|each) month""", "savings_goal") { mapOf("goal" to n(1), "monthly" to n(2)) },
        Rule("""(?:what day is|weekday of) (\S+)""", "weekday_of") { mapOf("date" to g(1)) },
        Rule("""work ?days (?:from|between) (\S+) (?:to|and) (\S+)""", "workdays_between") { mapOf("start" to g(1), "end" to g(2)) },
        Rule("""roman (?:numeral )?(?:for )?(\d+)""", "roman_numeral") { mapOf("number" to n(1)) },
        Rule("""(?:prime )?factors of (\d+)""", "prime_factors") { mapOf("number" to n(1)) },
        Rule("""(?:plan|focus)(?: for)? (\d+) min(?:ute)?s?""", "focus_plan") { mapOf("minutes" to n(1)) },
        Rule("""(?:stats|average|mean)(?: of)? ([\d., ]+)""", "number_stats") { mapOf("numbers" to g(1)) },
        Rule("""(?:search|find)(?: for)? (.+)""", "search_everything") { mapOf("query" to g(1)) },
        Rule("""(?:calculate |what is )?((?:sqrt|abs|round|pi|[\d.,+\-*/^()×÷ ])+)""", "calculate") { mapOf("sum" to g(1)) },
        Rule("""(?:(?:my |show |list )?tasks)""", "list_tasks") { emptyMap() },
        Rule("""(?:overdue(?: tasks)?)""", "overdue_tasks") { emptyMap() },
        Rule("""(?:next reminder)""", "next_reminder") { emptyMap() },
        Rule("""(?:(?:daily )?briefing)""", "daily_briefing") { emptyMap() },
        Rule("""(?:what (?:should i do )?next)""", "suggest_next_task") { emptyMap() },
        Rule("""(?:(?:my )?week)""", "week_agenda") { emptyMap() },
        Rule("""(?:battery)""", "battery_status") { emptyMap() },
        Rule("""(?:storage)""", "storage_status") { emptyMap() },
        Rule("""(?:network|wifi)""", "network_status") { emptyMap() },
        Rule("""(?:memory|ram)""", "memory_status") { emptyMap() },
        Rule("""(?:time|what time is it)""", "get_time") { emptyMap() },
    )

    /** The tool and arguments for a sentence, or null when no rule fits the whole sentence. */
    fun parse(text: String): Pair<String, Map<String, Any?>>? {
        val s = text.trim().trimEnd('?', '!', '.').trim()
        for (r in rules) {
            val m = r.regex.matchEntire(s) ?: continue
            return r.tool to r.args(Match(m)).filterValues { it != null }
        }
        return null
    }
}

/** Runs what a sentence asks for. Low and medium risk only; high risk still needs your confirmation. */
class QuickCommandTool(private val tools: () -> List<Tool>) : Tool {
    override val spec = ToolSpec(
        name = "quick_command",
        description = "Type what you want in plain words, for example: split 1200 between 4 with 10% tip.",
        args = listOf(ArgSpec("text", ArgType.STRING, "What you want", maxLength = 200)),
        risk = RiskLevel.MEDIUM,
        expect = "The answer from the matching tool."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val plan = savah.assistant.brain.Brains.active().think(args["text"] as String)
        plan.question?.let { return ToolResult.Failure(it) }
        // Check every step before running any, so a chain never stops half way for a reason known up front.
        val ready = plan.steps.map { step ->
            val tool = tools().firstOrNull { it.spec.name == step.tool && !it.spec.risk.needsConfirmation }
                ?: return ToolResult.Failure("I will not run ${step.tool} from here. Preview it with brain_plan, then run it from Tools.")
            when (val checked = ToolValidator.check(tool.spec, step.args)) {
                is Validation.Valid -> tool to checked.args
                is Validation.Invalid -> return ToolResult.Failure(checked.errors.first().message)
            }
        }
        // Run through ToolRunner, the only door, so the risk gate, checks and timeouts apply.
        val registry = ToolRegistry().also { r -> ready.forEach { (tool, _) -> if (r.get(tool.spec.name) == null) r.register(tool) } }
        val out = mutableListOf<String>()
        for ((tool, checked) in ready) {
            val report = ToolRunner.run(registry, ToolCall(tool.spec.name, checked))
            if (report !is RunReport.Done || !report.ok) return ToolResult.Failure(report.text())
            out += report.text().replace(Regex(" \\(\\d+ ms\\)"), "")
        }
        return ToolResult.Success(out.joinToString("\n"))
    }
}
