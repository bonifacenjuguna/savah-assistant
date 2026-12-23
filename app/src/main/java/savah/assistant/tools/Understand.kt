package savah.assistant.tools

import savah.assistant.brain.Brain
import savah.assistant.brain.WhenParser
import savah.assistant.lists.ListBook
import savah.assistant.understand.DateWords
import savah.assistant.understand.ListWords
import savah.assistant.understand.Questions
import savah.assistant.understand.FollowUps
import savah.assistant.understand.Grammar
import savah.assistant.understand.Guess
import savah.assistant.understand.PhraseBook
import savah.assistant.understand.Rewriter
import java.time.LocalDateTime

/**
 * One sentence into calls or a question. Home and voice both use this, so they never disagree.
 * Order: teaching, your phrases, follow-ups, the exact rules, everyday meaning, chains, "did you mean".
 */
object Understand {
    /** [asked] is the sentence to remember when a [question] was asked; [repaired] means the meaning was guessed or repaired. */
    class Result(val calls: List<ToolCall>, val question: String? = null, val asked: String = "", val repaired: Boolean = false, val command: Boolean = false) {
        /** Nothing was recognised at all, as opposed to a command with a detail missing. */
        val unknown get() = calls.isEmpty() && question?.startsWith("I did not understand") != false
    }

    /** What the person taught, and what was done just before. */
    class Context(val taught: List<PhraseBook.Entry> = emptyList(), val last: List<ToolCall> = emptyList(), val listed: List<ListBook.Item> = emptyList())

    /** Tools whose words are free text, so they are never pieced together from a chain. */
    private val freeText = setOf("create_task", "create_note", "set_reminder", "web_search", "speak")

    private val teach = Regex(
        """(?:when(?:ever)? i say|if i say|teach(?: that| me that)?:?|learn(?: that)?:?|nikisema) ["']?(.+?)["']?(?:,? (?:i mean|it means|that means|you should|means|namaanisha)|\s*=|, do) ["']?(.+?)["']?""",
        RegexOption.IGNORE_CASE
    )

    private fun about(text: String): ToolCall? {
        val s = text.trim().trimEnd('.', '!', '?')
        teach.matchEntire(s)?.let { return ToolCall("teach_phrase", mapOf("phrase" to it.groupValues[1], "means" to it.groupValues[2])) }
        Regex("""forget (?:the phrase|when i say) ["']?(.+?)["']?""", RegexOption.IGNORE_CASE).matchEntire(s)?.let {
            return ToolCall("forget_phrase", mapOf("phrase" to it.groupValues[1]))
        }
        if (Regex("""(?:my phrases|list (?:my )?phrases|what phrases do you know)""", RegexOption.IGNORE_CASE).matches(s)) return ToolCall("list_phrases", emptyMap())
        Regex("""(?:fix|check|correct) (?:the |my )?grammar(?: of| in)?:? (.+)""", RegexOption.IGNORE_CASE).matchEntire(s)?.let {
            return ToolCall("fix_grammar", mapOf("text" to it.groupValues[1]))
        }
        return null
    }

    fun read(
        input: String, brain: Brain, routines: Map<String, String> = emptyMap(), asked: String = "",
        now: LocalDateTime = LocalDateTime.now(), context: Context = Context()
    ): Result {
        about(input)?.let { return Result(listOf(it), command = true) }
        val text = PhraseBook.apply(context.taught, input) ?: input
        fun exact(t: String, before: String = "") = plain(t, brain, routines, before, now)

        ListWords.read(text, context.listed)?.let { return Result(listOf(it.call), repaired = it.guess, command = it.call.tool != "show_list") }
        if (Questions.parse(text, now.toLocalDate()) != null) return Result(listOf(ToolCall("ask_data", mapOf("question" to text))))

        FollowUps.read(text, context.last, now) { exact(it).calls.isNotEmpty() || Rewriter.rewrite(it).changed }?.let {
            return Result(it)
        }
        val base = exact(text, asked)
        if (text.trim().startsWith("say ", ignoreCase = true)) return base
        // "open the torch" reads as an app name, so meaning gets a second look at those.
        if (base.calls.isNotEmpty() && !base.calls.all { it.tool == "open_app" }) return due(base, now)

        val meaning = Rewriter.rewrite(text)
        if (meaning.changed) {
            val read = exact(meaning.text, asked)
            if (read.calls.isNotEmpty()) return due(Result(polish(read.calls), repaired = meaning.guess || read.repaired, command = read.command), now)
        }
        if (base.calls.isNotEmpty()) return base
        if (asked.isNotEmpty()) {
            val joined = Rewriter.rewrite("$asked $text")
            val read = exact(joined.text)
            if (read.calls.isNotEmpty()) return Result(polish(read.calls), repaired = joined.guess)
        }
        if (meaning.changed) {
            val read = exact(meaning.text)
            if (read.question != null && !read.unknown) return Result(emptyList(), read.question, meaning.text)
        }

        // "it's dark and wake me at 6": each part must be understood, and none may carry free words.
        val parts = text.split(Regex("""\s+(?:and then|and|then)\s+""", RegexOption.IGNORE_CASE))
        if (parts.size in 2..4) {
            val reads = parts.map { part -> Rewriter.rewrite(part).let { m -> exact(m.text) to m.guess } }
            if (reads.all { (r, _) -> r.calls.isNotEmpty() && r.calls.none { it.tool in freeText } })
                return Result(reads.flatMap { it.first.calls }, repaired = reads.any { it.second })
        }

        if (base.unknown && parts.size == 1) {
            val familiar = Guess.known + context.taught.filter { '*' !in it.said }.map { it.said }
            Guess.best(text, familiar)?.let { guess ->
                val read = exact(PhraseBook.apply(context.taught, guess) ?: guess)
                if (read.calls.isNotEmpty()) return Result(read.calls, repaired = true)
            }
        }
        return base
    }

    /** Saved words get capitals and apostrophes. */
    private fun polish(calls: List<ToolCall>) = calls.map { c ->
        if (c.tool != "create_task" && c.tool != "create_note" && c.tool != "set_reminder") c
        else ToolCall(c.tool, c.args.mapValues { (k, v) -> if ((k == "title" || k == "body") && v is String) Grammar.tidy(v) else v })
    }

    private const val CLOCK = """\d{1,2}(?:[:.]\d\d)?(?: ?[ap]m)?"""
    private const val WEEKDAY = "(?:today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday)"

    /** A title, then when: "pay rent friday at 5", "pay rent on 5 january". */
    private val ending = Regex(
        """(.{2,}?),? (?:by |due |on |before )?""" +
            """((?:in \d{1,3} ?(?:minutes?|hours?|days?))|(?:(?:$WEEKDAY )?at $CLOCK)|(?:${DateWords.PATTERN}(?:,? at $CLOCK)?))""",
        RegexOption.IGNORE_CASE
    )

    /** "add task pay rent friday" gets a due date instead of keeping the day in its title. */
    private fun due(result: Result, now: LocalDateTime): Result {
        val call = result.calls.singleOrNull()?.takeIf { it.tool == "create_task" && it.args["due"] == null } ?: return result
        val title = call.args["title"] as? String ?: return result
        val m = ending.matchEntire(Rewriter.times(title)) ?: return result
        val at = WhenParser.parse(m.groupValues[2], now) ?: return result
        val args = call.args + mapOf("title" to m.groupValues[1].trim(), "due" to at)
        return Result(listOf(ToolCall("create_task", args)), repaired = result.repaired, command = result.command)
    }

    private fun plain(input: String, brain: Brain, routines: Map<String, String>, asked: String, now: LocalDateTime): Result {
        val first = brain.think(input, now)
        val chained = first.steps.size > 1
        val saying = input.trim().startsWith("say ", ignoreCase = true)
        val plan = if (saying) null else ActionCommands.plan(input, now, routines)?.takeUnless { it.size < 2 && chained }
        if (plan != null) return Result(plan, command = true)
        // A reply such as "at 5pm" completes the question asked just before.
        var thought = first
        if (thought.question != null && asked.isNotEmpty()) brain.think("$asked $input", now).let { if (it.question == null) thought = it }
        thought.question?.let { return Result(emptyList(), it, input) }
        return Result(thought.steps.map { ToolCall(it.tool, it.args) }, repaired = thought.steps.any { it.confidence < 0.9 })
    }
}
