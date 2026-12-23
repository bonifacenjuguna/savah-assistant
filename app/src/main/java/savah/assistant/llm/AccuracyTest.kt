package savah.assistant.llm

import java.io.File

/** An exam for whatever picks the action: the rules or a model. Plain Kotlin, so the marking is unit tested. */
object AccuracyTest {
    /** [tool] is empty when nothing should be done. [want] must appear in the details given. */
    data class Sample(val text: String, val tool: String, val want: String = "")

    data class Answer(val tool: String?, val detail: String = "") {
        /** What the model actually wrote, for the try-your-own box. */
        var raw: String = ""
    }

    data class ToolInfo(val name: String, val arg: String, val type: String, val about: String)

    val tools = listOf(
        ToolInfo("open_app", "name", "string", "Opens an app"),
        ToolInfo("set_timer", "seconds", "integer", "Starts a countdown, in seconds"),
        ToolInfo("flashlight", "state", "string", "Turns the torch on or off"),
        ToolInfo("set_volume", "percent", "integer", "Sets the volume, 0 to 100"),
        ToolInfo("web_search", "query", "string", "Searches the web"),
        ToolInfo("create_task", "title", "string", "Adds something to the to-do list"),
        ToolInfo("create_note", "body", "string", "Writes down a note"),
        ToolInfo("set_reminder", "title", "string", "Reminds the person later"),
    )

    /** The first eight are the quick exam. Plain wordings and everyday ones are mixed on purpose. */
    val samples = listOf(
        Sample("open chrome", "open_app", "chrome"),
        Sample("it is dark in here, I need some light", "flashlight", "on"),
        Sample("timer 10 minutes", "set_timer", "600"),
        Sample("I want to see my photos in the gallery", "open_app", "gallery"),
        Sample("add task buy milk", "create_task", "milk"),
        Sample("make it quieter, volume 20", "set_volume", "20"),
        Sample("look up the weather in Nairobi online", "web_search", "weather"),
        Sample("how are you today", ""),
        Sample("turn off the torch", "flashlight", "off"),
        Sample("set volume to 50", "set_volume", "50"),
        Sample("launch youtube", "open_app", "youtube"),
        Sample("count down two minutes for my eggs", "set_timer", "120"),
        Sample("google cheap flights to Mombasa", "web_search", "mombasa"),
        Sample("note that the gate code is at the front desk", "create_note", "gate"),
        Sample("don't let me forget to call mom tomorrow", "set_reminder", "mom"),
        Sample("I have to pay the water bill, put it on my list", "create_task", "water"),
        Sample("can you get whatsapp up for me", "open_app", "whatsapp"),
        Sample("remind me at 5pm to water the plants", "set_reminder", "plants"),
        Sample("write down that Jane likes green tea", "create_note", "tea"),
        Sample("silence the phone", "set_volume", "0"),
        Sample("that was a nice movie", ""),
        Sample("find me a recipe for chapati on the internet", "web_search", "chapati"),
    )

    const val QUICK = 8

    fun toolRight(s: Sample, a: Answer) = a.tool.orEmpty() == s.tool

    fun right(s: Sample, a: Answer) = toolRight(s, a) &&
        (s.want.isEmpty() || Regex("\\b" + Regex.escape(s.want), RegexOption.IGNORE_CASE).containsMatchIn(a.detail))

    /** Reads "tool|detail" from a model that answers in text. Anything else counts as no action. */
    fun parse(reply: String): Answer {
        for (line in reply.lineSequence()) {
            val tool = tools.firstOrNull { line.contains(it.name) } ?: continue
            var rest = line.substringAfter(tool.name).trim().trimStart('|', ':', ' ', '*', '`')
            // Some models repeat the argument name, as in "percent: 20".
            if (rest.startsWith(tool.arg)) rest = rest.removePrefix(tool.arg).trimStart(':', '=', '|', ' ')
            return Answer(tool.name, rest.trimEnd('*', '`', ' '))
        }
        return Answer(null)
    }

    /** Examples teach a small model the shape better than rules do. */
    fun textPrompt(command: String) = "Turn the request into one action. Reply with one line only: action|value\n" +
        "Actions: " + tools.joinToString(", ") { it.name } + ", none\n" +
        "Request: open the camera\nReply: open_app|camera\n" +
        "Request: wait five minutes then tell me\nReply: set_timer|300\n" +
        "Request: it is too loud, make it 30\nReply: set_volume|30\n" +
        "Request: I need to see in the dark\nReply: flashlight|on\n" +
        "Request: thank you\nReply: none\n" +
        "Request: $command\nReply:"

    fun schema(t: ToolInfo) = """{"name":"${t.name}","description":"${t.about}","parameters":{"type":"object",""" +
        """"properties":{"${t.arg}":{"type":"${t.type}","description":"${t.about}"}},"required":["${t.arg}"]}}"""

    data class Score(val who: String, val total: Int, val right: Int, val toolRight: Int, val avgMs: Long, val at: Long, val misses: List<String>) {
        val percent: Int get() = if (total == 0) 0 else right * 100 / total
        fun line() = "$who: $right of $total right ($percent%), tool $toolRight of $total, ${"%.1f".format(java.util.Locale.US, avgMs / 1000.0)} s each"
    }

    fun score(who: String, asked: List<Sample>, answers: List<Answer>, totalMs: Long, at: Long): Score {
        val pairs = asked.zip(answers)
        return Score(
            who, pairs.size, pairs.count { right(it.first, it.second) }, pairs.count { toolRight(it.first, it.second) },
            if (pairs.isEmpty()) 0 else totalMs / pairs.size, at,
            pairs.filter { !right(it.first, it.second) }.map { (s, a) ->
                "\"${s.text}\": wanted ${s.tool.ifEmpty { "nothing" }}, got ${a.tool ?: "nothing"} ${a.detail}".trim().take(160)
            }
        )
    }

    /** Rules first; the model only when the rules have no answer. */
    fun team(rules: List<Answer>, model: List<Answer>): List<Answer> = rules.zip(model).map { (r, m) -> if (r.tool != null) r else m }

    /** Highest mark, then quickest. */
    fun best(all: List<Score>): Score? = all.maxWithOrNull(compareBy<Score> { it.percent }.thenByDescending { it.avgMs })
}

/** The newest score of each contender and exam size. Included in backups. */
class AccuracyLog(private val dir: File) {
    private val file get() = File(dir, "accuracy.tsv")

    fun items(): List<AccuracyTest.Score> = if (file.isFile) decode(file.readText()) else emptyList()

    fun add(new: List<AccuracyTest.Score>) = save(new + items())

    fun clear() { file.delete() }

    fun export(): String = encode(items())

    fun merge(text: String): Int {
        val mine = items()
        val new = decode(text).filter { s -> mine.none { it.who == s.who && it.total == s.total } }
        if (new.isNotEmpty()) save(mine + new)
        return new.size
    }

    private fun save(all: List<AccuracyTest.Score>) {
        dir.mkdirs()
        file.writeText(encode(all.sortedByDescending { it.at }.distinctBy { it.who to it.total }.take(30)))
    }

    companion object {
        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace("~~", "~")

        fun encode(all: List<AccuracyTest.Score>): String = all.joinToString("") { s ->
            listOf(clean(s.who), s.total, s.right, s.toolRight, s.avgMs, s.at, s.misses.joinToString("~~") { clean(it) }).joinToString("\t") + "\n"
        }

        fun decode(text: String): List<AccuracyTest.Score> = text.lineSequence().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size != 7) return@mapNotNull null
            runCatching {
                AccuracyTest.Score(p[0], p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toLong(), p[5].toLong(), p[6].split("~~").filter { it.isNotEmpty() })
            }.getOrNull()
        }.toList()
    }
}
