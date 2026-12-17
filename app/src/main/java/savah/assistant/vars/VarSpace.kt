package savah.assistant.vars

import savah.assistant.core.VarDecl
import savah.assistant.core.VarLimits
import savah.assistant.core.VarScope
import savah.assistant.core.VarType

/** One change to a value, kept in a short trail. For a hidden variable the values are not kept (null), only that it changed. */
data class VarEdit(val at: Long, val by: String, val old: String?, val new: String?)

/** The stored state of a variable: its value, when and by whom it last changed, whether it came from the screen, and recent changes. */
data class VarState(
    val value: String,
    val at: Long = 0L,
    val by: String = "",
    val screen: Boolean = false,
    val history: List<VarEdit> = emptyList()
)

data class GlobalVar(val decl: VarDecl, val state: VarState)

/** Everything stored: the global variables, and the saved values of local variables (flow id, then name). */
data class VarSnapshot(val globals: List<GlobalVar> = emptyList(), val locals: Map<String, Map<String, VarState>> = emptyMap())

enum class VarReject { READ_ONLY, WRONG_TYPE, OUT_OF_RANGE, SCREEN_NOT_ALLOWED }

sealed class VarWrite {
    data class Stored(val value: String, val changed: Boolean) : VarWrite()
    data class Rejected(val reason: VarReject, val message: String) : VarWrite()
    object NotDeclared : VarWrite()
}

/** Handed to the store when a value that must outlive the run changed. */
class VarChangeEvent(val scope: VarScope, val flowId: String, val name: String, val state: VarState)

/** A declared variable as a screen or the interpreter sees it. */
class VarEntry(val scope: VarScope, val decl: VarDecl, val state: VarState) {
    val name: String get() = decl.name
}

/**
 * The variables one flow run can see: the global ones plus that flow's own locals, with the rules for reading and writing them.
 * A name is looked up in the flow's locals first, then in the globals (the closest one wins). Pure Kotlin, unit-tested.
 *
 * A write is checked before it is kept: read-only variables refuse it, the value must fit the type and range, and text that came from
 * the screen is refused by any variable that outlives the run unless it was set to accept it. A refused write changes nothing.
 * Changes that must outlive the run go to [sink]; a [copy] has none, which is how the debugger can run without touching real values.
 */
class VarSpace(
    globals: List<GlobalVar>,
    private val flowId: String,
    private val flowName: String,
    localDecls: List<VarDecl>,
    localStates: Map<String, VarState>,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val sink: ((VarChangeEvent) -> Unit)? = null
) {
    private class Slot(val scope: VarScope, var decl: VarDecl, var state: VarState)

    private val globalSlots = LinkedHashMap<String, Slot>()
    private val localSlots = LinkedHashMap<String, Slot>()

    init {
        globals.forEach { g -> globalSlots[g.decl.name] = Slot(VarScope.GLOBAL, g.decl, g.state) }
        localDecls.forEach { d ->
            val saved = localStates[d.name]
            val ok = saved != null && VarRules.validate(d, saved.value).ok
            localSlots[d.name] = Slot(VarScope.LOCAL, d, if (ok && d.persist) saved!! else VarState(VarRules.safeInitial(d)))
        }
    }

    private fun slot(name: String): Slot? = localSlots[name] ?: globalSlots[name]

    fun has(name: String): Boolean = slot(name) != null
    fun typeOf(name: String): VarType? = slot(name)?.decl?.type
    fun scopeOf(name: String): VarScope? = slot(name)?.scope
    fun read(name: String): String? = slot(name)?.state?.value
    fun isScreen(name: String): Boolean = slot(name)?.state?.screen == true
    fun isMasked(name: String): Boolean = slot(name)?.let { it.decl.masked || it.state.screen } == true

    /** Names whose values must not be shown or copied into messages. */
    fun maskedNames(): Set<String> = (globalSlots.values + localSlots.values).filter { slot(it.decl.name) === it && (it.decl.masked || it.state.screen) }.map { it.decl.name }.toSet()

    /** Values by name, the closest scope winning. */
    fun snapshot(): Map<String, String> {
        val m = HashMap<String, String>()
        globalSlots.forEach { (k, v) -> m[k] = v.state.value }
        localSlots.forEach { (k, v) -> m[k] = v.state.value }
        return m
    }

    /** Every visible declared variable, locals first. */
    fun entries(): List<VarEntry> = (localSlots.values + globalSlots.values.filter { it.decl.name !in localSlots }).map { VarEntry(it.scope, it.decl, it.state) }

    /** Called when a run starts: a local that does not keep its value goes back to its starting value. */
    fun beginRun() {
        localSlots.values.forEach { s ->
            if (!s.decl.persist) s.state = VarState(VarRules.safeInitial(s.decl))
        }
    }

    private fun persists(s: Slot) = s.scope == VarScope.GLOBAL || s.decl.persist

    /** Writes a value for a flow. [fromScreen] says the text was read from the screen (or built from such text). */
    fun write(name: String, raw: String, fromScreen: Boolean, by: String = flowName): VarWrite {
        val s = slot(name) ?: return VarWrite.NotDeclared
        val d = s.decl
        if (d.readOnly) return VarWrite.Rejected(VarReject.READ_ONLY, "{$name} is read-only. Change it by hand in Variables.")
        if (fromScreen && !d.allowScreen && persists(s))
            return VarWrite.Rejected(VarReject.SCREEN_NOT_ALLOWED, "{$name} is kept after the run, so it does not accept text read from the screen. Allow that for it in Variables.")
        return store(s, raw, fromScreen, by)
    }

    /** A change made by hand (the manager or the debugger). Read-only does not apply, because a person is choosing. */
    fun set(name: String, raw: String, by: String): VarWrite {
        val s = slot(name) ?: return VarWrite.NotDeclared
        return store(s, raw, false, by)
    }

    private fun store(s: Slot, raw: String, fromScreen: Boolean, by: String): VarWrite {
        val d = s.decl
        val check = VarRules.validate(d, raw, lenient = fromScreen)
        if (!check.ok) {
            val reason = if (check.error!!.contains("allowed value")) VarReject.OUT_OF_RANGE else VarReject.WRONG_TYPE
            return VarWrite.Rejected(reason, VarRules.refusal(d, check))
        }
        val old = s.state
        if (check.value == old.value && fromScreen == old.screen) return VarWrite.Stored(check.value, false)
        val now = clock()
        val masked = d.masked || fromScreen
        val edit = VarEdit(now, by, if (masked) null else old.value.take(VarLimits.MAX_HISTORY_VALUE), if (masked) null else check.value.take(VarLimits.MAX_HISTORY_VALUE))
        s.state = VarState(check.value, now, by, fromScreen, (listOf(edit) + old.history).take(VarLimits.MAX_HISTORY))
        if (persists(s)) sink?.invoke(VarChangeEvent(s.scope, if (s.scope == VarScope.LOCAL) flowId else "", d.name, s.state))
        return VarWrite.Stored(check.value, true)
    }

    /** A copy that changes nothing outside itself. Reads see today's values; writes stay in the copy. */
    fun copy(): VarSpace {
        val g = globalSlots.values.map { GlobalVar(it.decl, it.state) }
        val c = VarSpace(g, flowId, flowName, localSlots.values.map { it.decl }, emptyMap(), clock, null)
        localSlots.forEach { (k, v) -> c.localSlots[k]?.state = v.state }
        return c
    }
}
