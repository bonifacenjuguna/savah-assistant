package savah.assistant.logic

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Regular expressions for flows, with limits. A pattern typed into a flow can be written (or shared) in a way that makes the
 * matcher run for minutes on a short text ("catastrophic backtracking"). Here a pattern is short, the text is short, and the
 * matcher gets a fixed budget of character reads; when the budget runs out the answer is "could not be used", never a hang.
 * Pure Kotlin, unit-tested.
 */
object SafeRegex {
    const val MAX_PATTERN = 120
    const val MAX_INPUT = 500
    private const val MAX_READS = 200_000

    private class OutOfBudget : RuntimeException()

    /** A view of the text that counts every character the matcher reads. */
    private class Metered(private val s: CharSequence) : CharSequence {
        private var reads = 0
        override val length: Int get() = s.length
        override fun get(index: Int): Char {
            if (++reads > MAX_READS) throw OutOfBudget()
            return s[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = s.subSequence(startIndex, endIndex)
        override fun toString(): String = s.toString()
    }

    /** Null when the pattern is fine, otherwise a short reason that never quotes the pattern. */
    fun check(pattern: String): String? {
        if (pattern.isEmpty()) return "The pattern is empty."
        if (pattern.length > MAX_PATTERN) return "The pattern is longer than $MAX_PATTERN characters."
        return try { Pattern.compile(pattern, Pattern.CASE_INSENSITIVE); null }
        catch (e: PatternSyntaxException) { "The pattern is not valid." }
        catch (e: StackOverflowError) { "The pattern is too complicated." }
    }

    /** True or false when the whole text matches the pattern (case does not matter). Null when the pattern or the work was too much. */
    fun fullMatch(pattern: String, text: String): Boolean? {
        if (check(pattern) != null) return null
        return try {
            Pattern.compile(pattern, Pattern.CASE_INSENSITIVE).matcher(Metered(text.take(MAX_INPUT))).matches()
        } catch (e: OutOfBudget) { null }
        catch (e: StackOverflowError) { null }
        catch (e: RuntimeException) { null }
    }
}
