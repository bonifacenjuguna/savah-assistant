package savah.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import savah.assistant.core.*

/**
 * Accessibility Engine. Only reads events/content from apps the user selected,
 * and only collects the data categories the user allowed.
 */
class SavahAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Core.init(this)
        Core.accessibilityConnected.value = true
        Core.log(Engine.ACCESSIBILITY, "Accessibility service connected")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        Core.accessibilityConnected.value = false
        Core.observing.value = false
        Core.log(Engine.ACCESSIBILITY, "Accessibility service disconnected", Severity.WARNING)
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        savah.assistant.core.LeakWatch.watch(this, "service")   // debug builds only (Step 1.6)
    }

    private val chord = VolumeChord()

    /**
     * The volume-keys emergency stop: pressing both volume keys together stops a running flow. Only while a flow is running and only if the
     * person left this on in Settings; at any other time every key goes straight through untouched, and key presses are never stored.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (!Core.store.stopOnVolumeKeys || Core.activeWorkflowId.value == null) return false
        val both = chord.onKey(code == KeyEvent.KEYCODE_VOLUME_UP, event.action == KeyEvent.ACTION_DOWN, SystemClock.elapsedRealtime())
        if (both) {
            Core.log(Engine.ACCESSIBILITY, "Both volume keys pressed: stopping the flow", Severity.WARNING)
            Core.emit(CoreEvent.EmergencyStop)
            return true
        }
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        val store = Core.store
        if (!store.engineEnabled(Engine.ACCESSIBILITY)) return
        // an app installed a moment ago is turned on like every other; one turned off is already known and stays off
        if (pkg !in store.knownApps && runCatching { packageManager.getApplicationInfo(pkg, 0) }.isSuccess) store.includeNewApps(listOf(pkg))
        if (pkg !in store.selectedApps) return   // strictly limited to supported apps

        // the keyboard, the notification shade and system pop-ups lie on top of an app: they do not count as leaving it
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && Core.foregroundPackage.value != pkg && !isOverlayWindow(pkg)) {
            Core.foregroundPackage.value = pkg
            Core.emit(CoreEvent.AppChanged(pkg))
        }

        val typeName = AccessibilityEvent.eventTypeToString(event.eventType)
        // reading a whole screen costs battery, so only do it when something will use the words
        val observing = Core.observing.value && !Core.observationPaused.value && "OBSERVE" in store.appCapabilities(pkg)
        val watched = Core.workflows.value.any {
            it.enabled && it.targetPackage == pkg && (it.trigger == TriggerType.TEXT_DETECTED || it.trigger == TriggerType.ELEMENT_APPEARS)
        }
        if (!observing && !watched) return

        // Texts used by automation triggers (not stored unless observation is on).
        val live = collectTexts(rootInActiveWindow, pkg)
        Core.emit(CoreEvent.UiEvent(pkg, typeName, live))

        if (observing) {
            val cats = store.categories
            val texts = if (DataCategory.TEXT in cats || DataCategory.DESCRIPTIONS in cats) live else emptyList()
            Core.addObservation(
                Observation(
                    time = if (DataCategory.TIMESTAMPS in cats) System.currentTimeMillis() else 0L,
                    packageName = pkg,
                    eventType = if (DataCategory.ROLES in cats) typeName else "EVENT",
                    texts = texts.take(40)
                )
            )
        }
    }

    // ------------------------------------------------------------------ helpers

    private val keyboards: Set<String> by lazy {
        runCatching {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).inputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun isOverlayWindow(pkg: String) = pkg == "com.android.systemui" || pkg == "android" || pkg in keyboards

    private fun collectTexts(root: AccessibilityNodeInfo?, pkg: String): List<String> {
        root ?: return emptyList()
        if (root.packageName?.toString() != pkg) return emptyList()
        val out = LinkedHashSet<String>()
        val cats = Core.store.categories
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            n ?: return
            if (depth > 40 || out.size > 120) return
            if (!n.isVisibleToUser) return
            if (n.isPassword) return   // never read password fields
            if (DataCategory.TEXT in cats) n.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it.take(200)) }
            if (DataCategory.DESCRIPTIONS in cats) n.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it.take(200)) }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out.toList()
    }

    fun snapshotTree(): List<UiNode> {
        val root = rootInActiveWindow ?: return emptyList()
        val pkg = root.packageName?.toString() ?: return emptyList()
        if (pkg == packageName) return emptyList()
        if (pkg !in Core.store.selectedApps) return emptyList()   // inspector respects the selected-app scope
        val out = ArrayList<UiNode>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            n ?: return
            if (depth > 30 || out.size > 400) return
            val r = Rect(); n.getBoundsInScreen(r)
            out.add(
                UiNode(
                    depth, n.className?.toString()?.substringAfterLast('.') ?: "?",
                    if (n.isPassword) "••••" else n.text?.toString()?.take(80),
                    if (n.isPassword) null else n.contentDescription?.toString()?.take(80),
                    n.viewIdResourceName, n.isClickable, n.isScrollable, r.flattenToString(), n.isVisibleToUser,
                    if (n.isCheckable) n.isChecked else null
                )
            )
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out
    }

    fun findNode(selector: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() !in Core.store.selectedApps) return null
        if (selector.isBlank()) return null
        root.findAccessibilityNodeInfosByViewId(selector).firstOrNull()?.let { return it }
        root.findAccessibilityNodeInfosByText(selector).firstOrNull { it.text?.toString() == selector || it.contentDescription?.toString() == selector }?.let { return it }
        return root.findAccessibilityNodeInfosByText(selector).firstOrNull()
    }

    fun clickNode(selector: String): Boolean {
        val found = findNode(selector) ?: return false
        var n: AccessibilityNodeInfo? = found
        while (n != null && !n.isClickable) n = n.parent
        if (n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        // Words that are not pressable themselves (for example the name under a theme picture): press the
        // round button or box that belongs to them, or else touch the words, as a finger would.
        val choice = choiceFor(found)
        if (choice != null && choice.isClickable && choice.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        return touch(choice ?: found)
    }

    /** The radio button or checkbox directly above or below (or beside) the words, at most three levels up. */
    private fun choiceFor(label: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        fun choices(n: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
            (if (n.isCheckable && n.isVisibleToUser) listOf(n) else emptyList()) + (0 until n.childCount).flatMap { i -> n.getChild(i)?.let(::choices).orEmpty() }
        val at = Rect().also { label.getBoundsInScreen(it) }
        var top: AccessibilityNodeInfo? = label
        var level = 0
        while (top != null && level <= 3) {
            val best = choices(top).mapNotNull { c ->
                val r = Rect().also { c.getBoundsInScreen(it) }
                savah.assistant.screen.ScreenMatch.columnGap(at.left, at.top, at.right, at.bottom, r.left, r.top, r.right, r.bottom)?.let { c to it }
            }.minByOrNull { it.second }
            if (best != null) return best.first
            top = top.parent
            level++
        }
        return null
    }

    /** One short touch in the middle of the element. The caller checks that the screen then changed. */
    private fun touch(n: AccessibilityNodeInfo): Boolean {
        val r = Rect().also { n.getBoundsInScreen(it) }
        if (!n.isVisibleToUser || r.isEmpty || r.centerX() < 0 || r.centerY() < 0) return false
        val path = android.graphics.Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 60)
        return dispatchGesture(android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    /** Clicks the switch in the same row as [selector]: the nearest one, at most three levels up. */
    fun clickSwitch(selector: String): Boolean {
        fun switches(n: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
            (if (n.isCheckable) listOf(n) else emptyList()) + (0 until n.childCount).flatMap { i -> n.getChild(i)?.let(::switches).orEmpty() }
        val label = findNode(selector) ?: return false
        val at = Rect().also { label.getBoundsInScreen(it) }
        var top: AccessibilityNodeInfo? = label
        var level = 0
        while (top != null && level <= 3) {
            val found = switches(top)
            if (found.isNotEmpty()) {
                var n: AccessibilityNodeInfo? = found.singleOrNull() ?: return false
                val r = Rect().also { n?.getBoundsInScreen(it) }
                if (!savah.assistant.screen.ScreenMatch.sameLine(at.top, at.bottom, r.top, r.bottom)) return false
                while (n != null && !n.isClickable) n = n.parent
                return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
            }
            top = top.parent
            level++
        }
        return false
    }

    fun scrollNode(selector: String, forward: Boolean): Boolean {
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (selector.isNotBlank()) {
            var n: AccessibilityNodeInfo? = findNode(selector)
            while (n != null && !n.isScrollable) n = n.parent
            return n?.performAction(action) ?: false
        }
        // No target: the list is somewhere inside the window, so search downwards and try the biggest first.
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { queue.add(it) }
        val found = mutableListOf<Pair<Long, AccessibilityNodeInfo>>()
        var seen = 0
        while (queue.isNotEmpty() && seen++ < 1500) {
            val n = queue.removeFirst()
            if (n.isScrollable && n.isVisibleToUser) {
                val r = android.graphics.Rect().also { n.getBoundsInScreen(it) }
                found.add(r.width().toLong() * r.height() to n)
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return found.sortedByDescending { it.first }.any { it.second.performAction(action) }
    }

    /** Types into the field named by [selector], or into the focused one when it is blank. Password fields are never touched. */
    fun typeText(selector: String, text: String): savah.assistant.screen.TypeOutcome {
        val root = rootInActiveWindow ?: return savah.assistant.screen.TypeOutcome.NO_FIELD
        if (root.packageName?.toString() !in Core.store.selectedApps) return savah.assistant.screen.TypeOutcome.NO_FIELD
        val node = (if (selector.isBlank()) root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) else findNode(selector))
            ?: return savah.assistant.screen.TypeOutcome.NO_FIELD
        if (node.isPassword) return savah.assistant.screen.TypeOutcome.PASSWORD
        if (!node.isEditable) return savah.assistant.screen.TypeOutcome.NO_FIELD
        val args = android.os.Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) savah.assistant.screen.TypeOutcome.TYPED
        else savah.assistant.screen.TypeOutcome.REFUSED
    }

    fun activePackage(): String = rootInActiveWindow?.packageName?.toString() ?: ""

    companion object {
        @Volatile var instance: SavahAccessibilityService? = null
    }
}
