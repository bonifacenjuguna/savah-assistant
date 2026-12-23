package savah.assistant.speech

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Turns what the screen shows into what a person would say: no timings, no links, natural dates and times, and short.
 * Also the confirmation question for a call. Plain Kotlin, so every sentence is unit tested.
 */
object Speakable {
    private const val SHORT = 160
    private const val FULL = 600

    /** Results that may hold secrets or other people's words. Spoken only when the person allowed it. */
    private val private = setOf("generate_password", "read_screen", "shizuku_command", "notification_center", "hash_text", "base64_decode", "base64_encode", "make_id", "find_element")

    fun time(hour: Int, minute: Int): String {
        val h = if (hour % 12 == 0) 12 else hour % 12
        val half = if (hour < 12) "a m" else "p m"
        return if (minute == 0) "$h $half" else "$h:${"%02d".format(Locale.ROOT, minute)} $half"
    }

    fun day(date: LocalDate, today: LocalDate): String {
        val away = ChronoUnit.DAYS.between(today, date)
        val name = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        val month = date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return when {
            away == 0L -> "today"
            away == 1L -> "tomorrow"
            away == -1L -> "yesterday"
            away in 2..6 -> "on $name"
            date.year == today.year -> "on ${date.dayOfMonth} $month"
            else -> "on ${date.dayOfMonth} $month ${date.year}"
        }
    }

    /** "2026-12-23 17:00" as "tomorrow at 5 p m". Anything that is not a real date stays as it was. */
    fun dates(text: String, now: LocalDateTime): String =
        Regex("""\b(\d{4})-(\d\d)-(\d\d)(?:[ T](\d\d):(\d\d)(?::\d\d(?:\.\d+)?)?)?\b""").replace(text) { m ->
            val g = m.groupValues
            runCatching {
                val date = LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt())
                val at = if (g[4].isEmpty()) "" else " at " + time(g[4].toInt().also { require(it < 24) }, g[5].toInt().also { require(it < 60) })
                day(date, now.toLocalDate()) + at
            }.getOrDefault(m.value)
        }

    /** Screen text made sayable, cut at a sentence when longer than [limit]. */
    fun clean(raw: String, now: LocalDateTime, limit: Int = FULL): String {
        var s = raw.replace(Regex(""" \(\d+ ms\)( after \d+ attempts)?"""), "")
        s = s.lineSequence().filterNot { it.startsWith("Verified:") }
            .map { if (it.startsWith("NOT verified:")) "I could not confirm that it worked." else it }
            .map { it.trim().replace(Regex("""^(?:[-*•]|\d+\.)\s+"""), "") }
            .filter { it.isNotEmpty() }
            .joinToString(". ") { it.trimEnd('.', ':', ';', ',') }
        s = s.replace(Regex("""\b(?:https?://|www\.)\S+"""), "a link")
        s = dates(s, now)
        s = s.replace(Regex("""(?<=\d) ?%"""), " percent").replace("°C", " degrees").replace("°F", " degrees Fahrenheit")
        s = s.replace(Regex("""[\[\]{}<>|_*#`~^=]+"""), " ").replace(Regex("""\s+"""), " ").trim()
        if (s.isEmpty()) return "Done."
        if (s.length <= limit) return if (s.last() in ".?!") s else "$s."
        val cut = s.take(limit)
        val end = cut.lastIndexOf(". ").takeIf { it > limit / 3 } ?: cut.lastIndexOf(' ').takeIf { it > 0 } ?: limit
        return cut.take(end).trimEnd('.', ',', ' ') + ". The rest is on screen."
    }

    private fun arg(args: Map<String, Any?>, name: String) = args[name]?.toString()?.trim()?.take(80).orEmpty()

    private fun length(seconds: Long): String {
        fun part(n: Long, unit: String) = if (n == 0L) null else "$n $unit${if (n == 1L) "" else "s"}"
        return listOfNotNull(part(seconds / 3600, "hour"), part(seconds % 3600 / 60, "minute"), part(seconds % 60, "second")).joinToString(" and ").ifEmpty { "0 seconds" }
    }

    private fun clockArgs(args: Map<String, Any?>): String =
        time((args["hour"] as? Number)?.toInt() ?: 0, (args["minute"] as? Number)?.toInt() ?: 0)

    private fun whenSaid(args: Map<String, Any?>, key: String, now: LocalDateTime) = arg(args, key).let { if (it.isEmpty()) "" else " " + dates(it, now) }

    /** What a finished action sounds like, or null to read the tool's own answer. */
    private fun done(tool: String, args: Map<String, Any?>, now: LocalDateTime): String? = when (tool) {
        "open_app" -> "Opening ${arg(args, "name")}."
        "set_reminder" -> "I will remind you${whenSaid(args, "at", now)}: ${arg(args, "title")}."
        "create_task" -> "Added the task ${arg(args, "title")}."
        "create_note" -> if (arg(args, "title").startsWith("Routine: ")) "Routine saved." else "Note saved."
        "flashlight" -> "Torch ${arg(args, "state")}."
        "set_volume" -> "Volume ${arg(args, "percent")} percent."
        "set_timer" -> "Timer set for ${length((args["seconds"] as? Number)?.toLong() ?: 0L)}."
        "set_alarm" -> "Alarm set for ${clockArgs(args)}."
        "open_map" -> "Showing ${arg(args, "place")}."
        "web_search" -> "Searching for ${arg(args, "query")}."
        "dial_number" -> "The number is in the dialer."
        "stop_speaking" -> ""
        else -> null
    }

    /** The reply for one finished call. [ok] false means [message] says what went wrong. */
    fun reply(tool: String, args: Map<String, Any?>, ok: Boolean, message: String, style: ReplyStyle, readPrivate: Boolean, now: LocalDateTime): String {
        val limit = if (style == ReplyStyle.FULL) FULL else SHORT
        if (!ok) return "Sorry. " + clean(message.substringAfter("Not run. "), now, limit)
        if (tool in private && !readPrivate) return "It is on your screen."
        return done(tool, args, now) ?: if (tool == "speak") "" else clean(message, now, limit)
    }

    private fun describe(tool: String, args: Map<String, Any?>, now: LocalDateTime): String = when (tool) {
        "open_app" -> "open ${arg(args, "name")}"
        "set_reminder" -> "remind you to ${arg(args, "title")}${whenSaid(args, "at", now)}"
        "create_task" -> "add the task ${arg(args, "title")}"
        "create_note" -> if (arg(args, "title").startsWith("Routine: ")) "save the routine ${arg(args, "title").removePrefix("Routine: ")}" else "save a note: ${arg(args, "title")}"
        "create_event" -> "add the event ${arg(args, "title")}${whenSaid(args, "start", now)}"
        "flashlight" -> "turn the torch ${arg(args, "state")}"
        "set_volume" -> "set the volume to ${arg(args, "percent")} percent"
        "set_timer" -> "start a timer for ${length((args["seconds"] as? Number)?.toLong() ?: 0L)}"
        "set_alarm" -> "set an alarm for ${clockArgs(args)}"
        "dial_number" -> "put ${arg(args, "number")} in the dialer"
        "open_map" -> "show ${arg(args, "place")} on the map"
        "web_search" -> "search the web for ${arg(args, "query")}"
        "clear_notifications" -> "clear your unimportant notifications"
        "teach_phrase" -> "learn that " + args["phrase"] + " means " + args["means"]
        "forget_phrase" -> "forget the phrase " + args["phrase"]
        else -> tool.replace('_', ' ') + args.values.filterNotNull().joinToString(" ", prefix = " ") { it.toString().take(60) }.trimEnd()
    }

    /** "Open Chrome, then turn the torch on. Shall I?" */
    fun question(calls: List<Pair<String, Map<String, Any?>>>, now: LocalDateTime, doubt: Boolean): String {
        val what = calls.joinToString(", then ") { describe(it.first, it.second, now) }
        return (if (doubt) "Did you mean: $what?" else what.replaceFirstChar { it.uppercase() } + ". Shall I?").replace("..", ".")
    }
}
