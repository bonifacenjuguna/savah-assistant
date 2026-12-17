package savah.assistant.script

import savah.assistant.core.Workflow
import savah.assistant.debug.DebugMode
import savah.assistant.debug.DeviceIO
import savah.assistant.debug.Scenario
import savah.assistant.debug.Timing
import savah.assistant.debug.VarInfo
import savah.assistant.vars.VarSpace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class ScriptPhase { IDLE, RUNNING, PAUSED, ENDED }

/** Everything the Script tab shows about a run. Held in memory only; nothing here is ever written to storage. */
data class ScriptRunState(
    val phase: ScriptPhase = ScriptPhase.IDLE,
    val logs: List<ScriptLogEntry> = emptyList(),
    val trace: List<ScriptTrace> = emptyList(),
    val vars: List<VarInfo> = emptyList(),
    val pause: PauseInfo? = null,
    val outcome: ScriptOutcome? = null,
    val ops: Long = 0L,
    val actions: Int = 0,
    val elapsedMs: Long = 0L,
    val seq: Int = 0
)

/**
 * One run of a script, as the screen sees it. The run reports into it (it is the run's [ScriptSink]) and the screen reads
 * [state]. Updates are batched, so a script that logs a thousand lines in a blink does not make the screen redraw a thousand times.
 */
class ScriptSession(
    val flow: Workflow,
    val script: FlowScript,
    val mode: DebugMode,
    val scenario: Scenario = Scenario.HAPPY,
    debug: Boolean = false,
    breakpoints: Set<Int> = emptySet(),
    startPaused: Boolean = false
) : ScriptSink {
    private val lock = Any()
    private val logs = ArrayList<ScriptLogEntry>()
    private val trace = ArrayList<ScriptTrace>()
    private var vars: List<VarInfo> = emptyList()
    private var pause: PauseInfo? = null
    private var phase = ScriptPhase.IDLE
    private var outcome: ScriptOutcome? = null
    private var seq = 0
    private var lastPublish = 0L
    private var dirty = false
    @Volatile private var host: ScriptHost? = null

    /** Set by whoever owns the run's coroutine, so abort() can cancel it. */
    @Volatile var job: Job? = null
    /** Told the variables whenever they change, so another screen can show the run live (the Automation Engine uses this). */
    @Volatile var liveVars: ((List<VarInfo>) -> Unit)? = null

    val debugControl: ScriptDebugControl? = if (debug) ScriptDebugControl(breakpoints, startPaused) else null

    private val _state = MutableStateFlow(ScriptRunState())
    val state: StateFlow<ScriptRunState> = _state.asStateFlow()

    init {
        debugControl?.listener = { info ->
            synchronized(lock) { pause = info; phase = if (info != null) ScriptPhase.PAUSED else ScriptPhase.RUNNING }
            publish(true)
        }
    }

    val isDebug: Boolean get() = debugControl != null
    val finished: Boolean get() = _state.value.phase == ScriptPhase.ENDED

    fun setBreakpoints(b: Set<Int>) { debugControl?.breakpoints = b }
    fun command(c: DebugCommand) { debugControl?.send(c) }

    /** Stops the run. A paused run is woken so it can stop. */
    fun abort() {
        host?.cancel()
        debugControl?.send(DebugCommand.ABORT)
        job?.cancel()
    }

    internal fun begin(h: ScriptHost) {
        host = h
        synchronized(lock) { phase = ScriptPhase.RUNNING }
        publish(true)
    }

    internal fun finish(o: ScriptOutcome) {
        synchronized(lock) { outcome = o; phase = ScriptPhase.ENDED; pause = null }
        publish(true)
    }

    private fun publish(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPublish < 60L) return
        val h = host
        synchronized(lock) {
            lastPublish = now; dirty = false; seq++
            _state.value = ScriptRunState(phase, logs.toList(), trace.toList(), vars, pause, outcome, h?.ops ?: 0L, h?.actions ?: 0, h?.elapsedMs() ?: 0L, seq)
        }
    }

    // ---- ScriptSink
    override fun log(e: ScriptLogEntry) { synchronized(lock) { logs += e; dirty = true }; publish(false) }

    override fun trace(t: ScriptTrace) {
        synchronized(lock) { if (trace.size < ScriptCaps.MAX_TRACE) trace += t; dirty = true }
        publish(false)
    }

    override fun vars(list: List<VarInfo>) {
        synchronized(lock) { vars = list; dirty = true }
        liveVars?.invoke(list)
        publish(false)
    }

    override fun flush() { if (dirty) publish(true) }
}

/** The run that is going now, or the one that ended last, so the editor can show a run that something else started (a trigger, a schedule). */
object ScriptHub {
    private val _current = MutableStateFlow<ScriptSession?>(null)
    val current: StateFlow<ScriptSession?> = _current.asStateFlow()
    fun set(s: ScriptSession?) { _current.value = s }
}

object ScriptRunner {
    private const val GRACE_MS = 3_000L

    /**
     * Runs the session's script on its own thread and waits for the end. Cancelling the caller stops the script, and a script
     * that will not stop (a regular expression that never ends is the one thing the operation counter cannot see into) is
     * abandoned after a short grace period, so one bad script can never hold the Automation Engine.
     */
    suspend fun run(
        session: ScriptSession, device: DeviceIO, timing: Timing, space: VarSpace?, supportedApps: Set<String>,
        fixedTime: String? = null, fixedDate: String? = null
    ): ScriptOutcome {
        val host = ScriptHost(
            session.flow, session.script, session.mode, device, timing, space, supportedApps, session,
            fixedTime = fixedTime ?: session.scenario.fixedTime.takeIf { session.mode == DebugMode.SIMULATE },
            fixedDate = fixedDate ?: session.scenario.fixedDate.takeIf { session.mode == DebugMode.SIMULATE },
            debug = session.debugControl
        )
        session.begin(host)
        ScriptHub.set(session)
        val done = CompletableDeferred<ScriptOutcome>()
        val source = session.script.source
        val worker = Thread(null, {
            val o = try { ScriptEngine.execute(source, host) }
            catch (t: Throwable) {
                ScriptOutcome(OutcomeKind.ERROR, false, "Internal error: ${t.javaClass.simpleName}", null, host.ops, host.actions, host.elapsedMs(), host.stepLog.toList())
            }
            done.complete(o)
        }, "savah-script", 1024L * 1024L)
        worker.isDaemon = true
        worker.start()
        try {
            val o = done.await()
            session.finish(o)
            return o
        } catch (e: CancellationException) {
            host.cancel()
            worker.interrupt()
            withContext(NonCancellable) {
                val o = withTimeoutOrNull(GRACE_MS) { done.await() }
                session.finish(o ?: ScriptOutcome(OutcomeKind.CANCELLED, false, "Cancelled. The script did not answer and was left behind.", null, host.ops, host.actions, host.elapsedMs(), host.stepLog.toList()))
            }
            throw e
        }
    }
}
