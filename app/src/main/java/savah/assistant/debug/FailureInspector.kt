package savah.assistant.debug

import savah.assistant.core.ActionType
import savah.assistant.core.FailureMode
import savah.assistant.core.FlowGraph
import savah.assistant.core.FlowNode
import savah.assistant.core.FlowVars
import savah.assistant.core.Step

/** A change the Failure Inspector can offer to make to the failing step. The screen applies it; nothing here touches a flow. */
sealed class NodePatch {
    data class Target(val value: String) : NodePatch()
    data class WaitTimeout(val ms: Long) : NodePatch()
    data class OnFail(val mode: FailureMode) : NodePatch()
}

data class FixSuggestion(val label: String, val patch: NodePatch? = null)

/** What the interpreter knew at the moment a step failed. Held in memory for the inspector; never stored. */
class FailureContext(
    val node: FlowNode?,
    val step: Step?,
    val deviceConnected: Boolean,
    val activePackage: String,
    val expectedPackage: String,
    val labels: List<String>,
    val vars: VarView,
    val attempts: Int,
    val interventions: List<String>,
    val read: ElementRead?,
    val varCapReached: Boolean,
    val simulated: Boolean,
    val expandedTarget: String,
    /** Why a variable refused the value (never contains the value itself). */
    val varProblem: String? = null
)

/** A diagnosis: what failed, the likely reasons (most likely first), what Savah saw, and what could fix it. */
data class FailureReport(
    val kind: FailureKind,
    val nodeId: String?,
    val what: String,
    val causes: List<String>,
    val observed: List<String>,
    val nearMatches: List<String>,
    val fixes: List<FixSuggestion>
) {
    val title: String get() = kind.title
}

/**
 * Turns "Step failed: Click element OK" into an explanation. It only reasons from facts the interpreter really had (was the service
 * connected, which app was in front, what the step asked for, what was on screen) and says "likely", never "certainly".
 */
object FailureInspector {
    private val A11Y = FlowGraph.A11Y_ACTIONS

    fun inspect(c: FailureContext): FailureReport {
        val s = c.step
        val a = s?.action
        val unset = s?.let { unsetPlaceholders(it.target, c.vars) }.orEmpty()
        val wrongApp = c.expectedPackage.isNotBlank() && c.activePackage.isNotBlank() && c.activePackage != c.expectedPackage
        val kind = when {
            a == null -> FailureKind.UNEXPECTED
            c.varProblem != null && (a == ActionType.SET_VAR || a == ActionType.READ_TEXT || a == ActionType.READ_OCR) -> FailureKind.VAR_REJECTED
            a in A11Y && !c.deviceConnected -> FailureKind.ACCESSIBILITY_LOST
            (a == ActionType.SET_VAR || a == ActionType.READ_TEXT || a == ActionType.READ_OCR) && c.varCapReached -> FailureKind.VAR_LIMIT
            unset.isNotEmpty() && a in listOf(ActionType.CLICK, ActionType.SCROLL_FORWARD, ActionType.SCROLL_BACKWARD, ActionType.READ_TEXT) -> FailureKind.VARIABLE_UNSET
            a == ActionType.READ_TEXT && c.read is ElementRead.Secret -> FailureKind.SECRET_FIELD
            a == ActionType.READ_TEXT && c.read is ElementRead.Empty -> FailureKind.EMPTY_TEXT
            (a == ActionType.CLICK || a == ActionType.READ_TEXT) && wrongApp -> FailureKind.WRONG_APP
            a == ActionType.CLICK || a == ActionType.READ_TEXT -> FailureKind.ELEMENT_NOT_FOUND
            a == ActionType.READ_OCR -> FailureKind.OCR_EMPTY
            a == ActionType.LAUNCH_APP -> FailureKind.LAUNCH_FAILED
            a == ActionType.SCROLL_FORWARD || a == ActionType.SCROLL_BACKWARD -> FailureKind.NOT_SCROLLABLE
            a == ActionType.BACK || a == ActionType.HOME -> FailureKind.GESTURE_FAILED
            else -> FailureKind.UNEXPECTED
        }
        val target = c.expandedTarget
        val near = if (kind == FailureKind.ELEMENT_NOT_FOUND || kind == FailureKind.WRONG_APP) nearMatches(target, c.labels) else emptyList()
        val causes = ArrayList<String>()
        val fixes = ArrayList<FixSuggestion>()
        val observed = ArrayList<String>()

        if (c.simulated) causes += "This was a pretend screen. The scenario you chose did not provide what this step needed."
        when (kind) {
            FailureKind.ACCESSIBILITY_LOST -> {
                causes += "The Savah accessibility service is off or was stopped by Android (battery savers do this)."
                causes += "Another accessibility app took over."
                fixes += FixSuggestion("Turn the Accessibility Engine back on, then try again")
            }
            FailureKind.VAR_REJECTED -> {
                causes += c.varProblem.orEmpty()
                causes += "A saved variable checks every value against the rules set for it in Variables (type, range, read-only, screen text)."
                fixes += FixSuggestion("Change the variable's rules in Variables, or use a different variable")
            }
            FailureKind.VAR_LIMIT -> {
                causes += "A flow can hold at most ${CAP_VARS} variables at once and this step needed a new one."
                fixes += FixSuggestion("Reuse a variable you no longer need instead of making a new one")
            }
            FailureKind.VARIABLE_UNSET -> {
                causes += "The step uses {${unset.first()}}, but nothing has set it yet at this point. Savah leaves an unknown {name} exactly as typed, so the step looked for the text \"{${unset.first()}}\"."
                causes += "An earlier step that sets it was skipped, failed and continued, or sits on a different path."
                fixes += FixSuggestion("Set {${unset.first()}} earlier on every path that reaches this step")
            }
            FailureKind.SECRET_FIELD -> {
                causes += "That element is a password field. Savah never reads those, on purpose."
                fixes += FixSuggestion("Read a different element, or leave this value for the person to type")
            }
            FailureKind.EMPTY_TEXT -> {
                causes += "The element is there but has no text or description to read."
                causes += "The words are drawn as a picture. \"Read the words on screen\" can read those."
                fixes += FixSuggestion("Use Read the words on screen (OCR) instead")
            }
            FailureKind.WRONG_APP -> {
                causes += "The step looks only in the app that is in front, and a different app is showing."
                causes += "The app closed, was covered by a call or a notification, or an earlier step did not open it."
                fixes += FixSuggestion("Add a Launch app step before this one")
                if (near.isNotEmpty()) fixes += FixSuggestion("Use \"${near.first()}\" instead", NodePatch.Target(near.first()))
            }
            FailureKind.ELEMENT_NOT_FOUND -> {
                causes += "The label, text or id does not match what the app shows (spelling, capitals, or the app is in another language)."
                if (s?.action == ActionType.CLICK) causes += "The screen had not finished loading within ${s.waitTimeoutMs / 1000} s."
                causes += "The element is off screen, so scrolling to it first may be needed."
                causes += "A pop-up or dialog is covering it."
                if (near.isNotEmpty()) fixes += FixSuggestion("Use \"${near.first()}\" instead", NodePatch.Target(near.first()))
                if (s?.action == ActionType.CLICK && s.waitTimeoutMs < 15_000L) fixes += FixSuggestion("Wait up to 15 s for it to appear", NodePatch.WaitTimeout(15_000L))
                fixes += FixSuggestion("Put an If Element exists check before this step")
            }
            FailureKind.OCR_EMPTY -> {
                causes += "The app marks its screen as secure, so Android refuses a screenshot of it."
                causes += "Reading the screen picture needs Android 11 or newer, and Android limits how often it may be done."
                causes += "The screen had no readable words yet."
                fixes += FixSuggestion("Add a short wait before reading")
            }
            FailureKind.LAUNCH_FAILED -> {
                causes += "The app is not installed, or it has no screen to open."
                causes += "Android blocked opening an app from the background."
                fixes += FixSuggestion("Check the app name in the step and in Supported Apps")
            }
            FailureKind.NOT_SCROLLABLE -> {
                causes += "Nothing on the screen could be scrolled in that direction (already at the end, or the container is not scrollable)."
                fixes += FixSuggestion("Name the list to scroll, or leave the target empty for the whole screen")
            }
            FailureKind.GESTURE_FAILED -> {
                causes += "Android did not carry out the Back or Home gesture, usually because the accessibility service was interrupted."
            }
            else -> causes += "No specific cause could be worked out from what Savah saw."
        }
        if (c.interventions.isNotEmpty())
            causes.add(if (c.simulated) 1.coerceAtMost(causes.size) else 0, "Earlier in this session you ${c.interventions.takeLast(2).joinToString(" and ")}. That can leave later steps without what they need.")
        if (c.attempts > 1) observed += "Tried ${c.attempts} times."
        if (s != null && s.action == ActionType.CLICK) observed += "Waited up to ${s.waitTimeoutMs / 1000} s for the element."
        if (c.deviceConnected) {
            if (c.expectedPackage.isNotBlank()) observed += "Flow's app: ${c.expectedPackage}."
            observed += if (c.activePackage.isBlank()) "No app window was readable." else "In front: ${c.activePackage}."
        } else observed += "The accessibility service was not connected."
        if (s != null && s.onFail == FailureMode.STOP && s.action != ActionType.STOP && kind != FailureKind.ACCESSIBILITY_LOST)
            fixes += FixSuggestion("Skip this step if it fails, and carry on", NodePatch.OnFail(FailureMode.CONTINUE))

        val what = if (s == null) "A step failed." else "\"${NodeNaming.title(c.node ?: FlowNode("", savah.assistant.core.NodeKind.ACTION, 0f, 0f, step = s))}\" failed."
        return FailureReport(kind, c.node?.id, what, causes, observed, near, fixes)
    }

    /** A report for an ending that is not one failed step: out of time, a safety limit, a step that is not set up, a stop. */
    fun fromStop(detail: String, kind: FailureKind?, nodeId: String?, timeoutMs: Long = 0L): FailureReport {
        val k = kind ?: FailureKind.UNEXPECTED
        val causes = ArrayList<String>(); val fixes = ArrayList<FixSuggestion>()
        when (k) {
            FailureKind.TIMEOUT -> {
                causes += "Waits, and clicks that wait for an element to appear, used up the flow's whole time budget${if (timeoutMs > 0) " (${timeoutMs / 1000} s)" else ""}."
                causes += "A step kept retrying because its element never appeared."
                fixes += FixSuggestion("Raise the timeout in Flow settings, or shorten the waits")
                fixes += FixSuggestion("Run Explore all paths to see the slowest path through the flow")
            }
            FailureKind.LIMIT -> causes += "The flow went through more than 500 steps, which Savah treats as a runaway."
            FailureKind.CONFIG -> { causes += detail; fixes += FixSuggestion("Open the step and fill in what is missing") }
            FailureKind.GUARD -> causes += "The condition guarding this step was false when it was reached."
            FailureKind.ABORTED -> causes += "You stopped the session."
            else -> causes += detail.ifBlank { "Something unexpected happened." }
        }
        return FailureReport(k, nodeId, detail, causes, emptyList(), emptyList(), fixes)
    }


    /** Names used as {name} in [text] that have no value yet. {time}, {date} and {app} are always set. */
    fun unsetPlaceholders(text: String, vars: VarView): List<String> =
        if (!text.contains('{')) emptyList() else FlowVars.names(text).filter { !vars.values.containsKey(it) }.toList()

    /** The few labels on screen most like [target]: same words in another case, containing it, or a typo away. */
    fun nearMatches(target: String, labels: List<String>, max: Int = 3): List<String> {
        val t = target.trim()
        if (t.isEmpty()) return emptyList()
        val limit = maxOf(2, t.length / 4)
        return labels.map { it.trim() }.filter { it.isNotEmpty() && it != t }.distinct().mapNotNull { l ->
            val d = when {
                l.equals(t, ignoreCase = true) -> 0
                l.contains(t, ignoreCase = true) || t.contains(l, ignoreCase = true) -> 1
                else -> levenshtein(l.lowercase().take(60), t.lowercase().take(60)).takeIf { it <= limit }
            }
            d?.let { l to it }
        }.sortedBy { it.second }.take(max).map { it.first }
    }

    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}
