package savah.assistant.tools

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Sentences that DO something. This only plans the calls; the screen asks before running them. */
object ActionCommands {
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    private fun seconds(unit: String) = when (unit.first().lowercaseChar()) { 'h' -> 3600L; 'm' -> 60L; else -> 1L }

    private fun one(text: String, now: LocalDateTime): ToolCall? {
        val s = text.trim().trimEnd('.', '!')
        fun match(p: String) = Regex(p, RegexOption.IGNORE_CASE).matchEntire(s)?.groupValues
        match("""(?:add |new )?task:? (.+)""")?.let { return ToolCall("create_task", mapOf("title" to it[1])) }
        match("""(?:add |new )?note:? (.+)""")?.let { return ToolCall("create_note", mapOf("title" to it[1])) }
        match("""remind me in (\d{1,4}) ?(minutes?|mins?|hours?) to (.+)""")?.let {
            val at = now.plusSeconds(it[1].toLong() * seconds(it[2]))
            return ToolCall("set_reminder", mapOf("title" to it[3], "at" to at.format(stamp)))
        }
        match("""remind me at (\d{1,2})[:.](\d\d) to (.+)""")?.let {
            val h = it[1].toInt()
            val min = it[2].toInt()
            if (h > 23 || min > 59) return null
            var at = now.toLocalDate().atTime(h, min)
            if (!at.isAfter(now)) at = at.plusDays(1)
            return ToolCall("set_reminder", mapOf("title" to it[3], "at" to at.format(stamp)))
        }
        match("""(?:set )?(?:a )?timer (?:for )?(\d{1,5}) ?(seconds?|secs?|minutes?|mins?|hours?)""")?.let {
            return ToolCall("set_timer", mapOf("seconds" to it[1].toLong() * seconds(it[2])))
        }
        match("""(?:set )?(?:an )?alarm (?:at |for )?(\d{1,2})(?:[:.](\d\d))? ?(am|pm)?""")?.let {
            var h = it[1].toLong()
            val half = it[3].lowercase()
            if (half.isNotEmpty()) h = h % 12 + if (half == "pm") 12 else 0
            return ToolCall("set_alarm", mapOf("hour" to h, "minute" to (it[2].toLongOrNull() ?: 0L)))
        }
        match("""(?:torch|flashlight) (on|off)""")?.let { return ToolCall("flashlight", mapOf("state" to it[1].lowercase())) }
        match("""open (.+)""")?.let { return ToolCall("open_app", mapOf("name" to it[1])) }
        match("""(?:map|navigate to|directions to) (.+)""")?.let { return ToolCall("open_map", mapOf("place" to it[1])) }
        match("""(?:google|search the web for) (.+)""")?.let { return ToolCall("web_search", mapOf("query" to it[1])) }
        match("""(?:call|dial) (\+?[\d ()-]{3,30})""")?.let { return ToolCall("dial_number", mapOf("number" to it[1])) }
        return null
    }

    /** A step may also be worded any way the everyday rules understand, such as "set volume to 0 percent". */
    private fun ruled(part: String, now: LocalDateTime): ToolCall? =
        savah.assistant.brain.RuleBrain().think(part.trim(), now).let { plan ->
            plan.steps.singleOrNull()?.takeIf { plan.question == null }?.let { ToolCall(it.tool, it.args) }
        }

    const val PREFIX = "Routine: "

    /** Every part of "a then b" as a call, or null when any part is not understood. */
    fun steps(text: String, now: LocalDateTime = LocalDateTime.now()): List<ToolCall>? {
        val parts = text.split(Regex("""\s+(?:and )?then\s+""", RegexOption.IGNORE_CASE))
        val calls = parts.mapNotNull { p -> one(p, now) ?: CommandParser.parse(p)?.let { ToolCall(it.first, it.second) } ?: ruled(p, now) }
        return calls.takeIf { it.size == parts.size }
    }

    /**
     * The calls to confirm, or null when this is not an action. [routines] maps a lower-case name to its commands. A routine is
     * an ordinary note, so it is searched and backed up like any note.
     */
    fun plan(text: String, now: LocalDateTime = LocalDateTime.now(), routines: Map<String, String> = emptyMap()): List<ToolCall>? {
        val t = text.trim()
        Regex("""save routine ([^:]{1,40}):\s*(.+)""", RegexOption.IGNORE_CASE).matchEntire(t)?.let {
            val (name, body) = it.destructured
            return if (steps(body, now) == null) null else listOf(ToolCall("create_note", mapOf("title" to PREFIX + name.trim(), "body" to body)))
        }
        Regex("""run (.+)""", RegexOption.IGNORE_CASE).matchEntire(t)?.let { m ->
            routines[m.groupValues[1].trim().lowercase()]?.let { return steps(it, now) }
        }
        // A routine's own name is enough: "good night".
        routines[t.lowercase().trimEnd('.', '!')]?.let { return steps(it, now) }
        val all = steps(t, now)
        if (all != null && all.size > 1) return all
        return one(t, now)?.let { listOf(it) }
    }
}
