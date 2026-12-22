package savah.assistant.templates

import savah.assistant.core.*
import org.json.JSONArray
import org.json.JSONObject

/** Where a template came from. Only [BUILT_IN] templates ship inside the app; the rest live in the person's own storage. */
enum class TemplateSource(val label: String) { BUILT_IN("Built in"), MINE("Made by you"), IMPORTED("Imported") }

enum class TemplateCategory(val label: String, val blurb: String) {
    STARTER("Starter", "Small, safe flows to learn how Savah works"),
    SCREEN("Apps and screen", "Tap, scroll and react to what an app shows"),
    CAPTURE("Capture", "Screenshots and moments worth keeping"),
    POWER("Charging and battery", "React to the charger"),
    CONNECT("Wi-Fi and Bluetooth", "React to networks and devices"),
    PLACES("Places", "Do something when you arrive or leave"),
    ROUTINE("Routines", "Several steps, one tap"),
    CUSTOM("Yours", "Templates you made or imported")
}

enum class Difficulty(val label: String) { EASY("Easy"), MEDIUM("Some setup"), ADVANCED("Advanced") }

enum class SlotKind { APP, TEXT, NUMBER }

/**
 * A blank in a template that the person fills in before the flow is made. In the template's flow the blank is written as
 * `[[key]]` and replaced everywhere it appears (see [FlowTemplate.instantiate]). [NUMBER] slots are checked to be whole numbers.
 */
data class TemplateSlot(
    val key: String,
    val label: String,
    val kind: SlotKind,
    val hint: String = "",
    val default: String = ""
)

/** What a template needs on the phone, so the screen can say so before the flow exists. */
enum class Need(val label: String, val engine: Engine?) {
    ACCESSIBILITY("Accessibility Engine", Engine.ACCESSIBILITY),
    AUTOMATION("Automation Engine", Engine.AUTOMATION),
    CAPTURE("Capture Engine", Engine.CAPTURE),
    LOCATION("Location permission", null),
    SUPPORTED_APP("The app in Supported Apps", null)
}

/**
 * A flow with blanks. Plain data: no Android classes, so every rule here is unit-tested.
 * [flow] is stored exactly like a normal flow, with `[[key]]` tokens where [slots] go.
 */
data class FlowTemplate(
    val id: String,
    val name: String,
    val tagline: String,
    val description: String,
    val category: TemplateCategory,
    val flow: Workflow,
    val slots: List<TemplateSlot> = emptyList(),
    val tags: List<String> = emptyList(),
    val difficulty: Difficulty = Difficulty.EASY,
    val source: TemplateSource = TemplateSource.BUILT_IN,
    val author: String = "Savah",
    val version: Int = 1,
    val featured: Boolean = false,
    val createdAt: Long = 0L,
    /** Fingerprint and name of the key that signed the file this template came from. Set only when the signature was valid at import. */
    val signer: String = "",
    val signerName: String = ""
) {
    /** Everything the finished flow will need, worked out from what it does. */
    fun needs(): List<Need> {
        val out = LinkedHashSet<Need>()
        val w = flow
        if (w.allSteps().any { it.action in FlowGraph.A11Y_ACTIONS } || w.hasConditions() || (w.trigger != TriggerType.MANUAL && !w.trigger.system)
            || w.graph?.trigger()?.trigger?.let { it != TriggerType.MANUAL && !it.system } == true) out += Need.ACCESSIBILITY
        out += Need.AUTOMATION
        if (w.allSteps().any { it.action == ActionType.SCREENSHOT }) out += Need.CAPTURE
        val trig = w.graph?.trigger()?.trigger ?: w.trigger
        if (trig == TriggerType.LOCATION_ARRIVE || trig == TriggerType.LOCATION_LEAVE) out += Need.LOCATION
        if (w.targetPackage.isNotBlank()) out += Need.SUPPORTED_APP
        return out.toList()
    }

    /** Lines in plain words, one per step, in the order the flow walks them. */
    fun outline(): List<String> = TemplateText.outline(flow)

    /** Keys written as [[key]] anywhere in the flow that no slot covers. A template with any of these is broken. */
    fun undeclaredTokens(): Set<String> {
        val seen = LinkedHashSet<String>()
        flow.mapText { s -> TOKEN.findAll(s).forEach { seen += it.groupValues[1] }; s }
        return seen - slots.map { it.key }.toSet()
    }

    /** Null when [values] fill every slot properly, otherwise the first problem in words the person can read. */
    fun check(values: Map<String, String>): String? {
        for (s in slots) {
            val v = (values[s.key] ?: s.default).trim()
            if (v.isEmpty()) return "Fill in \"${s.label}\"."
            if (v.length > 200) return "\"${s.label}\" is too long."
            if (s.kind == SlotKind.NUMBER) {
                val n = v.toLongOrNull() ?: return "\"${s.label}\" must be a whole number."
                if (n < 0 || n > 600_000) return "\"${s.label}\" must be between 0 and 600000."
            }
        }
        return null
    }

    /**
     * The flow with every blank filled in, under a new id, switched off and with no history. [name] overrides the name.
     * Blanks the person left empty fall back to the slot's default.
     */
    fun instantiate(values: Map<String, String>, newId: String, name: String? = null): Workflow {
        val filled = slots.associate { it.key to (values[it.key] ?: it.default).trim() }
        val sub = { s: String -> TOKEN.replace(s) { m -> filled[m.groupValues[1]] ?: m.value } }
        val base = flow.mapText(sub)
        val fresh = base.graph?.let { g ->
            // fresh node ids, so two flows made from one template never share ids
            val map = g.nodes.associate { it.id to FlowGraph.newId() }
            g.copy(
                nodes = g.nodes.map { it.copy(id = map.getValue(it.id)) },
                edges = g.edges.map { FlowEdge(map.getValue(it.from), it.port, map.getValue(it.to)) }
            )
        }
        return base.copy(
            id = newId, name = (name ?: base.name).trim().take(60).ifBlank { this.name }, enabled = false,
            createdAt = 0L, modifiedAt = 0L, guarded = false, favorite = false, graph = fresh,
            script = base.script?.withoutGrants()
        )
    }

    companion object {
        val TOKEN = Regex("\\[\\[([a-z][a-z0-9_]{0,23})\\]\\]")
    }
}

/** Applies [f] to every piece of text a flow holds. Used to fill slots and to find them. */
fun Workflow.mapText(f: (String) -> String): Workflow {
    fun c(x: Condition?) = x?.copy(value = f(x.value))
    fun s(x: Step) = x.copy(target = f(x.target), guard = c(x.guard))
    return copy(
        name = f(name), description = f(description), targetPackage = f(targetPackage), triggerValue = f(triggerValue),
        steps = steps.map(::s),
        branches = branches.map { Branch(c(it.condition)!!, it.steps.map(::s)) },
        graph = graph?.copy(nodes = graph.nodes.map { n -> n.copy(value = f(n.value), condition = c(n.condition), step = n.step?.let(::s)) })
    )
}

/** The words that describe a flow's steps. Shared by the template preview and tests. */
object TemplateText {
    fun trigger(t: TriggerType, v: String): String = when (t) {
        TriggerType.MANUAL -> "When you tap Run"
        TriggerType.APP_OPENED -> "When the chosen app comes to the front"
        TriggerType.ELEMENT_APPEARS -> "When \"$v\" appears on screen"
        TriggerType.TEXT_DETECTED -> "When the text \"$v\" is seen"
        TriggerType.CHARGING_STARTED -> "When the charger is connected"
        TriggerType.CHARGING_STOPPED -> "When the charger is disconnected"
        TriggerType.WIFI_CONNECTED -> "When Wi-Fi connects"
        TriggerType.WIFI_DISCONNECTED -> "When Wi-Fi disconnects"
        TriggerType.BLUETOOTH_CONNECTED -> "When a Bluetooth device connects"
        TriggerType.BLUETOOTH_DISCONNECTED -> "When a Bluetooth device disconnects"
        TriggerType.LOCATION_ARRIVE -> "When you arrive at ${Place.parse(v)?.name ?: "your place"}"
        TriggerType.LOCATION_LEAVE -> "When you leave ${Place.parse(v)?.name ?: "your place"}"
    }

    fun step(s: Step): String = when (s.action) {
        ActionType.CLICK -> "Tap \"${s.target}\""
        ActionType.SCROLL_FORWARD -> "Scroll forward"
        ActionType.SCROLL_BACKWARD -> "Scroll back"
        ActionType.WAIT -> "Wait ${(s.target.toLongOrNull() ?: 0L).let { if (it >= 1000) "${it / 1000.0} s".replace(".0 s", " s") else "$it ms" }}"
        ActionType.LAUNCH_APP -> "Open the app"
        ActionType.SCREENSHOT -> "Take a screenshot"
        ActionType.NOTIFY -> "Show the message \"${s.target}\""
        ActionType.BACK -> "Press Back"
        ActionType.HOME -> "Press Home"
        ActionType.STOP -> "Stop"
        ActionType.SET_VAR -> "Set ${s.target.substringBefore('=').trim()}"
        ActionType.READ_TEXT -> "Read text from the screen"
        ActionType.READ_OCR -> "Read the words on screen"
        ActionType.RUN_TOOL -> "Run a Savah tool: ${s.target.take(60)}"
    }

    fun condition(c: Condition): String = when (c.type) {
        ConditionType.ELEMENT_EXISTS -> "\"${c.value}\" is on screen"
        ConditionType.ELEMENT_MISSING -> "\"${c.value}\" is not on screen"
        ConditionType.TEXT_EQUALS -> "the text is exactly \"${c.value}\""
        ConditionType.TEXT_CONTAINS -> "the text contains \"${c.value}\""
        ConditionType.APP_ACTIVE -> "the app is in front"
        ConditionType.LOGIC -> savah.assistant.logic.Logic.title(c).lowercase()
        ConditionType.EXPR -> "the expression ${c.value.take(60)} is true"
        else -> "${c.type.label.lowercase()} ${c.value.substringAfter('=', c.value)}"
    }

    /** Walks the graph from the trigger (Yes path first). A flow without a graph is described from its plain steps. */
    fun outline(w: Workflow): List<String> {
        val out = ArrayList<String>()
        val g = w.graph
        if (g == null) {
            out += trigger(w.trigger, w.triggerValue)
            w.steps.forEach { out += step(it) }
            w.branches.forEach { b -> out += "If ${condition(b.condition)}: " + b.steps.joinToString(", then ") { step(it).replaceFirstChar { c -> c.lowercase() } } }
            return out
        }
        val t = g.trigger() ?: return out
        out += trigger(t.trigger, t.value)
        val seen = HashSet<String>()
        fun walk(id: String?, prefix: String) {
            var cur = id?.let { g.node(it) }
            while (cur != null && seen.add(cur.id)) {
                when (cur.kind) {
                    NodeKind.ACTION -> { out += prefix + (cur.step?.let(::step) ?: "Do something"); cur = g.next(cur.id, 0) }
                    NodeKind.CONDITION -> {
                        out += prefix + "If " + (cur.condition?.let(::condition) ?: "a check passes") + ":"
                        walk(g.target(cur.id, 0), "$prefix    ")
                        if (g.target(cur.id, 1) != null) { out += prefix + "Otherwise:"; walk(g.target(cur.id, 1), "$prefix    ") }
                        cur = null
                    }
                    NodeKind.TRIGGER -> cur = null
                }
            }
        }
        walk(g.target(t.id, 0), "")
        return out
    }
}

// ---------------------------------------------------------------- JSON (one template = one flow JSON with a "template" block)

private const val KEY = "template"

/**
 * The flow inside a template carries the placeholder id "template", so every template would share one id. A file with two or more of
 * them was refused as "the same flow more than once". The file's flow id is the template's own id, which is unique.
 */
fun FlowTemplate.toJson(): JSONObject = flow.copy(id = id).toJson().put(
    KEY, JSONObject()
        .put("tid", id).put("title", name).put("tagline", tagline).put("about", description).put("cat", category.name)
        .put("diff", difficulty.name).put("author", author).put("ver", version).put("tags", JSONArray(tags))
        .put("created", createdAt)
        .put("slots", JSONArray(slots.map {
            JSONObject().put("key", it.key).put("label", it.label).put("kind", it.kind.name).put("hint", it.hint).put("def", it.default)
        }))
)

/** Reads a template back. A plain flow (no "template" block) becomes a template with no blanks, named after the flow. */
fun JSONObject.toTemplate(source: TemplateSource, fallbackId: String): FlowTemplate {
    val flow = toWorkflow()
    val t = optJSONObject(KEY)
    fun list(a: JSONArray?) = a?.let { x -> (0 until x.length()).map { x.getString(it) } } ?: emptyList()
    val slots = t?.optJSONArray("slots")?.let { a ->
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val key = o.optString("key")
            if (!FlowTemplate.TOKEN.matches("[[${key}]]")) null
            else TemplateSlot(key, o.optString("label", key).take(60), runCatching { SlotKind.valueOf(o.optString("kind")) }.getOrDefault(SlotKind.TEXT),
                o.optString("hint").take(120), o.optString("def").take(200))
        }
    } ?: emptyList()
    return FlowTemplate(
        id = t?.optString("tid").orEmpty().ifBlank { fallbackId }.take(80),
        name = t?.optString("title").orEmpty().ifBlank { flow.name }.take(60), tagline = t?.optString("tagline").orEmpty().ifBlank { flow.description }.take(120),
        description = t?.optString("about").orEmpty().ifBlank { flow.description }.take(600),
        category = runCatching { TemplateCategory.valueOf(t?.optString("cat").orEmpty()) }.getOrDefault(TemplateCategory.CUSTOM),
        flow = flow, slots = slots, tags = list(t?.optJSONArray("tags")).take(8).map { it.take(24) },
        difficulty = runCatching { Difficulty.valueOf(t?.optString("diff").orEmpty()) }.getOrDefault(Difficulty.MEDIUM),
        source = source, author = t?.optString("author").orEmpty().ifBlank { "Unknown" }.take(60),
        version = t?.optInt("ver", 1) ?: 1, createdAt = t?.optLong("created", 0L) ?: 0L
    )
}
