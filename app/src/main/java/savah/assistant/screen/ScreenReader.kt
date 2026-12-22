package savah.assistant.screen

import android.accessibilityservice.AccessibilityService

import kotlinx.coroutines.delay
import savah.assistant.accessibility.SavahAccessibilityService
import savah.assistant.automation.OcrReader
import savah.assistant.core.AppLog
import savah.assistant.core.Core
import savah.assistant.core.Engine
import savah.assistant.core.UiNode

/** What came back from looking at the screen. */
sealed class ScreenRead {
    object ServiceOff : ScreenRead()
    object EngineOff : ScreenRead()
    object NoWindow : ScreenRead()
    object OwnApp : ScreenRead()
    data class NotSupported(val packageName: String) : ScreenRead()
    data class Ok(val packageName: String, val nodes: List<UiNode>) : ScreenRead()
}

enum class TypeOutcome { TYPED, NO_FIELD, PASSWORD, REFUSED }

/** The phone behind `read_screen` and the screen tools. Tests use a pretend one. */
interface ScreenReader {
    fun read(): ScreenRead
    suspend fun pause(ms: Long) { delay(ms) }
    /** The words recognised in a picture of the screen, or null when no picture could be read. */
    suspend fun ocr(): String? = null
    /** Shows the tree in Developer > Console. */
    fun show(text: String) {}

    // Step 4.1: the actions. They are the same calls the flow engine uses, so there is one way to tap and scroll.
    fun tap(selector: String): Boolean = false
    /** Presses the switch beside the element, not the words (those may open a page instead). */
    fun flip(selector: String): Boolean = tap(selector)
    fun scroll(selector: String, forward: Boolean): Boolean = false
    fun type(selector: String, text: String): TypeOutcome = TypeOutcome.NO_FIELD
    /** back, home, recents, notifications or quick_settings. */
    fun key(name: String): Boolean = false

    companion object {
        val Unavailable: ScreenReader = object : ScreenReader {
            override fun read(): ScreenRead = ScreenRead.ServiceOff
        }
    }
}

/** Reads through Savah's Accessibility Service, only for apps in Supported Apps. */
class AndroidScreenReader(private val ownPackage: String) : ScreenReader {
    override fun read(): ScreenRead {
        val service = SavahAccessibilityService.instance ?: return ScreenRead.ServiceOff
        if (!Core.store.engineEnabled(Engine.ACCESSIBILITY)) return ScreenRead.EngineOff
        val pkg = service.activePackage()
        return when {
            pkg.isEmpty() -> ScreenRead.NoWindow
            pkg == ownPackage -> ScreenRead.OwnApp
            pkg !in Core.store.selectedApps -> ScreenRead.NotSupported(pkg)
            else -> ScreenRead.Ok(pkg, service.snapshotTree())
        }
    }

    override suspend fun ocr(): String? {
        val service = SavahAccessibilityService.instance ?: return null
        return OcrReader.read(service, service.activePackage(), 2000)
    }

    override fun show(text: String) = AppLog.i("Screen", text)

    override fun tap(selector: String) = SavahAccessibilityService.instance?.clickNode(selector) == true
    override fun flip(selector: String) = SavahAccessibilityService.instance?.clickSwitch(selector) == true
    override fun scroll(selector: String, forward: Boolean) = SavahAccessibilityService.instance?.scrollNode(selector, forward) == true
    override fun type(selector: String, text: String) = SavahAccessibilityService.instance?.typeText(selector, text) ?: TypeOutcome.NO_FIELD
    override fun key(name: String): Boolean {
        val action = when (name) {
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            else -> return false
        }
        return SavahAccessibilityService.instance?.performGlobalAction(action) == true
    }
}
