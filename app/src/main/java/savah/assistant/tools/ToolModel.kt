package savah.assistant.tools

/**
 * Roadmap Step 1.1: the tool contract. Everything an AI (later) or a person (now) can ask Savah to do is a [Tool] with a
 * [ToolSpec]. The spec is the only description of the tool: its arguments, its risk and its limits. Nothing outside the
 * registry can be called, and nothing runs before [ToolRegistry.validate] says the call is valid.
 */

/** How dangerous a tool is. LOW runs by itself, MEDIUM runs and is logged prominently, HIGH needs a confirmation (Step 1.3). */
enum class RiskLevel(val label: String) {
    LOW("low"), MEDIUM("medium"), HIGH("high");

    /** The rule from the spec: only high-risk tools must be confirmed by the person before they run. */
    val needsConfirmation: Boolean get() = this == HIGH
}

/** The kinds of argument a tool can take. Deliberately small, so every value can be checked exactly. */
enum class ArgType(val json: String) {
    STRING("string"), INTEGER("integer"), NUMBER("number"), BOOLEAN("boolean")
}

/**
 * One argument of a tool.
 * - [allowed]: only for STRING, the complete list of accepted values (compared exactly).
 * - [min] / [max]: only for INTEGER and NUMBER, inclusive.
 * - [maxLength]: only for STRING.
 */
data class ArgSpec(
    val name: String,
    val type: ArgType,
    val description: String,
    val required: Boolean = true,
    val allowed: List<String>? = null,
    val min: Double? = null,
    val max: Double? = null,
    val maxLength: Int = DEFAULT_MAX_LENGTH
) {
    init {
        require(NAME_RULE.matches(name)) { "Argument name '$name' must be lower case letters, digits and _ (2 to 40 characters)" }
        require(description.isNotBlank()) { "Argument '$name' needs a description" }
        require(allowed == null || type == ArgType.STRING) { "Argument '$name': 'allowed' only works for strings" }
        require(allowed == null || (allowed.isNotEmpty() && allowed.toSet().size == allowed.size)) { "Argument '$name': 'allowed' must be a list without repeats" }
        val numeric = type == ArgType.INTEGER || type == ArgType.NUMBER
        require((min == null && max == null) || numeric) { "Argument '$name': min and max only work for numbers" }
        require(min == null || max == null || min <= max) { "Argument '$name': min is bigger than max" }
        require(maxLength in 1..MAX_STRING_LENGTH) { "Argument '$name': maxLength must be 1 to $MAX_STRING_LENGTH" }
    }

    companion object {
        const val DEFAULT_MAX_LENGTH = 500
        const val MAX_STRING_LENGTH = 5000
        val NAME_RULE = Regex("^[a-z][a-z0-9_]{1,39}$")
    }
}

/**
 * The full description of a tool.
 * - [expect]: one plain sentence that the Verifier (Step 1.4) will check after the tool ran.
 * - [timeoutMs] and [retries]: used by the Executor (Step 1.4).
 * - [undoable]: true when the tool can be reversed (Step 7.3).
 */
data class ToolSpec(
    val name: String,
    val description: String,
    val args: List<ArgSpec> = emptyList(),
    val risk: RiskLevel,
    val expect: String,
    val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    val retries: Int = 0,
    val undoable: Boolean = false
) {
    init {
        require(NAME_RULE.matches(name)) { "Tool name '$name' must be lower case letters, digits and _ (2 to 40 characters)" }
        require(description.isNotBlank()) { "Tool '$name' needs a description" }
        require(expect.isNotBlank()) { "Tool '$name' needs an expected outcome" }
        require(args.map { it.name }.toSet().size == args.size) { "Tool '$name' has two arguments with the same name" }
        require(args.size <= MAX_ARGS) { "Tool '$name' has more than $MAX_ARGS arguments" }
        require(timeoutMs in 100..MAX_TIMEOUT_MS) { "Tool '$name': timeout must be 100 to $MAX_TIMEOUT_MS ms" }
        require(retries in 0..MAX_RETRIES) { "Tool '$name': retries must be 0 to $MAX_RETRIES" }
    }

    fun arg(name: String): ArgSpec? = args.firstOrNull { it.name == name }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 10_000L
        const val MAX_TIMEOUT_MS = 120_000L
        const val MAX_RETRIES = 3
        const val MAX_ARGS = 12
        val NAME_RULE = Regex("^[a-z][a-z0-9_]{1,39}$")
    }
}

/** What a tool returns. Both kinds go back to the Brain as context for the next step. */
sealed class ToolResult {
    /** [historyMessage] replaces [message] in the saved action log when the full message should not be kept. */
    data class Success(val message: String, val data: Map<String, Any?> = emptyMap(), val historyMessage: String? = null) : ToolResult()
    data class Failure(val reason: String, val retryable: Boolean = false) : ToolResult()
}

/** A request to run a tool. [args] are raw values, exactly as they came in (for example from JSON). */
data class ToolCall(val tool: String, val args: Map<String, Any?> = emptyMap())

/** A tool. [execute] only ever receives arguments that passed [ToolRegistry.validate]. */
interface Tool {
    val spec: ToolSpec
    suspend fun execute(args: Map<String, Any?>): ToolResult

    /**
     * Step 1.4: after a successful run, look at the phone and say whether [ToolSpec.expect] really happened.
     * The default is "not checked": a tool without a check is never reported as failed because of it.
     */
    suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success): Verification = Verification.NotChecked("This tool has no automatic check.")
}
