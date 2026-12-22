package savah.assistant.debug

import savah.assistant.core.ActionType

/** One thing on the pretend screen. It can appear late and disappear again, so slow and changing screens can be tried. */
data class SimElement(
    val label: String,
    val text: String = label,
    val appearsAfterMs: Long = 0L,
    val goneAfterMs: Long = Long.MAX_VALUE,
    /** A password field: reading it is refused, like on the real phone. */
    val secret: Boolean = false
)

/** The default for any element the flow asks about that is not listed. */
enum class SimPreset(val label: String, val blurb: String) {
    ALL_PRESENT("Everything is there", "Every element exists straight away. The happy path."),
    NOTHING_PRESENT("Nothing is there", "No element exists. Shows how each step copes with a screen that is not what you expect."),
    SLOW_UI("Slow screen", "Every element appears only after a delay. Shows whether the waits and the flow timeout are long enough."),
    FLAKY("Flaky screen", "Each look at the screen fails some of the time (decided by a fixed seed, so a run can be repeated).")
}

/**
 * The pretend phone for Simulation Mode. The flow can ask any question; the scenario decides the answer. Listed [elements] are
 * looked at first; anything not listed follows [preset].
 */
data class Scenario(
    val name: String = "Everything is there",
    val preset: SimPreset = SimPreset.ALL_PRESENT,
    val elements: List<SimElement> = emptyList(),
    /** The app in front. Blank means the flow's own target app. */
    val activePackage: String = "",
    val accessibilityConnected: Boolean = true,
    val launchSucceeds: Boolean = true,
    /** Actions of these kinds fail whatever is on screen (for example "the click never lands"). */
    val failActions: Set<ActionType> = emptySet(),
    val slowMs: Long = 3_000L,
    /** For FLAKY: the chance (0 to 1) that one look at the screen fails. */
    val failureRate: Double = 0.3,
    val seed: Long = 1L,
    /** The words "read the screen" finds. Null means none could be read. */
    val ocrText: String? = "Sample screen text",
    /** Freezes {time} and {date}, so time-dependent flows can be tried at any hour. Null uses the real clock. */
    val fixedTime: String? = null,
    val fixedDate: String? = null
) {
    companion object {
        val HAPPY = Scenario()
        val EMPTY = Scenario("Nothing is there", SimPreset.NOTHING_PRESENT)
        val SLOW = Scenario("Slow screen", SimPreset.SLOW_UI)
        val FLAKY = Scenario("Flaky screen", SimPreset.FLAKY)
        val OFFLINE = Scenario("Accessibility disconnected", accessibilityConnected = false)
        val WRONG_APP = Scenario("Another app in front", activePackage = "com.example.other")
        val ALL = listOf(HAPPY, EMPTY, SLOW, FLAKY, OFFLINE, WRONG_APP)
    }
}

/** Answers the flow's questions from a [Scenario], using virtual time so waiting costs nothing. */
class SimulatedDevice(private val sc: Scenario, private val timing: Timing, private val targetPackage: String) : DeviceIO {
    override suspend fun runTool(call: savah.assistant.tools.ToolCall): Pair<Boolean, String> = true to "(not run: pretend)"
    override val performsActions: Boolean get() = false
    override val simulated: Boolean get() = true
    private val t0 = timing.now()
    private val rng = java.util.Random(sc.seed)
    private fun elapsed() = timing.now() - t0

    private fun listed(label: String): SimElement? = sc.elements.firstOrNull { it.label == label || it.text == label }

    private fun present(label: String): Boolean {
        listed(label)?.let { e -> return elapsed() >= e.appearsAfterMs && elapsed() < e.goneAfterMs }
        return when (sc.preset) {
            SimPreset.ALL_PRESENT -> true
            SimPreset.NOTHING_PRESENT -> false
            SimPreset.SLOW_UI -> elapsed() >= sc.slowMs
            SimPreset.FLAKY -> rng.nextDouble() >= sc.failureRate
        }
    }

    private fun fails(a: ActionType) = a in sc.failActions

    override fun connected() = sc.accessibilityConnected
    override fun activePackage() = if (!sc.accessibilityConnected) "" else sc.activePackage.ifBlank { targetPackage }

    override fun click(target: String) = sc.accessibilityConnected && !fails(ActionType.CLICK) && present(target)
    override fun scroll(target: String, forward: Boolean) =
        sc.accessibilityConnected && !fails(if (forward) ActionType.SCROLL_FORWARD else ActionType.SCROLL_BACKWARD) && (target.isBlank() || present(target))
    override fun launch(pkg: String) = sc.launchSucceeds && !fails(ActionType.LAUNCH_APP)
    override fun canLaunch(pkg: String) = sc.launchSucceeds
    override fun screenshot() {}
    override suspend fun message(text: String) {}
    override fun back() = sc.accessibilityConnected && !fails(ActionType.BACK)
    override fun home() = sc.accessibilityConnected && !fails(ActionType.HOME)

    override fun readElement(selector: String): ElementRead {
        if (!sc.accessibilityConnected) return ElementRead.Missing
        val e = listed(selector)
        if (e != null && e.secret) return if (present(selector)) ElementRead.Secret else ElementRead.Missing
        if (!present(selector)) return ElementRead.Missing
        val v = e?.text ?: selector
        return if (v.isEmpty()) ElementRead.Empty else ElementRead.Text(v)
    }

    override suspend fun readScreenText(): String? = if (sc.accessibilityConnected) sc.ocrText?.takeIf { it.isNotBlank() } else null

    override fun elementExists(label: String) = sc.accessibilityConnected && present(label)
    override fun elementText(label: String): String? = if (!sc.accessibilityConnected || !present(label)) null else (listed(label)?.text ?: label)

    override fun visibleLabels(limit: Int): List<String> =
        sc.elements.filter { elapsed() >= it.appearsAfterMs && elapsed() < it.goneAfterMs && !it.secret }.map { it.label }.take(limit)
}

/**
 * Observe mode: looks at the real screen, touches nothing. A "click" reports whether the element is there to be clicked, so you can see
 * what a step would find without it doing anything.
 */
class ObserveDevice(private val real: DeviceIO) : DeviceIO {
    override suspend fun runTool(call: savah.assistant.tools.ToolCall): Pair<Boolean, String> = true to "(not run: pretend)"
    override val performsActions: Boolean get() = false
    override fun connected() = real.connected()
    override fun activePackage() = real.activePackage()
    override fun click(target: String) = real.connected() && real.elementExists(target)
    override fun scroll(target: String, forward: Boolean) = real.connected() && (target.isBlank() || real.elementExists(target))
    override fun launch(pkg: String) = real.canLaunch(pkg)
    override fun canLaunch(pkg: String) = real.canLaunch(pkg)
    override fun screenshot() {}
    override suspend fun message(text: String) {}
    override fun back() = real.connected()
    override fun home() = real.connected()
    override fun readElement(selector: String) = real.readElement(selector)
    override suspend fun readScreenText() = real.readScreenText()
    override fun elementExists(label: String) = real.elementExists(label)
    override fun elementText(label: String) = real.elementText(label)
    override fun visibleLabels(limit: Int) = real.visibleLabels(limit)
}
