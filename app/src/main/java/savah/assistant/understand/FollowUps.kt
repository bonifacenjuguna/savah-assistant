package savah.assistant.understand

import savah.assistant.brain.WhenParser
import savah.assistant.tools.ToolCall
import java.time.LocalDateTime

/** Short sentences that only make sense after the last action: "make it 10", "louder", "off", "eggs too", "again". */
object FollowUps {
    fun read(input: String, last: List<ToolCall>, now: LocalDateTime, isCommand: (String) -> Boolean): List<ToolCall>? {
        if (last.isEmpty()) return null
        val s = input.trim().trimEnd('.', '!').lowercase()
        fun match(p: String) = Regex(p).matchEntire(s)?.groupValues
        if (match("(?:again|do (?:that|it) (?:again|once more)|once more|same again|rudia tena)") != null) return last
        val one = last.singleOrNull() ?: return null

        match("(?:no,? )?(?:actually )?(?:make it|change it to) (\\d{1,4}(?::\\d\\d)?) ?(seconds?|minutes?|hours?|percent|%|am|pm)?")?.let { g ->
            val value = g[1]
            val unit = g[2]
            return when (one.tool) {
                "set_timer" -> value.toLongOrNull()?.let { n ->
                    val factor = when { unit.startsWith("s") -> 1L; unit.startsWith("h") -> 3600L; else -> 60L }
                    listOf(ToolCall("set_timer", mapOf("seconds" to n * factor)))
                }
                "set_volume" -> value.toLongOrNull()?.takeIf { it <= 100 }?.let { listOf(ToolCall("set_volume", mapOf("percent" to it))) }
                "set_alarm" -> WhenParser.parse("at $value ${if (unit == "am" || unit == "pm") unit else ""}".trim(), now)?.let { at ->
                    listOf(ToolCall("set_alarm", mapOf("hour" to at.substring(11, 13).toLong(), "minute" to at.substring(14).toLong())))
                }
                else -> null
            }
        }
        if (one.tool == "flashlight") match("(?:now )?(?:(?:turn|switch|put) it )?(on|off)(?: again| now)?")?.let {
            return listOf(ToolCall("flashlight", mapOf("state" to it[1])))
        }
        if (one.tool == "set_volume") match("(?:a bit |a little |even )?(louder|more|quieter|softer|less)")?.let {
            val step = if (it[1] == "louder" || it[1] == "more") 20L else -20L
            val now0 = (one.args["percent"] as? Number)?.toLong() ?: return null
            return listOf(ToolCall("set_volume", mapOf("percent" to (now0 + step).coerceIn(0L, 100L))))
        }
        if (one.tool == "add_to_list") {
            val more = match("(?:and )?also (?:add )?(.+)")?.get(1) ?: match("(?:and )?(?:add )?(.+?) (?:too|as well)")?.get(1)
                ?: match("and (.+)")?.get(1)
            if (more != null && !isCommand(more)) return listOf(ToolCall("add_to_list", one.args + ("items" to more)))
        }
        if (one.tool == "create_task") {
            val more = match("(?:and )?also (?:add )?(.+)")?.get(1) ?: match("(?:and )?(?:add )?(.+?) (?:too|as well)")?.get(1)
            if (more != null && !isCommand(more)) return listOf(ToolCall("create_task", mapOf("title" to more)))
        }
        return null
    }
}
