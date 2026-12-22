package savah.assistant.tools

/** Small offline tools: no permissions, no network, nothing stored. */
class QuickTool(name: String, description: String, args: List<ArgSpec>, private val work: QuickArgs.() -> String) : Tool {
    override val spec = ToolSpec(name = name, description = description, args = args, risk = RiskLevel.LOW, expect = "The result holds the answer.")

    override suspend fun execute(args: Map<String, Any?>): ToolResult = try {
        ToolResult.Success(QuickArgs(args).work())
    } catch (e: Exception) {
        ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
    }
}

class QuickArgs(private val args: Map<String, Any?>) {
    fun t(key: String) = args[key] as String
    fun d(key: String) = (args[key] as Number).toDouble()
    fun money(v: Double): String = java.math.BigDecimal.valueOf(v).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
    fun words(s: String) = s.split(Regex("\\s+")).filter { it.isNotBlank() }
    fun list(s: String) = s.split(Regex("[,;\\s]+")).filter { it.isNotBlank() }.map { it.toDouble() }.also { require(it.isNotEmpty()) { "no numbers given" } }
    fun found(s: String, pattern: String) = Regex(pattern).findAll(s).map { it.value }.distinct().joinToString("\n").ifEmpty { "none found" }
}

object QuickTools {
    fun all(): List<Tool> = listOf(
        QuickTool("percent_of", "What percent one number is of another.", listOf(ArgSpec("part", ArgType.NUMBER, "The part", min = 0.0, max = 1e12), ArgSpec("whole", ArgType.NUMBER, "The whole", min = 0.0, max = 1e12))) { require(d("whole") != 0.0) { "the whole cannot be 0" }; Sums.show(d("part") / d("whole") * 100) + "%" },
        QuickTool("percent_change", "Percent rise or fall between two numbers.", listOf(ArgSpec("from", ArgType.NUMBER, "Old value", min = 0.0, max = 1e12), ArgSpec("to", ArgType.NUMBER, "New value", min = 0.0, max = 1e12))) { require(d("from") != 0.0) { "the old value cannot be 0" }; Sums.show((d("to") - d("from")) / d("from") * 100) + "%" },
        QuickTool("compound_interest", "Value of savings with monthly compounding.", listOf(ArgSpec("amount", ArgType.NUMBER, "Start amount", min = 0.0, max = 1e12), ArgSpec("yearly_rate", ArgType.NUMBER, "Interest % a year", min = 0.0, max = 1000.0), ArgSpec("months", ArgType.INTEGER, "Months", min = 1.0, max = 1200.0))) { money(d("amount") * Math.pow(1 + d("yearly_rate") / 1200, d("months"))) },
        QuickTool("savings_goal", "Months needed to reach a savings goal.", listOf(ArgSpec("goal", ArgType.NUMBER, "Target", min = 0.0, max = 1e12), ArgSpec("monthly", ArgType.NUMBER, "Saved each month", min = 0.01, max = 1e12))) { "${Math.ceil(d("goal") / d("monthly")).toLong()} months" },
        QuickTool("number_stats", "Count, total, mean, median, range and spread of numbers.", listOf(ArgSpec("numbers", ArgType.STRING, "Numbers split by spaces or commas", maxLength = 500))) { val x = list(t("numbers")).sorted(); val m = x.average(); val mid = (x[(x.size - 1) / 2] + x[x.size / 2]) / 2; "count ${x.size}, total ${Sums.show(x.sum())}, mean ${Sums.show(m)}, median ${Sums.show(mid)}, min ${Sums.show(x.first())}, max ${Sums.show(x.last())}, std dev ${Sums.show(Math.sqrt(x.sumOf { (it - m) * (it - m) } / x.size))}" },
        QuickTool("prime_factors", "Prime factors of a whole number.", listOf(ArgSpec("number", ArgType.INTEGER, "From 2 upwards", min = 2.0, max = 1e12))) { var v = d("number").toLong(); var p = 2L; val f = mutableListOf<Long>(); while (p * p <= v) { if (v % p == 0L) { f += p; v /= p } else p++ }; f += v; f.joinToString(" x ") },
        QuickTool("number_base", "Shows a whole number in binary, octal and hex.", listOf(ArgSpec("number", ArgType.INTEGER, "Whole number", min = 0.0, max = 1e12))) { val v = d("number").toLong(); "binary ${v.toString(2)}, octal ${v.toString(8)}, hex ${v.toString(16).uppercase()}" },
        QuickTool("roman_numeral", "Writes 1 to 3999 as a Roman numeral.", listOf(ArgSpec("number", ArgType.INTEGER, "1 to 3999", min = 1.0, max = 3999.0))) { var v = d("number").toInt(); val out = StringBuilder(); for ((k, s) in listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")) while (v >= k) { out.append(s); v -= k }; out.toString() },
        QuickTool("text_stats", "Counts words, characters, lines and reading time.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { val w = words(t("text")).size; "$w words, ${t("text").length} characters, ${t("text").lines().size} lines, about ${(w + 199) / 200} min to read" },
        QuickTool("extract_links", "Pulls web links out of a text.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { found(t("text"), "https?://[^\\s<>]+[^\\s<>.,;:!?)]") },
        QuickTool("extract_emails", "Pulls email addresses out of a text.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { found(t("text"), "[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+") },
        QuickTool("sort_lines", "Sorts lines A to Z.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { t("text").lines().sortedBy { it.lowercase() }.joinToString("\n") },
        QuickTool("unique_lines", "Removes repeated lines.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { t("text").lines().distinct().joinToString("\n") },
        QuickTool("find_replace", "Replaces every match of some text.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000), ArgSpec("find", ArgType.STRING, "Text to find"), ArgSpec("replace", ArgType.STRING, "New text"))) { require(t("find").isNotEmpty()) { "nothing to find" }; t("text").replace(t("find"), t("replace")) },
        QuickTool("base64_encode", "Turns text into Base64.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { java.util.Base64.getEncoder().encodeToString(t("text").toByteArray()) },
        QuickTool("base64_decode", "Reads Base64 back into text.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { String(java.util.Base64.getDecoder().decode(t("text").trim())) },
        QuickTool("url_encode", "Makes text safe to put in a web address.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { java.net.URLEncoder.encode(t("text"), "UTF-8") },
        QuickTool("make_id", "Makes a random unique ID.", listOf()) { java.util.UUID.randomUUID().toString() },
        QuickTool("password_strength", "Rates a made-up example password. Do not enter real ones.", listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 2000))) { val p = t("text"); val kinds = listOf(p.any { it.isLowerCase() }, p.any { it.isUpperCase() }, p.any { it.isDigit() }, p.any { !it.isLetterOrDigit() }).count { it }; when { p.length >= 14 && kinds >= 3 -> "strong"; p.length >= 10 && kinds >= 2 -> "fair"; else -> "weak" } },
        QuickTool("weekday_of", "Which day of the week a date is.", listOf(ArgSpec("date", ArgType.STRING, "A date as yyyy-mm-dd"))) { java.time.LocalDate.parse(t("date")).dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } },
        QuickTool("workdays_between", "Monday to Friday days from start to end, both counted.", listOf(ArgSpec("start", ArgType.STRING, "A date as yyyy-mm-dd"), ArgSpec("end", ArgType.STRING, "A date as yyyy-mm-dd"))) { val s = java.time.LocalDate.parse(t("start")); val e = java.time.LocalDate.parse(t("end")); val len = java.time.temporal.ChronoUnit.DAYS.between(s, e); require(len in 0..36600) { "end must be after start, within 100 years" }; "${(0..len).count { s.plusDays(it).dayOfWeek.value <= 5 }} workdays" }
    )
}
