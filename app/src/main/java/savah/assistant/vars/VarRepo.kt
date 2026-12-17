package savah.assistant.vars

import savah.assistant.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The saved variables, kept in step with storage. Screens watch [state]; a running flow works on a [VarSpace] whose changes come back
 * here through [onChange], so the manager shows what a flow did as it happens and a restart keeps it. Every change is written at once
 * (encrypted, like flows). All methods are safe to call from any thread.
 */
object VarRepo {
    private val _state = MutableStateFlow(VarSnapshot())
    val state: StateFlow<VarSnapshot> = _state.asStateFlow()

    val snapshot: VarSnapshot get() = _state.value

    /** Reads the stored text and drops saved values that no flow can use any more. Does not write. */
    @Synchronized fun load(text: String, flows: List<Workflow>) {
        _state.value = reconcile(VarStoreCodec.parse(text), flows)
    }

    private fun reconcile(s: VarSnapshot, flows: List<Workflow>): VarSnapshot {
        val byId = flows.associateBy { it.id }
        val globals = s.globals.map { g ->
            val ok = VarRules.validate(g.decl, g.state.value).ok
            if (ok) g else g.copy(state = VarState(VarRules.safeInitial(g.decl), g.state.at, "Reset"))
        }
        val locals = LinkedHashMap<String, Map<String, VarState>>()
        for ((flowId, states) in s.locals) {
            val f = byId[flowId] ?: continue
            val kept = states.filter { (n, st) -> f.vars.firstOrNull { it.name == n }?.let { d -> d.persist && VarRules.validate(d, st.value).ok } == true }
            if (kept.isNotEmpty()) locals[flowId] = kept
        }
        return VarSnapshot(globals, locals)
    }

    private fun commit(s: VarSnapshot) {
        _state.value = s
        runCatching { Core.store.variablesJson = VarStoreCodec.toJson(s) }
    }

    // ------------------------------------------------------------------ for running flows

    @Synchronized fun onChange(ev: VarChangeEvent) {
        val cur = _state.value
        if (ev.scope == VarScope.GLOBAL) {
            if (cur.globals.none { it.decl.name == ev.name }) return
            commit(cur.copy(globals = cur.globals.map { if (it.decl.name == ev.name) it.copy(state = ev.state) else it }))
        } else {
            val m = (cur.locals[ev.flowId] ?: emptyMap()) + (ev.name to ev.state)
            commit(cur.copy(locals = cur.locals + (ev.flowId to m)))
        }
    }

    /** The variables a real run of [w] works on. Changes are saved as they happen. */
    @Synchronized fun live(w: Workflow): VarSpace {
        val s = _state.value
        return VarSpace(s.globals, w.id, w.name, w.vars, s.locals[w.id] ?: emptyMap(), sink = { onChange(it) })
    }

    /** A copy for the debugger: it sees today's values and changes none of them. */
    fun sandbox(w: Workflow): VarSpace = live(w).copy()

    // ------------------------------------------------------------------ for the manager

    /** Null when the value was kept, otherwise why not. */
    @Synchronized fun setValue(scope: VarScope, flowId: String, name: String, raw: String, by: String = "You"): String? {
        val space = spaceFor(scope, flowId) ?: return "That variable is no longer there."
        return when (val r = space.set(name, raw, by)) {
            is VarWrite.Stored -> null
            is VarWrite.Rejected -> r.message
            VarWrite.NotDeclared -> "That variable is no longer there."
        }
    }

    private fun spaceFor(scope: VarScope, flowId: String): VarSpace? {
        if (scope == VarScope.GLOBAL) return VarSpace(_state.value.globals, "", "", emptyList(), emptyMap(), sink = { onChange(it) })
        val f = Core.workflows.value.firstOrNull { it.id == flowId } ?: return null
        val s = _state.value
        // a manual change to a local must persist even if the local normally resets at the start of a run
        return VarSpace(s.globals, f.id, f.name, f.vars.map { it.copy(persist = true) }, s.locals[f.id] ?: emptyMap(), sink = { onChange(it) })
    }

    /** Resets a variable to its starting value. */
    fun reset(scope: VarScope, flowId: String, decl: VarDecl): String? = setValue(scope, flowId, decl.name, VarRules.safeInitial(decl), "Reset")

    /** Null when created, otherwise why not. */
    @Synchronized fun createGlobal(decl: VarDecl): String? {
        val s = _state.value
        if (s.globals.size >= VarLimits.MAX_GLOBALS) return "You can have at most ${VarLimits.MAX_GLOBALS} global variables."
        VarRules.checkName(decl.name, s.globals.map { it.decl.name })?.let { return it }
        val c = VarRules.validate(decl, decl.initial)
        if (!c.ok) return "The starting value ${c.error}."
        val d = decl.copy(initial = c.value, description = decl.description.take(VarLimits.MAX_DESC))
        commit(s.copy(globals = s.globals + GlobalVar(d, VarState(c.value, System.currentTimeMillis(), "You"))))
        return null
    }

    /** Changes a global's settings. Its value is kept if it still fits the new rules, otherwise it goes back to the starting value. */
    @Synchronized fun updateGlobal(name: String, decl: VarDecl): String? {
        val s = _state.value
        val cur = s.globals.firstOrNull { it.decl.name == name } ?: return "That variable is no longer there."
        val c = VarRules.validate(decl, decl.initial)
        if (!c.ok) return "The starting value ${c.error}."
        val d = decl.copy(name = name, initial = c.value, description = decl.description.take(VarLimits.MAX_DESC))
        val keep = VarRules.validate(d, cur.state.value)
        val st = if (keep.ok) cur.state.copy(value = keep.value) else VarState(c.value, System.currentTimeMillis(), "Reset")
        commit(s.copy(globals = s.globals.map { if (it.decl.name == name) GlobalVar(d, st) else it }))
        return null
    }

    /**
     * Renames a global and, when [updateFlows] is true, every flow that uses it (flows with a local of the same name are left alone).
     * Returns null when done, otherwise why not.
     */
    @Synchronized fun renameGlobal(from: String, to: String, updateFlows: Boolean): String? {
        val s = _state.value
        val cur = s.globals.firstOrNull { it.decl.name == from } ?: return "That variable is no longer there."
        VarRules.checkName(to, s.globals.map { it.decl.name }.filter { !it.equals(from, true) })?.let { return it }
        commit(s.copy(globals = s.globals.map { if (it.decl.name == from) it.copy(decl = cur.decl.copy(name = to)) else it }))
        if (updateFlows) VarUsage.flowsUsingGlobal(from, Core.workflows.value).forEach { Core.saveWorkflow(VarUsage.rename(it, from, to)) }
        return null
    }

    @Synchronized fun deleteGlobal(name: String) {
        val s = _state.value
        commit(s.copy(globals = s.globals.filterNot { it.decl.name == name }))
    }

    /** Moves a local variable into the globals (or reports why it cannot). The flow keeps using the same name. */
    @Synchronized fun promoteLocal(flow: Workflow, name: String): String? {
        val d = flow.vars.firstOrNull { it.name == name } ?: return "That variable is no longer there."
        val s = _state.value
        VarRules.checkName(name, s.globals.map { it.decl.name })?.let { return "A global called $name already exists." }
        val st = s.locals[flow.id]?.get(name) ?: VarState(VarRules.safeInitial(d))
        commit(s.copy(globals = s.globals + GlobalVar(d.copy(persist = true), st)))
        Core.saveWorkflow(flow.copy(vars = flow.vars.filterNot { it.name == name }))
        return null
    }

    /** A flow was saved: forget saved values its locals no longer have or can no longer hold. */
    @Synchronized fun onFlowSaved(w: Workflow) {
        val s = _state.value
        val mine = s.locals[w.id] ?: return
        val kept = mine.filter { (n, st) -> w.vars.firstOrNull { it.name == n }?.let { d -> d.persist && VarRules.validate(d, st.value).ok } == true }
        if (kept.size == mine.size) return
        commit(s.copy(locals = if (kept.isEmpty()) s.locals - w.id else s.locals + (w.id to kept)))
    }

    @Synchronized fun onFlowDeleted(id: String) {
        val s = _state.value
        if (id in s.locals) commit(s.copy(locals = s.locals - id))
    }

    /** Empties the change trail of every variable. Values stay. */
    @Synchronized fun clearHistory() {
        val s = _state.value
        commit(VarSnapshot(
            s.globals.map { it.copy(state = it.state.copy(history = emptyList())) },
            s.locals.mapValues { (_, m) -> m.mapValues { (_, st) -> st.copy(history = emptyList()) } }
        ))
    }

    /** Applies the result of an import. */
    @Synchronized fun replaceGlobals(list: List<GlobalVar>) { commit(_state.value.copy(globals = list)) }
}
