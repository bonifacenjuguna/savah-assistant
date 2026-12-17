package savah.assistant.automation

import android.content.Context
import savah.assistant.accessibility.SavahAccessibilityService
import savah.assistant.core.*
import savah.assistant.debug.*
import kotlinx.coroutines.*

/**
 * Automation Engine. Runs only what the user configured. When nothing matches
 * or something unexpected happens the safe default is to stop.
 */
/** How a run ended. [started] is false when it was refused before any step ran; [busy] means another flow was running. */
data class RunOutcome(val started: Boolean, val success: Boolean, val detail: String, val busy: Boolean = false)

object AutomationEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val runCounts = HashMap<String, Int>()
    private lateinit var appCtx: Context
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        appCtx = context.applicationContext
        SystemTriggers.start(appCtx)
        EmergencyGestures.start(appCtx)
        scope.launch {
            Core.events.collect { ev ->
                when (ev) {
                    is CoreEvent.EmergencyStop -> stopCurrent("Emergency stop")
                    is CoreEvent.RunWorkflow -> Core.workflows.value.firstOrNull { it.id == ev.id }?.let { run(it, manual = true) }
                    is CoreEvent.SystemEvent -> fireTriggers { it.trigger == ev.type && (ev.detail.isEmpty() || it.id == ev.detail) }
                    is CoreEvent.AppChanged -> fireTriggers { it.trigger == TriggerType.APP_OPENED && it.targetPackage == ev.pkg }
                    is CoreEvent.UiEvent -> fireTriggers { w ->
                        w.targetPackage == ev.pkg && when (w.trigger) {
                            TriggerType.TEXT_DETECTED, TriggerType.ELEMENT_APPEARS ->
                                w.triggerValue.isNotBlank() && ev.texts.any { it.contains(w.triggerValue, true) }
                            else -> false
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    private fun fireTriggers(match: (Workflow) -> Boolean) {
        if (!Core.store.engineEnabled(Engine.AUTOMATION)) return
        Core.workflows.value.filter { it.enabled && it.trigger != TriggerType.MANUAL && match(it) }
            .forEach { run(it, manual = false) }
    }

    fun stopCurrent(reason: String) {
        job?.cancel()
        job = null
        val id = Core.activeWorkflowId.value
        if (id != null) {
            Core.activeWorkflowId.value = null
            Core.log(Engine.AUTOMATION, "Flow stopped: $reason", Severity.WARNING)
        }
    }

    /** Returns null when it starts, or a human-readable reason it didn't. */
    fun validate(w: Workflow, requireEnabledEngine: Boolean = true): String? {
        if (requireEnabledEngine && !Core.store.engineEnabled(Engine.AUTOMATION)) return if (!Core.store.appOn) "Savah is paused" else "Automation Engine is disabled"
        val needsA11y = w.allSteps().any { it.action in FlowGraph.A11Y_ACTIONS } || w.hasConditions() || (w.trigger != TriggerType.MANUAL && !w.trigger.system)
        if (needsA11y && SavahAccessibilityService.instance == null) return "Accessibility service is not connected"
        if (w.targetPackage.isBlank() && needsA11y && !w.runsScript) return "Choose a target app"
        if (w.targetPackage.isNotBlank() && w.targetPackage !in Core.store.selectedApps) return "Target app is not in Supported Apps"
        if (!w.hasContent()) return "Flow has no steps"
        if (w.runsScript) return savah.assistant.script.ScriptChecks.issues(w, Core.store.selectedApps).firstOrNull { it.blocking }?.message
        val g = w.graph
        if (g != null) return g.issues(w, Core.store.selectedApps).firstOrNull { it.blocking }?.message
        if (w.allSteps().any { it.action == ActionType.CLICK && it.target.isBlank() }) return "A click step has no target"
        return null
    }

    /**
     * Starts a flow. [onFinished] (optional) is told how it ended, including when it was refused before starting.
     * Used by the Scheduler so it can record the result; everything else about running a flow is unchanged.
     */
    fun run(w: Workflow, manual: Boolean, onFinished: ((RunOutcome) -> Unit)? = null) {
        if (Core.activeWorkflowId.value != null) {   // duplicate-run protection
            Core.log(Engine.AUTOMATION, "'${w.name}' skipped: another flow is running", Severity.WARNING)
            onFinished?.invoke(RunOutcome(false, false, "Another flow is running", busy = true)); return
        }
        validate(w)?.let {
            Core.log(Engine.AUTOMATION, "'${w.name}' not started: $it", Severity.ERROR)
            Core.addRun(RunRecord(System.currentTimeMillis(), w.name, false, it))
            onFinished?.invoke(RunOutcome(false, false, it)); return
        }
        val count = runCounts.getOrDefault(w.id, 0)
        if (!manual && w.maxRuns > 0 && count >= w.maxRuns) { onFinished?.invoke(RunOutcome(false, false, "Run limit reached")); return }
        runCounts[w.id] = count + 1

        CoreObserver.reset()
        Core.activeWorkflowId.value = w.id
        Core.log(Engine.AUTOMATION, "Started '${w.name}'")
        if (w.runsScript) { runScriptFlow(w, null, onFinished); return }
        val interp = FlowInterpreter(
            AndroidDeviceIO(appCtx), RealTiming, CoreObserver, space = savah.assistant.vars.VarRepo.live(w),
            live = { list -> Core.liveRunVars.value = list.filter { it.origin != VarOrigin.SYSTEM }.map { Core.LiveVar(it.name, it.value, it.tainted || it.masked, it.scope != null) } }
        )
        job = scope.launch {
            var ok = false
            var detail = ""
            try {
                withTimeout(w.timeoutMs) {
                    detail = w.graph?.let { interp.run(w, it) } ?: interp.runLegacy(w)
                    ok = true
                }
            } catch (e: TimeoutCancellationException) {
                detail = "Timed out after ${w.timeoutMs / 1000}s"
            } catch (e: CancellationException) {
                detail = "Cancelled"
            } catch (e: FlowStop) {
                detail = e.message ?: "Stopped"; ok = e.success
            } catch (e: Exception) {
                detail = "Error: ${e.message}"
            }
            Core.activeNodeId.value?.let { id -> if (!ok) Core.nodeStates.value = Core.nodeStates.value + (id to NODE_FAILED) }
            Core.activeNodeId.value = null
            if (Core.activeWorkflowId.value == w.id) Core.activeWorkflowId.value = null
            val steps = interp.stepLog.toList()
            interp.clearVars()   // variables live only while a flow runs
            Core.addRun(RunRecord(System.currentTimeMillis(), w.name, ok, detail, w.id, steps))
            Core.log(Engine.AUTOMATION, "'${w.name}': $detail", if (ok) Severity.INFO else Severity.WARNING)
            if (detail != "Cancelled") Haptics.play(appCtx, if (ok) Haptic.SUCCESS else Haptic.ERROR)
            onFinished?.invoke(RunOutcome(true, ok, detail))
        }
    }

    /**
     * Runs a script from the Script tab on the real phone. It goes through the engine like any run, so the emergency stop, the
     * run history and "one flow at a time" all apply. [w] must be the flow with the script switched on. Returns null when it
     * started, or the reason it did not.
     */
    fun runScriptTest(w: Workflow, session: savah.assistant.script.ScriptSession): String? {
        if (Core.activeWorkflowId.value != null) return "Another flow is running"
        validate(w)?.let { return it }
        CoreObserver.reset()
        Core.activeWorkflowId.value = w.id
        Core.log(Engine.AUTOMATION, "Started script of '${w.name}'")
        runScriptFlow(w, session, null)
        return null
    }

    private fun runScriptFlow(w: Workflow, given: savah.assistant.script.ScriptSession?, onFinished: ((RunOutcome) -> Unit)?) {
        val sc = w.script ?: return
        val session = given ?: savah.assistant.script.ScriptSession(w, sc, DebugMode.DEVICE)
        session.liveVars = { list -> Core.liveRunVars.value = list.filter { it.origin != VarOrigin.SYSTEM }.map { Core.LiveVar(it.name, it.value, it.tainted || it.masked, it.scope != null) } }
        val space = savah.assistant.vars.VarRepo.live(w)
        val capMs = if (sc.limits.maxSeconds > 0) sc.limits.maxSeconds * 1000L else w.timeoutMs
        job = scope.launch {
            var ok = false
            var detail = ""
            var steps: List<StepResult> = emptyList()
            session.job = coroutineContext[Job]
            try {
                withTimeout(capMs + 5_000L) {
                    val o = savah.assistant.script.ScriptRunner.run(session, AndroidDeviceIO(appCtx), RealTiming, space, Core.store.selectedApps)
                    ok = o.ok; detail = o.detail; steps = o.steps
                }
            } catch (e: TimeoutCancellationException) {
                detail = "Timed out after ${capMs / 1000}s"
            } catch (e: CancellationException) {
                detail = "Cancelled"
            } catch (e: Exception) {
                detail = "Error: ${e.message}"
            }
            Core.liveRunVars.value = emptyList()
            if (Core.activeWorkflowId.value == w.id) Core.activeWorkflowId.value = null
            Core.addRun(RunRecord(System.currentTimeMillis(), w.name, ok, detail, w.id, steps))
            Core.log(Engine.AUTOMATION, "'${w.name}': $detail", if (ok) Severity.INFO else Severity.WARNING)
            if (detail != "Cancelled") Haptics.play(appCtx, if (ok) Haptic.SUCCESS else Haptic.ERROR)
            onFinished?.invoke(RunOutcome(true, ok, detail))
        }
    }

    /**
     * Starts a Flow Debugger session on the real phone ([DebugMode.DEVICE]) or watching it without touching it ([DebugMode.OBSERVE]).
     * Returns null when it started, or the reason it did not. It takes the engine like any run does, so nothing else runs meanwhile;
     * runs started by a schedule or a trigger never pause (see [DebugSession.config]) and are not affected by breakpoints.
     */
    fun debug(w: Workflow, session: DebugSession): String? {
        if (session.mode == DebugMode.SIMULATE) return "A simulation does not use the engine"
        if (Core.activeWorkflowId.value != null) return "Another flow is running"
        validate(w)?.let { return it }
        if (!DebugHub.begin(session)) return "A debug session is already open"
        CoreObserver.reset()
        Core.activeWorkflowId.value = w.id
        Core.log(Engine.AUTOMATION, "Debugging '${w.name}' (${session.mode.label})")
        val real = AndroidDeviceIO(appCtx)
        val device: DeviceIO = if (session.mode == DebugMode.OBSERVE) ObserveDevice(real) else real
        job = DebugRunner.start(scope, session, device, CoreObserver) { end ->
            Core.activeNodeId.value = null
            if (Core.activeWorkflowId.value == w.id) Core.activeWorkflowId.value = null
            // only a run that really acted on the phone is history; a run the person stopped, or one that only watched, is not
            if (session.mode == DebugMode.DEVICE && !end.cancelled && end.steps.isNotEmpty() && end.kind != FailureKind.ABORTED) {
                Core.addRun(RunRecord(System.currentTimeMillis(), "Debug · ${w.name}", end.ok, end.detail, w.id, end.steps, debug = true))
            }
            Core.log(Engine.AUTOMATION, "Debug '${w.name}': ${end.detail}", if (end.ok) Severity.INFO else Severity.WARNING)
        }
        return null
    }

    fun resetRunCounts() = runCounts.clear()

    const val NODE_OK = FlowInterpreter.OK
    const val NODE_FAILED = FlowInterpreter.FAILED
    const val NODE_SKIPPED = FlowInterpreter.SKIPPED
}
