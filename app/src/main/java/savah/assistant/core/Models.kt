package savah.assistant.core

import savah.assistant.script.toFlowScript
import org.json.JSONArray
import org.json.JSONObject

enum class Engine(val label: String) {
    OVERLAY("Overlay Engine"),
    ACCESSIBILITY("Accessibility Engine"),
    AUTOMATION("Automation Engine"),
    CAPTURE("Capture Engine"),
    NOTIFICATION("Notification Engine")
}

enum class EngineStatus { ENABLED, DISABLED, AUTH_REQUIRED, UNAVAILABLE }

enum class Severity { INFO, WARNING, ERROR }

data class ActivityEntry(
    val time: Long,
    val engine: Engine,
    val severity: Severity,
    val message: String
)

/** Data categories the user may allow the Accessibility Engine to collect. */
enum class DataCategory(val label: String) {
    TEXT("Visible text and labels"),
    DESCRIPTIONS("Button names and descriptions"),
    ROLES("Element roles and types"),
    HIERARCHY("Element hierarchy"),
    PROPERTIES("Interaction properties"),
    TIMESTAMPS("Event timestamps")
}

data class UiNode(
    val depth: Int,
    val className: String,
    val text: String?,
    val description: String?,
    val viewId: String?,
    val clickable: Boolean,
    val scrollable: Boolean,
    val bounds: String,
    val visible: Boolean = true,
    /** On or off for a switch or checkbox, null for everything else. */
    val checked: Boolean? = null
)

data class Observation(
    val time: Long,
    val packageName: String,
    val eventType: String,
    val texts: List<String>
)

// ---------- Automation model ----------

/**
 * What starts a flow. [system] triggers come from the phone itself (charger, Wi-Fi, Bluetooth, a place) and do not need the
 * accessibility service to notice them; the flow's own steps still may.
 */
enum class TriggerType(val label: String, val system: Boolean = false) {
    MANUAL("Manual (run button)"),
    APP_OPENED("Selected app becomes active"),
    ELEMENT_APPEARS("Element appears"),
    TEXT_DETECTED("Text detected"),
    CHARGING_STARTED("Charger connected", true),
    CHARGING_STOPPED("Charger disconnected", true),
    WIFI_CONNECTED("Wi-Fi connects", true),
    WIFI_DISCONNECTED("Wi-Fi disconnects", true),
    BLUETOOTH_CONNECTED("Bluetooth device connects", true),
    BLUETOOTH_DISCONNECTED("Bluetooth device disconnects", true),
    LOCATION_ARRIVE("I arrive at a place", true),
    LOCATION_LEAVE("I leave a place", true)
}

enum class ConditionType(val label: String) {
    ELEMENT_EXISTS("Element exists"),
    ELEMENT_MISSING("Element does not exist"),
    TEXT_EQUALS("Text equals"),
    TEXT_CONTAINS("Text contains"),
    APP_ACTIVE("Target app is active"),
    /** The four below look at variables, not at the screen. The value is "name=expected". */
    VAR_EQUALS("Variable equals"),
    VAR_CONTAINS("Variable contains"),
    VAR_GREATER("Variable is greater than"),
    VAR_LESS("Variable is less than"),
    /** More variable checks (v0.0.5). The value is "name=expected" like the four above. "Is empty" and "is not empty" ignore the expected part. */
    VAR_NOT_EQUALS("Variable does not equal"),
    VAR_NOT_CONTAINS("Variable does not contain"),
    VAR_STARTS_WITH("Variable starts with"),
    VAR_ENDS_WITH("Variable ends with"),
    VAR_GREATER_EQ("Variable is at least"),
    VAR_LESS_EQ("Variable is at most"),
    /** Expected is a range written 10..20, both ends included. For dates and times too: 2026-01-01..2026-12-31. */
    VAR_BETWEEN("Variable is between"),
    /** Expected is a list written a, b, c. */
    VAR_IN_LIST("Variable is one of"),
    /** Expected is a pattern that must fit the whole value. */
    VAR_MATCHES("Variable matches pattern"),
    VAR_EMPTY("Variable is empty"),
    VAR_NOT_EMPTY("Variable is not empty"),
    /** A true/false expression such as {n} > 3 and contains({title}, "ok"). The value is the expression. */
    EXPR("Expression"),
    /** A group of checks joined by all / any / exactly one / at least N, which can hold other groups. The value is the group as text. */
    LOGIC("Condition group")
}

enum class ActionType(val label: String) {
    CLICK("Click element"),
    SCROLL_FORWARD("Scroll container forward"),
    SCROLL_BACKWARD("Scroll container backward"),
    WAIT("Wait (ms)"),
    LAUNCH_APP("Launch app"),
    SCREENSHOT("Take screenshot"),
    NOTIFY("Show message"),
    BACK("Press Back"),
    HOME("Press Home"),
    STOP("Stop flow"),
    /** Target is "name=value". The value may use {other} variables and one simple sum such as {n}+1. */
    SET_VAR("Set variable"),
    /** Target is "name=label or id of the element"; its text goes into the variable. */
    READ_TEXT("Read element text into variable"),
    /** Target is "name"; the text found on the screen (text recognition on the phone) goes into the variable. */
    READ_OCR("Read screen text (OCR) into variable"),
    /** Target is a tool call in JSON, optionally "name=" first to keep the answer in a variable. */
    RUN_TOOL("Run a Savah tool")
}

/** What to do when the previous step failed or no branch matched. */
enum class FailureMode(val label: String) { STOP("Stop"), CONTINUE("Skip step and continue") }

data class Condition(val type: ConditionType, val value: String = "")

/** A single step: optional condition guard, an action, and a selector/argument. */
data class Step(
    val action: ActionType,
    val target: String = "",       // text/label/viewId for click/scroll, package for launch, ms for wait
    val guard: Condition? = null,  // step only runs when the guard holds; otherwise the step is a no-match
    val onFail: FailureMode = FailureMode.STOP,
    val waitTimeoutMs: Long = 5000
)

/** A user-defined branch: if [condition] holds, run [steps]. First match wins. */
data class Branch(val condition: Condition, val steps: List<Step>)

data class Workflow(
    val id: String,
    val name: String,
    val description: String = "",
    val targetPackage: String = "",
    val trigger: TriggerType = TriggerType.MANUAL,
    val triggerValue: String = "",
    val steps: List<Step> = emptyList(),
    val branches: List<Branch> = emptyList(),
    val fallbackStop: Boolean = true,   // no branch matches -> stop (safe default)
    val maxRuns: Int = 1,
    val timeoutMs: Long = 60_000,
    val enabled: Boolean = false,
    val folder: String = "",
    val tags: List<String> = emptyList(),
    /** Visual definition. When present the engine runs the graph; older flows have none and run as before. */
    val graph: FlowGraph? = null,
    val schema: Int = 2,
    /** When the flow was first saved. 0 means unknown (flows saved before dates were kept). */
    val createdAt: Long = 0L,
    /** When the flow's content last changed. Switching it on or off does not count. 0 means unknown. */
    val modifiedAt: Long = 0L,
    /** Protected: editing it or running it by hand asks for the fingerprint or screen lock first. */
    val guarded: Boolean = false,
    /** Starred: listed first, on the home-screen widget and as an app shortcut. */
    val favorite: Boolean = false,
    /** Definitions of this flow's own (local) variables. Global variables are kept by the Variable Manager. */
    val vars: List<VarDecl> = emptyList(),
    /** Reusable condition groups and expressions of this flow (v0.0.5). They travel with the flow, so backups, sharing and templates keep them. */
    val logic: List<savah.assistant.logic.LogicBlock> = emptyList(),
    /**
     * The flow's script (v0.0.5). It is always kept with the flow; it only runs when [FlowScript.enabled] is on, and the Steps and
     * Canvas are kept untouched either way, so switching back loses nothing.
     */
    val script: savah.assistant.script.FlowScript? = null
) {
    /** True when this flow is run by its script instead of its Steps and Canvas. */
    val runsScript: Boolean get() = script?.enabled == true

    /**
     * For a script flow these are the steps the script amounts to, found by reading its code, so everything that reasons about a
     * flow through its steps (the safety review, the scheduler, Smart Analysis) sees a script flow for what it does.
     */
    fun allSteps(): List<Step> {
        val sc = script
        if (sc != null && sc.enabled) return savah.assistant.script.ScriptScan.steps(sc.source)
        return graph?.nodes?.mapNotNull { it.step } ?: (steps + branches.flatMap { it.steps })
    }
    fun hasConditions(): Boolean {
        val sc = script
        if (sc != null && sc.enabled) return savah.assistant.script.ScriptScan.analyze(sc.source).readsScreen
        return graph?.nodes?.any { it.kind == NodeKind.CONDITION } ?: branches.isNotEmpty()
    }
    fun hasContent(): Boolean {
        val sc = script
        if (sc != null && sc.enabled) return sc.hasCode()
        return graph?.nodes?.any { it.kind != NodeKind.TRIGGER } ?: (steps.isNotEmpty() || branches.isNotEmpty())
    }
}

/** How one step of a run went: 1 done, 2 failed, 3 skipped (the same codes as the canvas colours). Never holds variable values or read text. */
data class StepResult(val label: String, val result: Int, val ms: Long)

data class RunRecord(
    val time: Long,
    val workflowName: String,
    val success: Boolean,
    val detail: String,
    val workflowId: String = "",
    val steps: List<StepResult> = emptyList(),
    /** True for a run made from the Flow Debugger on the real phone. Kept in the history, but not counted as the flow's own runs. */
    val debug: Boolean = false
)

// ---------- JSON helpers ----------

internal fun Condition.toJson() = JSONObject().put("t", type.name).put("v", value)
internal fun JSONObject.toCondition() = Condition(ConditionType.valueOf(getString("t")), optString("v"))

internal fun Step.toJson() = JSONObject()
    .put("a", action.name).put("t", target)
    .put("g", guard?.toJson()).put("f", onFail.name).put("w", waitTimeoutMs)

internal fun JSONObject.toStep() = Step(
    ActionType.valueOf(getString("a")), optString("t"),
    optJSONObject("g")?.toCondition(), FailureMode.valueOf(optString("f", "STOP")),
    optLong("w", 5000)
)

fun Workflow.toJson(): JSONObject = JSONObject()
    .put("id", id).put("name", name).put("desc", description)
    .put("pkg", targetPackage).put("trig", trigger.name).put("trigV", triggerValue)
    .put("steps", JSONArray(steps.map { it.toJson() }))
    .put("branches", JSONArray(branches.map { b ->
        JSONObject().put("c", b.condition.toJson()).put("s", JSONArray(b.steps.map { it.toJson() }))
    }))
    .put("fallbackStop", fallbackStop).put("max", maxRuns)
    .put("timeout", timeoutMs).put("enabled", enabled)
    .put("schema", schema).put("folder", folder).put("tags", JSONArray(tags))
    .apply { graph?.let { put("graph", it.toJson()) } }
    .apply { if (createdAt > 0) put("created", createdAt); if (modifiedAt > 0) put("modified", modifiedAt) }
    .apply { if (guarded) put("grd", true); if (favorite) put("fav", true) }
    .apply { if (vars.isNotEmpty()) put("vars", vars.toVarJson()) }
    .apply { if (logic.isNotEmpty()) put("logic", savah.assistant.logic.logicToJson(logic)) }
    .apply { script?.let { put("scr", it.toJson()) } }

fun JSONObject.toWorkflow(): Workflow {
    val steps = getJSONArray("steps").let { a -> (0 until a.length()).map { a.getJSONObject(it).toStep() } }
    val branches = getJSONArray("branches").let { a ->
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val s = o.getJSONArray("s")
            Branch(o.getJSONObject("c").toCondition(), (0 until s.length()).map { s.getJSONObject(it).toStep() })
        }
    }
    return Workflow(
        getString("id"), getString("name"), optString("desc"), optString("pkg"),
        TriggerType.valueOf(optString("trig", "MANUAL")), optString("trigV"),
        steps, branches, optBoolean("fallbackStop", true), optInt("max", 1),
        optLong("timeout", 60_000), optBoolean("enabled", false),
        optString("folder"),
        optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
        optJSONObject("graph")?.let { runCatching { FlowGraph.fromJson(it) }.getOrNull() },
        optInt("schema", 1),
        optLong("created", 0L), optLong("modified", 0L),
        optBoolean("grd", false), optBoolean("fav", false),
        parseVarDecls(optJSONArray("vars")),
        logic = savah.assistant.logic.parseLogicBlocks(optJSONArray("logic")),
        script = optJSONObject("scr")?.toFlowScript()
    )
}
