package savah.assistant.templates

import savah.assistant.core.*

/**
 * The starter library that ships inside Savah. Every template here is ordinary flow data (the same thing the editor saves),
 * with `[[blanks]]` the person fills in. Nothing is downloaded and nothing runs until the person adds a template and switches the flow on.
 * TemplateLibraryTest checks that every template here is complete, that its blanks are declared and that the finished flow has no blocking problems.
 */
object BuiltInTemplates {

    private class Chain {
        val nodes = ArrayList<FlowNode>()
        val edges = ArrayList<FlowEdge>()
        var tails: List<Pair<String, Int>> = emptyList()
        var trigger = TriggerType.MANUAL
        var triggerValue = ""

        fun start(t: TriggerType, v: String = "") {
            trigger = t; triggerValue = v
            val n = FlowNode(FlowGraph.newId(), NodeKind.TRIGGER, 0f, 0f, t, v)
            nodes += n; tails = listOf(n.id to 0)
        }
        private fun attach(n: FlowNode) { nodes += n; tails.forEach { edges += FlowEdge(it.first, it.second, n.id) } }
        fun act(a: ActionType, target: String = "", wait: Long = 5000, onFail: FailureMode = FailureMode.STOP) {
            val n = FlowNode(FlowGraph.newId(), NodeKind.ACTION, 0f, 0f, step = Step(a, target, null, onFail, wait))
            attach(n); tails = if (n.ports == 0) emptyList() else listOf(n.id to 0)
        }
        fun cond(c: Condition, yes: Chain.() -> Unit, no: (Chain.() -> Unit)? = null) {
            val n = FlowNode(FlowGraph.newId(), NodeKind.CONDITION, 0f, 0f, condition = c)
            attach(n)
            tails = listOf(n.id to 0); yes()
            val yesTails = tails
            tails = listOf(n.id to 1)
            if (no != null) no()
            tails = yesTails + tails
        }
        fun graph() = FlowGraph(nodes = nodes.toList(), edges = edges.toList()).autoLayout()
    }

    private fun flow(
        name: String, desc: String, pkg: String = "", timeout: Long = 30_000, maxRuns: Int = 1, build: Chain.() -> Unit
    ): Workflow {
        val c = Chain().apply(build)
        return Workflow(
            id = "template", name = name, description = desc, targetPackage = pkg,
            trigger = c.trigger, triggerValue = c.triggerValue, graph = c.graph(),
            timeoutMs = timeout, maxRuns = maxRuns, fallbackStop = false
        )
    }

    private val appSlot = TemplateSlot("app", "App", SlotKind.APP, "The app this flow works with")
    private fun labelSlot(key: String, label: String, default: String, hint: String = "The words on the button, exactly as the app shows them") =
        TemplateSlot(key, label, SlotKind.TEXT, hint, default)

    private fun t(
        id: String, name: String, tagline: String, description: String, cat: TemplateCategory, flow: Workflow,
        slots: List<TemplateSlot> = emptyList(), tags: List<String> = emptyList(), diff: Difficulty = Difficulty.EASY, featured: Boolean = false
    ) = FlowTemplate("builtin.$id", name, tagline, description, cat, flow, slots, tags, diff, TemplateSource.BUILT_IN, "Savah", 1, featured)

    val all: List<FlowTemplate> = listOf(
        // ------------------------------------------------------------ Starter
        t("click-label", "Tap a button when it shows", "Waits for a button, then taps it",
            "Waits up to ten seconds for a button with the words you choose, then taps it once. A good first flow: one trigger, one step.",
            TemplateCategory.STARTER,
            flow("Tap a button when it shows", "Waits for a label, then taps it.", "[[app]]") {
                start(TriggerType.MANUAL); act(ActionType.CLICK, "[[label]]", wait = 10_000)
            },
            listOf(appSlot, labelSlot("label", "Button text", "OK")), listOf("tap", "basic"), featured = true),

        t("notify-me", "Show me a message", "The smallest flow there is",
            "Shows a message when you run it. Use it to see how Run, the status pill and run history work before you build anything real.",
            TemplateCategory.STARTER,
            flow("Show me a message", "Shows a message.", timeout = 10_000) {
                start(TriggerType.MANUAL); act(ActionType.NOTIFY, "[[message]]")
            },
            listOf(labelSlot("message", "Message", "It works", "Up to a short sentence")), listOf("basic", "safe")),

        // ------------------------------------------------------------ Apps and screen
        t("dismiss-dialog", "Dismiss a pop-up if it shows", "Taps \"Not now\" only when it is there",
            "Checks the screen. If the words you choose are showing it taps them, and if they are not it simply finishes. Nothing fails when there is no pop-up.",
            TemplateCategory.SCREEN,
            flow("Dismiss a pop-up if it shows", "Taps a label only if it is on screen.", "[[app]]") {
                start(TriggerType.MANUAL)
                cond(Condition(ConditionType.ELEMENT_EXISTS, "[[label]]"), yes = { act(ActionType.CLICK, "[[label]]") })
            },
            listOf(appSlot, labelSlot("label", "Button text", "Not now")), listOf("popup", "condition"), featured = true),

        t("dismiss-on-open", "Clear the pop-up whenever an app opens", "Runs by itself each time the app comes to the front",
            "Every time the chosen app comes to the front, this looks for the pop-up button and taps it. It stops after a few automatic runs per session so it can never go on and on.",
            TemplateCategory.SCREEN,
            flow("Clear the pop-up when the app opens", "Taps a label when the app opens, if it is there.", "[[app]]", maxRuns = 3) {
                start(TriggerType.APP_OPENED)
                act(ActionType.WAIT, "1500")
                cond(Condition(ConditionType.ELEMENT_EXISTS, "[[label]]"), yes = { act(ActionType.CLICK, "[[label]]") })
            },
            listOf(appSlot, labelSlot("label", "Button text", "Skip")), listOf("popup", "automatic"), Difficulty.MEDIUM),

        t("tap-when-appears", "Tap when something appears", "Waits for a word on screen, then taps it",
            "Starts by itself the moment the words you choose appear in the app, and taps them. Limited to a few runs per session.",
            TemplateCategory.SCREEN,
            flow("Tap when it appears", "Taps a label as soon as it appears.", "[[app]]", maxRuns = 3) {
                start(TriggerType.ELEMENT_APPEARS, "[[label]]"); act(ActionType.CLICK, "[[label]]")
            },
            listOf(appSlot, labelSlot("label", "Button text", "Accept")), listOf("automatic", "tap"), Difficulty.MEDIUM),

        t("two-step-tap", "Two taps in a row", "Tap one thing, wait, tap the next",
            "For screens where one button opens another. Taps the first button, waits a moment for the screen to change, then taps the second.",
            TemplateCategory.SCREEN,
            flow("Two taps in a row", "Taps one button, then another.", "[[app]]") {
                start(TriggerType.MANUAL)
                act(ActionType.CLICK, "[[first]]", wait = 8_000)
                act(ActionType.WAIT, "[[pause]]")
                act(ActionType.CLICK, "[[second]]", wait = 8_000)
            },
            listOf(appSlot, labelSlot("first", "First button", "Menu"), labelSlot("second", "Second button", "Settings"),
                TemplateSlot("pause", "Pause between (ms)", SlotKind.NUMBER, "1000 is one second", "1000")),
            listOf("tap", "steps")),

        t("check-number", "Warn me about a number on screen", "Reads a value and compares it with a limit",
            "Reads the text of one element into a variable, then checks whether it is above your limit and shows a message either way. Shows how variables and conditions work together.",
            TemplateCategory.SCREEN,
            flow("Warn me about a number", "Reads a value and compares it with a limit.", "[[app]]") {
                start(TriggerType.MANUAL)
                act(ActionType.READ_TEXT, "value=[[element]]")
                cond(Condition(ConditionType.VAR_GREATER, "value=[[limit]]"),
                    yes = { act(ActionType.NOTIFY, "Above the limit") },
                    no = { act(ActionType.NOTIFY, "Within the limit") })
            },
            listOf(appSlot, labelSlot("element", "Where the number is", "Battery", "The label or id of the element that shows the number"),
                TemplateSlot("limit", "Limit", SlotKind.NUMBER, "A whole number", "80")),
            listOf("variables", "condition"), Difficulty.ADVANCED),

        // ------------------------------------------------------------ Capture
        t("launch-shot", "Open an app and take a screenshot", "Launch, wait, capture",
            "Opens the app you choose, waits two and a half seconds for it to settle, then takes a screenshot into your Library.",
            TemplateCategory.CAPTURE,
            flow("Open an app and screenshot", "Opens an app and takes a screenshot.") {
                start(TriggerType.MANUAL); act(ActionType.LAUNCH_APP, "[[app]]"); act(ActionType.WAIT, "2500"); act(ActionType.SCREENSHOT)
            },
            listOf(appSlot), listOf("screenshot"), featured = true),

        t("long-page", "Capture a long page in three shots", "Screenshot, scroll, screenshot, scroll, screenshot",
            "Opens the app, takes a screenshot, scrolls down and repeats twice. You end up with three overlapping pictures of a page that does not fit on one screen.",
            TemplateCategory.CAPTURE,
            flow("Capture a long page", "Three screenshots with scrolling between them.", "[[app]]", timeout = 60_000) {
                start(TriggerType.MANUAL)
                act(ActionType.LAUNCH_APP, "[[app]]"); act(ActionType.WAIT, "2000"); act(ActionType.SCREENSHOT)
                act(ActionType.SCROLL_FORWARD); act(ActionType.WAIT, "800"); act(ActionType.SCREENSHOT)
                act(ActionType.SCROLL_FORWARD); act(ActionType.WAIT, "800"); act(ActionType.SCREENSHOT)
            },
            listOf(appSlot), listOf("screenshot", "scroll"), Difficulty.MEDIUM, featured = true),

        // ------------------------------------------------------------ Charging and battery
        t("charge-note", "Remind me when charging starts", "A message the moment you plug in",
            "Shows your own message when the charger is connected. Works without the Accessibility Engine, because the phone itself says when it is charging.",
            TemplateCategory.POWER,
            flow("Charging reminder", "Shows a message when charging starts.", timeout = 10_000, maxRuns = 0) {
                start(TriggerType.CHARGING_STARTED); act(ActionType.NOTIFY, "[[message]]")
            },
            listOf(labelSlot("message", "Message", "Charging. Unplug at 80% to look after the battery.", "Shown every time you plug in")), listOf("charger", "safe")),

        t("charge-open", "Open an app when charging starts", "Plug in, your app opens",
            "Opens the app you choose each time the charger is connected. Handy for a desk clock, a dashboard or a music app.",
            TemplateCategory.POWER,
            flow("Open an app on charge", "Opens an app when charging starts.", timeout = 15_000, maxRuns = 0) {
                start(TriggerType.CHARGING_STARTED); act(ActionType.LAUNCH_APP, "[[app]]")
            },
            listOf(appSlot), listOf("charger", "launch")),

        t("unplug-note", "Don't forget your charger", "A message when you unplug",
            "Shows a message when the charger is disconnected, so the cable does not get left behind.",
            TemplateCategory.POWER,
            flow("Charger reminder", "Shows a message when the charger is unplugged.", timeout = 10_000, maxRuns = 0) {
                start(TriggerType.CHARGING_STOPPED); act(ActionType.NOTIFY, "[[message]]")
            },
            listOf(labelSlot("message", "Message", "Unplugged. Take the charger with you.")), listOf("charger", "safe")),

        // ------------------------------------------------------------ Wi-Fi and Bluetooth
        t("wifi-open", "Open an app when Wi-Fi connects", "Home Wi-Fi in, your app opens",
            "Opens the app you choose whenever the phone joins a Wi-Fi network.",
            TemplateCategory.CONNECT,
            flow("Open an app on Wi-Fi", "Opens an app when Wi-Fi connects.", timeout = 15_000, maxRuns = 0) {
                start(TriggerType.WIFI_CONNECTED); act(ActionType.LAUNCH_APP, "[[app]]")
            },
            listOf(appSlot), listOf("wifi", "launch")),

        t("wifi-lost", "Tell me when Wi-Fi drops", "A message when Wi-Fi disconnects",
            "Shows a message the moment Wi-Fi disconnects, so a download or a call does not quietly move to mobile data.",
            TemplateCategory.CONNECT,
            flow("Wi-Fi dropped", "Shows a message when Wi-Fi disconnects.", timeout = 10_000, maxRuns = 0) {
                start(TriggerType.WIFI_DISCONNECTED); act(ActionType.NOTIFY, "[[message]]")
            },
            listOf(labelSlot("message", "Message", "Wi-Fi disconnected. Now on mobile data.")), listOf("wifi", "safe")),

        t("bt-open", "Open an app when Bluetooth connects", "Car or headphones in, music app opens",
            "Opens the app you choose whenever any Bluetooth device connects. Pair it with your music or navigation app.",
            TemplateCategory.CONNECT,
            flow("Open an app on Bluetooth", "Opens an app when a Bluetooth device connects.", timeout = 15_000, maxRuns = 0) {
                start(TriggerType.BLUETOOTH_CONNECTED); act(ActionType.LAUNCH_APP, "[[app]]")
            },
            listOf(appSlot), listOf("bluetooth", "launch")),

        // ------------------------------------------------------------ Places (the place itself is chosen in the editor)
        t("arrive-open", "Open an app when I arrive", "Pick a place on the map, pick an app",
            "Opens the app you choose when you arrive at a place. You pick the place on the map in the next step, because it needs a look at the map. Needs location permission.",
            TemplateCategory.PLACES,
            flow("Open an app on arrival", "Opens an app when I arrive.", timeout = 15_000) {
                start(TriggerType.LOCATION_ARRIVE); act(ActionType.LAUNCH_APP, "[[app]]")
            },
            listOf(appSlot), listOf("place", "launch"), Difficulty.MEDIUM),

        t("leave-note", "Remind me when I leave", "Keys, wallet, phone. A message as you step out",
            "Shows your message when you leave a place. You pick the place on the map in the next step. Needs location permission.",
            TemplateCategory.PLACES,
            flow("Leaving reminder", "Shows a message when I leave a place.", timeout = 10_000) {
                start(TriggerType.LOCATION_LEAVE); act(ActionType.NOTIFY, "[[message]]")
            },
            listOf(labelSlot("message", "Message", "Keys, wallet, phone.")), listOf("place", "safe"), Difficulty.MEDIUM),

        // ------------------------------------------------------------ Routines
        t("quick-visit", "Visit an app and come back", "Open, look, go Home",
            "Opens an app, gives it three seconds, takes a screenshot and returns Home. A tidy way to check something at a glance.",
            TemplateCategory.ROUTINE,
            flow("Visit an app", "Opens an app, takes a screenshot and goes Home.", "[[app]]") {
                start(TriggerType.MANUAL)
                act(ActionType.LAUNCH_APP, "[[app]]"); act(ActionType.WAIT, "3000"); act(ActionType.SCREENSHOT); act(ActionType.HOME)
            },
            listOf(appSlot), listOf("routine", "screenshot"), Difficulty.MEDIUM)
    )

    fun byId(id: String): FlowTemplate? = all.firstOrNull { it.id == id }
}
