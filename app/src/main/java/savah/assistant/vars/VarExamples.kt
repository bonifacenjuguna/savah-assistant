package savah.assistant.vars

import savah.assistant.core.*

/**
 * Example variables for the Variable Manager's empty page: a handful of globals (one of every type, plus a read-only and a hidden one)
 * and a small example flow that carries local ones. Everything is ordinary data, so the person can edit or delete any of it.
 * Safe to call more than once: what is already there is left alone.
 */
object VarExamples {
    const val FLOW_ID = "example-variables-flow"
    const val FLOW_NAME = "Example: variables"

    private val globals = listOf(
        VarDecl("greeting", VarType.TEXT, "Hello", description = "Text every flow can use"),
        VarDecl("run_count", VarType.NUMBER, "0", min = 0.0, description = "A count a flow can add to"),
        VarDecl("daily_goal", VarType.NUMBER, "10", min = 1.0, max = 100.0, description = "A number kept between 1 and 100"),
        VarDecl("alerts_on", VarType.BOOLEAN, "true", description = "A yes or no switch"),
        VarDecl("wake_time", VarType.TIME, "07:30", description = "A time of day"),
        VarDecl("launch_day", VarType.DATE, "2026-12-31", description = "A calendar day"),
        VarDecl("app_name", VarType.TEXT, "Savah", readOnly = true, description = "Read-only: flows read it, only you change it"),
        VarDecl("secret_note", VarType.TEXT, "", sensitive = true, description = "Hidden in the app and never exported")
    )

    private val locals = listOf(
        VarDecl("counter", VarType.NUMBER, "0", persist = true, description = "Keeps its value between runs"),
        VarDecl("last_result", VarType.TEXT, "", persist = false, description = "Starts empty at every run"),
        VarDecl("step_done", VarType.BOOLEAN, "false", persist = false, description = "Goes back to No at every run"),
        VarDecl("retry_limit", VarType.NUMBER, "3", persist = true, readOnly = true, min = 1.0, max = 10.0, description = "A read-only local"),
        VarDecl("started_at", VarType.TIME, "09:00", persist = true, description = "A local time of day")
    )

    /** Adds the examples that are not there yet and returns how many variables were added. */
    fun add(): Int {
        var added = 0
        for (g in globals) if (VarRepo.createGlobal(g) == null) added++
        if (Core.workflows.value.none { it.id == FLOW_ID }) {
            Core.saveWorkflow(Workflow(FLOW_ID, FLOW_NAME, description = "Holds the local example variables. Safe to delete.", vars = locals))
            added += locals.size
        }
        return added
    }
}
