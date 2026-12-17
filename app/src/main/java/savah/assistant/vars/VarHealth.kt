package savah.assistant.vars

import savah.assistant.core.*

enum class VarSeverity { INFO, WARNING, PROBLEM }

/** One thing the Variable Manager's check found. [name] and [flowId] say where, so the screen can jump there. */
data class VarIssue(val severity: VarSeverity, val title: String, val detail: String, val name: String = "", val flowId: String = "")

/** Looks over every variable and every flow for mistakes that would only show up when a flow runs. Pure Kotlin, unit-tested. */
object VarHealth {
    fun check(globals: List<GlobalVar>, flows: List<Workflow>): List<VarIssue> {
        val out = ArrayList<VarIssue>()
        val globalByName = globals.associateBy { it.decl.name }
        val usesByFlow = flows.associateWith { VarUsage.uses(it) }

        // each flow against what it can see
        for (f in flows) {
            val uses = usesByFlow.getValue(f)
            val locals = f.vars.associateBy { it.name }
            fun declOf(n: String): VarDecl? = locals[n] ?: globalByName[n]?.decl

            for ((name, u) in uses) {
                if (name in FlowVars.SYSTEM) continue
                val d = declOf(name)
                if (d == null) {
                    if (u.reads && !u.writes) out += VarIssue(VarSeverity.WARNING, "{$name} is used but never set",
                        "\"${f.name}\" reads {$name}, but no step sets it and no variable has that name. It stays as typed. Check the spelling or create the variable.", name, f.id)
                    continue
                }
                if (u.writes && d.readOnly) out += VarIssue(VarSeverity.PROBLEM, "{$name} is read-only",
                    "\"${f.name}\" tries to change it, and the step will fail. Make the variable writable or remove the step.", name, f.id)
            }
            for (lw in VarUsage.literalWrites(f)) {
                val d = declOf(lw.name) ?: continue
                val c = VarRules.validate(d, lw.value)
                if (!c.ok) out += VarIssue(VarSeverity.PROBLEM, "{${lw.name}} will refuse a value",
                    "A step in \"${f.name}\" sets it to something that is not ${VarRules.needs(d.type)}${if (d.type == VarType.NUMBER && (d.min != null || d.max != null)) " in range" else ""}.", lw.name, f.id)
            }
            for (n in VarUsage.screenWrites(f)) {
                val d = declOf(n) ?: continue
                val keeps = !locals.containsKey(n) || d.persist
                if (keeps && !d.allowScreen) out += VarIssue(VarSeverity.PROBLEM, "{$n} cannot keep screen text",
                    "\"${f.name}\" reads text from the screen into it, but it is kept after the run. Turn on Allow screen text for it, or use a temporary variable.", n, f.id)
            }
            for (n in VarUsage.shownInMessages(f)) {
                val d = declOf(n) ?: continue
                if (d.masked) out += VarIssue(VarSeverity.INFO, "{$n} is hidden in messages",
                    "\"${f.name}\" shows it in a message. Hidden variables appear as dots there.", n, f.id)
            }
            // locals that nothing in the flow uses
            for (d in f.vars) if (!uses.containsKey(d.name)) out += VarIssue(VarSeverity.INFO, "{${d.name}} is not used",
                "It is declared in \"${f.name}\" but no step uses it.", d.name, f.id)
            // a local hiding a global
            for (d in f.vars) if (globalByName.containsKey(d.name)) out += VarIssue(VarSeverity.WARNING, "{${d.name}} hides a global",
                "\"${f.name}\" has its own {${d.name}}, so it never sees the global one of the same name.", d.name, f.id)
        }

        // globals
        for (g in globals) {
            val n = g.decl.name
            val users = flows.filter { f -> f.vars.none { it.name == n } && usesByFlow.getValue(f).containsKey(n) }
            if (users.isEmpty()) out += VarIssue(VarSeverity.INFO, "{$n} is not used", "No flow uses this global variable.", n)
            val writers = users.filter { usesByFlow.getValue(it).getValue(n).writes }
            if (writers.size > 1) out += VarIssue(VarSeverity.INFO, "{$n} is changed by ${writers.size} flows",
                "${writers.joinToString(", ") { "\"${it.name}\"" }} all change it, so the value depends on which ran last.", n)
            val st = g.state
            if (st.value.isNotEmpty() && !VarRules.validate(g.decl, st.value).ok) out += VarIssue(VarSeverity.PROBLEM, "{$n} holds a value of the wrong kind",
                "Its current value is not ${VarRules.needs(g.decl.type)}. Reset it to its starting value.", n)
        }
        return out.sortedWith(compareByDescending<VarIssue> { it.severity.ordinal }.thenBy { it.name })
    }
}
