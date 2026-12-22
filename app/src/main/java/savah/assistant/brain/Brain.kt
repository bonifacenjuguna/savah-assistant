package savah.assistant.brain

import java.time.LocalDateTime

/** Step 6.1: a brain only PROPOSES tool calls. It never runs anything; validation and risk rules stay with the app. */
interface Brain {
    val id: String
    fun think(text: String, now: LocalDateTime = LocalDateTime.now()): Plan
}

data class Proposal(val tool: String, val args: Map<String, Any?>, val confidence: Double, val note: String? = null)

/** [steps] in order, or else a [question] to ask the person. */
data class Plan(val steps: List<Proposal>, val question: String? = null)

/** Answers from a script, to prove the contract and to test callers. */
class FakeBrain(private val script: Map<String, Plan> = emptyMap()) : Brain {
    override val id = "fake"
    override fun think(text: String, now: LocalDateTime) = script[text.trim().lowercase()] ?: Plan(emptyList(), "FakeBrain has no script for that.")
}
