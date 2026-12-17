package savah.assistant.debug

import kotlinx.coroutines.delay
import kotlinx.coroutines.yield

/**
 * Time, as the interpreter sees it. A real run uses the phone's clock and really waits. A simulated run uses [VirtualTiming]:
 * a wait of 30 seconds finishes instantly but still counts, so "would this step have timed out?" is answered truthfully.
 */
interface Timing {
    fun now(): Long
    suspend fun sleep(ms: Long)
}

object RealTiming : Timing {
    override fun now(): Long = System.currentTimeMillis()
    override suspend fun sleep(ms: Long) { delay(ms) }
}

class VirtualTiming(start: Long = 0L) : Timing {
    @Volatile private var t = start
    override fun now(): Long = t
    override suspend fun sleep(ms: Long) { if (ms > 0) t += ms; yield() }
}

/**
 * The time budget of a debug run. It does not count the time the run spent paused: a flow with a 60 second limit that sits at a breakpoint
 * for ten minutes has still used only the seconds it actually ran. (A normal run keeps using the engine's plain timeout.)
 */
class Deadline(private val timing: Timing, val limitMs: Long) {
    private val start = timing.now()
    private var pausedTotal = 0L
    private var pausedAt = -1L

    @Synchronized fun pause() { if (pausedAt < 0) pausedAt = timing.now() }
    @Synchronized fun resume() { if (pausedAt >= 0) { pausedTotal += timing.now() - pausedAt; pausedAt = -1L } }

    /** Milliseconds the run has been running, paused time left out. */
    @Synchronized fun elapsed(): Long = (if (pausedAt >= 0) pausedAt else timing.now()) - start - pausedTotal
    fun exceeded(): Boolean = elapsed() > limitMs
}
