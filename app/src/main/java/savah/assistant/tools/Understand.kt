package savah.assistant.tools

import savah.assistant.brain.Brain
import java.time.LocalDateTime

/** One sentence into calls or a question. Home and voice both use this, so they never disagree. */
object Understand {
    /** [asked] is the sentence to remember when a [question] was asked; [repaired] means a typo was fixed to make sense of it. */
    class Result(val calls: List<ToolCall>, val question: String? = null, val asked: String = "", val repaired: Boolean = false, val command: Boolean = false) {
        /** Nothing was recognised at all, as opposed to a command with a detail missing. */
        val unknown get() = calls.isEmpty() && question?.startsWith("I did not understand") != false
    }

    fun read(input: String, brain: Brain, routines: Map<String, String> = emptyMap(), asked: String = "", now: LocalDateTime = LocalDateTime.now()): Result {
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
