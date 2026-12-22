package savah.assistant.debug

/** What reading one element can give. */
sealed class ElementRead {
    object Missing : ElementRead()
    /** A password field. Its content is never read. */
    object Secret : ElementRead()
    /** The element exists but carries no text or description. */
    object Empty : ElementRead()
    data class Text(val value: String) : ElementRead()
}

/**
 * Everything a flow does to, or learns from, the phone, in one small interface. The real one wraps the accessibility service
 * (see automation/AndroidDeviceIO.kt); the debugger swaps in a simulated or an observe-only one. Because the interpreter only ever
 * talks to this interface, a simulated run walks exactly the same code as a real one.
 */
interface DeviceIO {
    /** False for a simulated or observe-only device: nothing was tapped, opened or captured. */
    val performsActions: Boolean get() = true

    /** True only for the pretend phone. Looking at it can use up its random choices, so the debugger does not peek at it. */
    val simulated: Boolean get() = false

    /** Whether the accessibility service is connected. Without it nothing on the screen can be seen or tapped. */
    fun connected(): Boolean
    fun activePackage(): String

    /** One attempt to tap the element. The interpreter repeats it until the step's wait runs out. */
    fun click(target: String): Boolean
    fun scroll(target: String, forward: Boolean): Boolean
    fun launch(pkg: String): Boolean
    /** Whether [launch] could work: the app is installed and has a launcher screen. */
    fun canLaunch(pkg: String): Boolean
    fun screenshot()
    suspend fun message(text: String)
    fun back(): Boolean
    fun home(): Boolean

    /** Runs a Savah tool: whether it worked, and its answer. Only the real phone runs anything. */
    suspend fun runTool(call: savah.assistant.tools.ToolCall): Pair<Boolean, String> = false to "Tools cannot run here"

    fun readElement(selector: String): ElementRead
    /** The words found on the screen picture, or null when none could be read. */
    suspend fun readScreenText(): String?

    fun elementExists(label: String): Boolean
    fun elementText(label: String): String?

    /** Labels currently on screen, for the Failure Inspector's "did you mean". Kept in memory only. */
    fun visibleLabels(limit: Int): List<String>
}
