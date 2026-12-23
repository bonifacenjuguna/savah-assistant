package savah.assistant.brain

import savah.assistant.tools.CommandParser
import java.time.LocalDateTime

/** Step 5.1: offline rules with filler removal, typo repair, spoken numbers, times and command chains. */
class RuleBrain : Brain {
    override val id = "rule"

    private class Rule(pattern: String, val build: (List<String>, LocalDateTime) -> Plan?) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    private fun one(tool: String, vararg args: Pair<String, Any?>) = Plan(listOf(Proposal(tool, args.toMap(), 1.0)))
    private fun ask(q: String) = Plan(emptyList(), q)

    private val rules = listOf(
        // Written by the meaning rules: the time sits between two @ so words in the task cannot be mistaken for it.
        Rule("""remind me @([^@]+)@ to (.+)""") { g, now ->
            WhenParser.parse(g[1], now)?.let { one("set_reminder", "title" to g[2], "at" to it) } ?: ask("When exactly should I remind you to ${g[2]}?")
        },
        Rule("""(?:show |check |my )?notifications""") { _, _ -> one("notification_center") },
        Rule("""(?:clear|sweep|clean)(?: up)?(?: my| the)? notifications""") { _, _ -> one("clear_notifications") },
        Rule("""(?:brief me|good morning|what(?:'?s| is) my day(?: like)?)""") { _, _ -> one("daily_briefing") },
        Rule("""(?:say|speak) (.+)""") { g, _ -> one("speak", "text" to g[1].take(300)) },
        Rule("""(?:stop talking|stop speaking|be quiet|shut up)""") { _, _ -> one("stop_speaking") },
        Rule("""mute(?: the)?(?: volume| phone)?""") { _, _ -> one("set_volume", "percent" to 0L) },
        Rule("""remind me ((?:at|in) [\d:. ]+(?:am|pm|minutes?|hours?)?) to (.+)""") { g, now ->
            WhenParser.parse(g[1], now)?.let { one("set_reminder", "title" to g[2], "at" to it) }
        },
        Rule("""(?:set )?(?:a )?timer (?:for )?(\d{1,2}) ?h(?:ou)?rs?(?: and)? (\d{1,2}) ?m(?:in(?:ute)?s?)?""") { g, _ -> one("set_timer", "seconds" to g[1].toLong() * 3600 + g[2].toLong() * 60) },
        Rule("""(?:open|launch|start) (?:the )?(?:app )?(?!timer\b)(.+?)(?: app)?""") { g, _ -> one("open_app", "name" to g[1]) },
        Rule("""(?:add?|create|new)(?: a)? (?:task|todo|to-do)(?: to)? (.+)""") { g, _ -> one("create_task", "title" to g[1]) },
        Rule("""(?:add|create|new|take)(?: a)? note(?: that)? (.+)""") { g, _ -> one("create_note", "title" to g[1].take(80), "body" to g[1]) },
        Rule("""remind me (?:to )?(.+?),? ((?:on )?${savah.assistant.understand.DateWords.PATTERN}(?:,? (?:at )?\d{1,2}(?:[:.]\d\d)? ?(?:am|pm)?)?)""") { g, now ->
            WhenParser.parse(g[2], now)?.let { one("set_reminder", "title" to g[1], "at" to it) } ?: ask("When exactly should I remind you to ${g[1]}?")
        },
        Rule("""remind me (?:to )?(.+?) ((?:in \d|at \d|today |tomorrow |tonight |on |next |monday |tuesday |wednesday |thursday |friday |saturday |sunday ).*)""") { g, now ->
            WhenParser.parse(g[2], now)?.let { one("set_reminder", "title" to g[1], "at" to it) } ?: ask("When exactly should I remind you to ${g[1]}?")
        },
        Rule("""remind me (?:to )?(.+)""") { g, _ -> ask("When should I remind you to ${g[1]}? Add: at 5pm, or in 10 minutes.") },
        Rule("""(?:set |start )?(?:a )?timer (?:for )?(\d{1,5}) ?(s|sec|second|m|min|minute|h|hr|hour)s?""") { g, _ ->
            val unit = when (g[2].first().lowercaseChar()) { 'h' -> 3600L; 'm' -> 60L; else -> 1L }
            one("set_timer", "seconds" to g[1].toLong() * unit)
        },
        Rule("""(?:set (?:an? )?alarm|wake me(?: up)?)(?: (?:for|at))? (\d{1,2})(?:[:.](\d{2}))? ?(am|pm)?""") { g, now ->
            WhenParser.parse("at ${g[1]}:${g[2].ifEmpty { "00" }} ${g[3]}".trim(), now)?.let { at ->
                one("set_alarm", "hour" to at.substring(11, 13).toLong(), "minute" to at.substring(14).toLong())
            } ?: ask("What time should the alarm be?")
        },
        Rule("""(?:turn |switch )?(on|off) (?:the )?(?:flashlight|flashlite|torch)""") { g, _ -> one("flashlight", "state" to g[1].lowercase()) },
        Rule("""(?:turn |switch )?(?:the )?(?:flashlight|flashlite|torch) (on|off)""") { g, _ -> one("flashlight", "state" to g[1].lowercase()) },
        Rule("""(?:set )?(?:the )?volume (?:to |at )?(\d{1,3}) ?(?:%|percent)?""") { g, _ -> one("set_volume", "percent" to g[1].toLong()) },
        Rule("""(?:google|web search(?: for)?|search (?:the web|online|google) for) (.+)""") { g, _ -> one("web_search", "query" to g[1]) },
        Rule("""(?:call|dial|phone) (\+?[\d ()-]{3,})""") { g, _ -> one("dial_number", "number" to g[1].trim()) },
        Rule("""(?:navigate to|directions to|map of|show map of) (.+)""") { g, _ -> one("open_map", "place" to g[1]) },
    )

    private val verbs = listOf("open", "launch", "start", "create", "remind", "timer", "alarm", "turn", "switch", "volume", "search", "google", "call", "dial", "navigate", "calculate", "convert", "split", "battery", "storage", "network", "briefing", "tasks", "overdue")
    private val nouns = listOf("task", "note", "timer", "alarm", "flashlight", "torch", "volume")
    private val takesText = setOf("open", "launch", "search", "google", "call", "dial", "navigate", "find")
    private val numberWords = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "fifteen", "twenty", "thirty", "forty", "fifty")
    private val numberValues = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 20, 30, 40, 50)
    private val filler = Regex("""^(?:(?:hey|ok|okay) savah[, ]+|savah[, ]+|please |kindly |(?:can|could|will|would) you |i want to |i need to )+""", RegexOption.IGNORE_CASE)
    private val timed = Regex("""\b(in|for|at|volume|to|timer|alarm) (${numberWords.joinToString("|")})(?= (?:sec|min|hour|day|percent|am\b|pm\b)|$)""", RegexOption.IGNORE_CASE)

    private val compound = Regex("""\b(twenty|thirty|forty|fifty)[ -](one|two|three|four|five|six|seven|eight|nine)(?= (?:sec|min|hour|day|percent))""", RegexOption.IGNORE_CASE)
    private val article = Regex("""\b(in|for|timer) (?:a|an)(?= (?:minute|hour|day)\b)""", RegexOption.IGNORE_CASE)

    internal fun clean(text: String): String {
        var s = text.trim().replace(Regex("\\s+"), " ").trimEnd('?', '!', '.', ' ')
        s = s.replace("half an hour", "30 minutes", ignoreCase = true)
        s = filler.replace(s, "").removeSuffix(" please").removeSuffix(" for me")
        // Spoken numbers only next to a unit, so titles like "buy one get one" are left alone.
        s = compound.replace(s) { "${numberValues[numberWords.indexOf(it.groupValues[1].lowercase())] + numberValues[numberWords.indexOf(it.groupValues[2].lowercase())]}" }
        s = article.replace(s) { "${it.groupValues[1]} 1" }
        return timed.replace(s) { "${it.groupValues[1]} ${numberValues[numberWords.indexOf(it.groupValues[2].lowercase())]}" }
    }

    /** Repairs one slip in the command words only, never in names, titles or searches. */
    internal fun repair(s: String): String {
        val words = s.split(" ").toMutableList()
        fun fix(i: Int, known: List<String>) {
            val w = words.getOrNull(i)?.lowercase() ?: return
            if (w.length < 4 || w in known || w in takesText) return
            known.singleOrNull { it.length >= 4 && oneSlip(w, it) }?.let { words[i] = it }
        }
        fix(0, verbs)
        if (words[0].lowercase() !in takesText) (1..2).forEach { fix(it, nouns) }
        return words.joinToString(" ")
    }

    /** One insert, delete, change or swap of neighbours. */
    private fun oneSlip(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        val i = a.commonPrefixWith(b).length
        val x = a.drop(i)
        val y = b.drop(i)
        return x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1) ||
            (x.length >= 2 && y.length >= 2 && x[0] == y[1] && x[1] == y[0] && x.drop(2) == y.drop(2))
    }

    private fun match(s: String, now: LocalDateTime): Plan? {
        for (r in rules) r.regex.matchEntire(s)?.let { m -> return r.build(m.groupValues, now) }
        return CommandParser.parse(s)?.let { (tool, args) -> Plan(listOf(Proposal(tool, args, 0.95))) }
    }

    private fun single(text: String, now: LocalDateTime): Plan? {
        val s = clean(text)
        match(s, now)?.let { return it }
        val fixed = repair(s)
        if (fixed == s) return null
        return match(fixed, now)?.let { p -> p.copy(steps = p.steps.map { it.copy(confidence = 0.8, note = "read as \"$fixed\"") }) }
    }

    /**
     * Commands said without "and" ("open chrome remind me to call mom at 5pm"). Split only before clear command starts, and
     * only when every part before the last takes no free text, so "add note remind me to smile" stays one note.
     */
    private fun glued(text: String, now: LocalDateTime): Plan? {
        val parts = text.split(boundary)
        if (parts.size !in 2..4) return null
        val plans = parts.map { single(it, now) ?: return null }
        if (plans.any { it.question != null || it.steps.isEmpty() }) return null
        if (plans.dropLast(1).any { p -> p.steps.any { it.tool !in closed } }) return null
        return Plan(plans.flatMap { it.steps })
    }

    private val boundary = Regex("""\s+(?=(?:remind me\b|set (?:a |an )?(?:timer|alarm)\b|wake me\b|(?:turn|switch) (?:on|off|the)\b))""", RegexOption.IGNORE_CASE)
    private val closed = setOf("open_app", "flashlight", "set_volume", "set_timer", "set_alarm", "notification_center", "clear_notifications")

    override fun think(text: String, now: LocalDateTime): Plan {
        // Everything after "say" is the sentence to speak, never more commands.
        clean(text).let { s -> if (s.startsWith("say ", ignoreCase = true)) single(s, now)?.let { return it } }
        // A chain counts only when every part is a command: "add task buy milk and eggs" stays one task.
        val explicit = Regex(""",? and then |,? then |; """, RegexOption.IGNORE_CASE)
        for (splitter in listOf(explicit, Regex(" and ", RegexOption.IGNORE_CASE))) {
            val parts = text.split(splitter)
            if (parts.size !in 2..5) continue
            val plans = parts.map { single(it, now) }
            if (plans.all { it != null && it.question == null }) return Plan(plans.flatMap { it!!.steps })
        }
        glued(text, now)?.let { return it }
        val whole = single(text, now)
        // An app name never holds "then": say which part failed instead of swallowing the sentence.
        val parts = text.split(explicit)
        if (parts.size > 1 && (whole == null || whole.steps.firstOrNull()?.tool == "open_app")) {
            parts.firstOrNull { single(it, now)?.steps.isNullOrEmpty() }?.let { return Plan(emptyList(), "I did not understand \"$it\", so I planned nothing.") }
        }
        return whole ?: Plan(emptyList(), "I did not understand. Try: open Chrome, remind me to call mom at 5pm, timer 10 minutes, 20% off 500.")
    }
}
