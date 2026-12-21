package savah.assistant.screen

import kotlinx.coroutines.delay
import savah.assistant.accessibility.SavahAccessibilityService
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

/** The phone behind `read_screen`. Tests use a pretend one. */
interface ScreenReader {
    fun read(): ScreenRead
    suspend fun pause(ms: Long) { delay(ms) }
    /** Shows the tree in Developer > Console. */
    fun show(text: String) {}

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

    override fun show(text: String) = AppLog.i("Screen", text)
}
