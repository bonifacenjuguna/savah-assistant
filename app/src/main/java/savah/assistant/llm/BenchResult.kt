package savah.assistant.llm

import java.util.Locale

/** One benchmark run of a local model. Plain Kotlin, so the maths is unit tested. */
data class BenchResult(
    val model: String,
    val loadMs: Long,
    val firstTokenMs: Long,
    val totalMs: Long,
    /** Pieces of the answer as they arrived. Close to the token count, not exact. */
    val pieces: Int,
    val ramBeforeMb: Long,
    val ramAfterMb: Long,
    val backend: String = "CPU",
    val at: Long = 0,
) {
    /** Speed after the first piece; 0 when there is too little to measure. */
    val perSecond: Double
        get() = if (pieces > 1 && totalMs > firstTokenMs) (pieces - 1) * 1000.0 / (totalMs - firstTokenMs) else 0.0

    /** Too few pieces to trust the speed. */
    val short: Boolean get() = pieces < 16

    val ramUsedMb: Long get() = (ramAfterMb - ramBeforeMb).coerceAtLeast(0)

    val verdict: String
        get() = when {
            perSecond >= 8 && firstTokenMs <= 3000 -> "Good"
            perSecond >= 3 -> "Usable"
            else -> "Too slow"
        }

    fun line(): String = String.format(
        Locale.US, "%s on %s: load %.1f s, first word %.1f s, %.1f per second, +%d MB (%s)",
        model, backend, loadMs / 1000.0, firstTokenMs / 1000.0, perSecond, ramUsedMb, verdict,
    )
}
