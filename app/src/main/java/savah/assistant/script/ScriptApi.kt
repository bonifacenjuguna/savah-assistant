package savah.assistant.script

/**
 * Everything a script can call, written down once. The editor's suggestions, the API reference, the linter's "did you mean" and
 * the permission check all read this list, and a unit test proves that every entry really exists in the running engine, so the
 * documentation cannot drift from the code.
 *
 * [needs] is the permission the call needs, when that is known from its name alone. [snippet] is what a suggestion inserts and
 * [back] is how many characters the cursor moves back from the end of it (so `av.click("")` leaves the cursor between the quotes).
 */
class ApiEntry(
    val name: String,
    val signature: String,
    val summary: String,
    val returns: String,
    val needs: ScriptPermission?,
    val example: String,
    val group: String,
    val snippet: String = "$name()",
    val back: Int = 1,
    /** False for a property such as av.mode, which is read rather than called. */
    val isCall: Boolean = true
) {
    val owner: String get() = name.substringBefore('.', "")
    val member: String get() = name.substringAfter('.', name)
}

object ScriptApi {
    const val G_SCREEN = "Look at the screen"
    const val G_ACT = "Tap and scroll"
    const val G_APPS = "Apps, screenshots, messages"
    const val G_VARS = "Variables"
    const val G_CHECKS = "Checks and formulas"
    const val G_FLOW = "Control the run"
    const val G_OUT = "Output"

    val groups = listOf(G_SCREEN, G_ACT, G_APPS, G_VARS, G_CHECKS, G_FLOW, G_OUT)

    /** The names a script can use in front of a dot. */
    val owners = setOf("av", "vars", "console")

    val entries: List<ApiEntry> = listOf(
        // ---- look at the screen
        ApiEntry("av.exists", "av.exists(label)", "Is an element with this label, text or id on screen right now?", "true or false", ScriptPermission.SCREEN_READ,
            "if (av.exists(\"Skip\")) av.click(\"Skip\");", G_SCREEN, "av.exists(\"\")", 2),
        ApiEntry("av.waitFor", "av.waitFor(label, timeoutMs = 5000)", "Waits until the element appears. Never stops the script; tell by the answer.", "true if it appeared in time", ScriptPermission.SCREEN_READ,
            "if (!av.waitFor(\"Continue\", 8000)) av.fail(\"No Continue button\");", G_SCREEN, "av.waitFor(\"\")", 2),
        ApiEntry("av.waitGone", "av.waitGone(label, timeoutMs = 5000)", "Waits until the element is no longer on screen.", "true if it went away in time", ScriptPermission.SCREEN_READ,
            "av.waitGone(\"Loading\", 15000);", G_SCREEN, "av.waitGone(\"\")", 2),
        ApiEntry("av.text", "av.text(label)", "The text of an element, or null when it is not there or is a password field. Never stops the script.", "text, \"\" or null", ScriptPermission.SCREEN_READ,
            "const total = av.text(\"Total\");", G_SCREEN, "av.text(\"\")", 2),
        ApiEntry("av.read", "av.read(label)", "Like av.text, but stops the script when the element is missing, empty or a password field (the Read text step).", "text", ScriptPermission.SCREEN_READ,
            "vars.set(\"price\", av.read(\"Price\"));", G_SCREEN, "av.read(\"\")", 2),
        ApiEntry("av.readScreen", "av.readScreen(options?)", "Reads the words on the screen picture (text recognition). Stops the script when none could be read, unless {optional: true}.", "text, or null if optional", ScriptPermission.SCREEN_READ,
            "const words = av.readScreen({ optional: true });", G_SCREEN),
        ApiEntry("av.activeApp", "av.activeApp()", "The package name of the app in front.", "text such as \"com.android.settings\"", ScriptPermission.SCREEN_READ,
            "console.log(av.activeApp());", G_SCREEN),
        ApiEntry("av.isActive", "av.isActive(package?)", "Is this app in front? With no package it checks the flow's target app.", "true or false", ScriptPermission.SCREEN_READ,
            "if (!av.isActive()) av.launch();", G_SCREEN),
        ApiEntry("av.connected", "av.connected()", "Is the accessibility service connected? Without it nothing on the screen can be seen or tapped.", "true or false", null,
            "if (!av.connected()) av.fail(\"Turn on accessibility\");", G_SCREEN),

        // ---- tap and scroll
        ApiEntry("av.click", "av.click(label, options?)", "Taps the element, trying again until the timeout. Stops the script if it never appears, unless {optional: true}.", "true (false if optional and not found)", ScriptPermission.SCREEN_ACT,
            "av.click(\"Next\", { timeout: 8000 });", G_ACT, "av.click(\"\")", 2),
        ApiEntry("av.scrollForward", "av.scrollForward(label?, options?)", "Scrolls a scrollable container forward. With no label it scrolls the first one it finds.", "true (false if optional and nothing scrolled)", ScriptPermission.SCREEN_ACT,
            "av.scrollForward();", G_ACT),
        ApiEntry("av.scrollBack", "av.scrollBack(label?, options?)", "Scrolls a scrollable container back.", "true (false if optional and nothing scrolled)", ScriptPermission.SCREEN_ACT,
            "av.scrollBack(\"Feed\", { optional: true });", G_ACT),
        ApiEntry("av.back", "av.back(options?)", "Presses Back.", "true", ScriptPermission.SCREEN_ACT, "av.back();", G_ACT),
        ApiEntry("av.home", "av.home(options?)", "Presses Home.", "true", ScriptPermission.SCREEN_ACT, "av.home();", G_ACT),

        // ---- apps, screenshots, messages
        ApiEntry("av.launch", "av.launch(package?, options?)", "Opens an app that is in Supported Apps. With no package it opens the flow's target app.", "true", ScriptPermission.APPS,
            "av.launch(\"com.android.settings\");", G_APPS),
        ApiEntry("av.screenshot", "av.screenshot()", "Takes a screenshot into your Library.", "undefined", ScriptPermission.SCREENSHOT, "av.screenshot();", G_APPS),
        ApiEntry("av.toast", "av.toast(message)", "Shows a short message on the screen.", "undefined", ScriptPermission.MESSAGES, "av.toast(\"Done\");", G_APPS, "av.toast(\"\")", 2),

        // ---- variables
        ApiEntry("vars.get", "vars.get(name, fallback?)", "The value of a variable. Numbers and yes/no variables come back as numbers and booleans. Built in: time, date, weekday, app, flow.", "text, number or boolean", ScriptPermission.VARIABLES,
            "const n = vars.get(\"count\", 0);", G_VARS, "vars.get(\"\")", 2),
        ApiEntry("vars.set", "vars.set(name, value)", "Sets a variable. A saved variable keeps its type and range rules and may refuse the value.", "the value stored", ScriptPermission.VARIABLES,
            "vars.set(\"count\", 1);", G_VARS, "vars.set(\"\", )", 4),
        ApiEntry("vars.has", "vars.has(name)", "Does this variable exist?", "true or false", ScriptPermission.VARIABLES, "if (vars.has(\"last\")) { }", G_VARS, "vars.has(\"\")", 2),
        ApiEntry("vars.add", "vars.add(name, amount = 1)", "Adds to a number variable, starting from 0 when it has no value.", "the new number", ScriptPermission.VARIABLES,
            "vars.add(\"taps\");", G_VARS, "vars.add(\"\")", 2),
        ApiEntry("vars.names", "vars.names()", "The names of every variable the script can see.", "array of text", ScriptPermission.VARIABLES, "console.log(vars.names().join(\", \"));", G_VARS),

        // ---- checks and formulas
        ApiEntry("av.check", "av.check(type, value)", "Runs any flow condition by its type name, for example av.check(\"VAR_GREATER\", \"n=3\"). The same check the Steps and Canvas use.", "true or false", null,
            "if (av.check(\"VAR_BETWEEN\", \"n=1..5\")) { }", G_CHECKS, "av.check(\"\", \"\")", 6),
        ApiEntry("av.expr", "av.expr(text)", "Works out a yes/no expression such as {n} > 3 and contains({title}, \"ok\"), with this flow's logic blocks.", "true or false", ScriptPermission.VARIABLES,
            "av.expr(\"{n} > 3 and {state} == \\\"ready\\\"\");", G_CHECKS, "av.expr(\"\")", 2),
        ApiEntry("av.formula", "av.formula(text)", "Works out a formula such as ({price|num} * {qty}) * 1.2 and gives back its value as text.", "text", ScriptPermission.VARIABLES,
            "const total = av.formula(\"{a} + {b}\");", G_CHECKS, "av.formula(\"\")", 2),
        ApiEntry("av.fmt", "av.fmt(template)", "Fills in {placeholders} and transformations such as {name|trim|upper}, like the text boxes of a step do.", "text", ScriptPermission.VARIABLES,
            "av.toast(av.fmt(\"Hello {name|upper}\"));", G_CHECKS, "av.fmt(\"\")", 2),
        ApiEntry("av.matches", "av.matches(text, pattern)", "Does the whole text fit the pattern? Safe: a bad pattern cannot freeze the script.", "true or false", null,
            "av.matches(code, \"[A-Z]{3}-\\\\d{4}\");", G_CHECKS, "av.matches(\"\", \"\")", 6),

        // ---- control the run
        ApiEntry("av.sleep", "av.sleep(ms)", "Waits. Up to 60 seconds in one call; the run's time limit still applies. Also available as sleep(ms).", "undefined", null, "av.sleep(500);", G_FLOW),
        ApiEntry("av.stop", "av.stop(message?)", "Ends the run now and counts it as completed, like the Stop step. Cannot be caught by try/catch.", "never returns", null, "if (done) av.stop(\"All done\");", G_FLOW),
        ApiEntry("av.fail", "av.fail(message?)", "Ends the run now and counts it as failed. Cannot be caught by try/catch.", "never returns", null, "av.fail(\"No result found\");", G_FLOW),
        ApiEntry("av.now", "av.now()", "The time in milliseconds. In a simulation it is the pretend clock, which jumps ahead when the script sleeps.", "number", null, "const t0 = av.now();", G_FLOW),
        ApiEntry("av.mode", "av.mode", "\"simulate\", \"observe\" or \"device\": how this run touches the phone.", "text", null, "if (av.mode !== \"device\") console.log(\"dry run\");", G_FLOW, "av.mode", 0, false),
        ApiEntry("av.dryRun", "av.dryRun", "True when nothing real is being tapped (a simulation or Observe mode).", "true or false", null, "if (av.dryRun) { }", G_FLOW, "av.dryRun", 0, false),
        ApiEntry("av.flow", "av.flow", "The name of the flow.", "text", null, "console.log(av.flow);", G_FLOW, "av.flow", 0, false),
        ApiEntry("av.target", "av.target", "The flow's target app (package name), or \"\".", "text", null, "av.launch(av.target);", G_FLOW, "av.target", 0, false),

        // ---- output
        ApiEntry("console.log", "console.log(...values)", "Writes a line to the Console. Objects are shown as JSON.", "undefined", null, "console.log(\"count\", n);", G_OUT, "console.log()", 1),
        ApiEntry("console.info", "console.info(...values)", "Like log, marked as information.", "undefined", null, "console.info(\"started\");", G_OUT, "console.info()", 1),
        ApiEntry("console.warn", "console.warn(...values)", "A warning line, shown in yellow.", "undefined", null, "console.warn(\"slow screen\");", G_OUT, "console.warn()", 1),
        ApiEntry("console.error", "console.error(...values)", "An error line, shown in red. The script keeps going.", "undefined", null, "console.error(\"no price\");", G_OUT, "console.error()", 1),
        ApiEntry("console.debug", "console.debug(...values)", "A quiet line for details.", "undefined", null, "console.debug(\"x =\", x);", G_OUT, "console.debug()", 1),
        ApiEntry("console.assert", "console.assert(condition, message?)", "Writes an error line when the condition is false. The script keeps going.", "undefined", null, "console.assert(n > 0, \"n must be positive\");", G_OUT, "console.assert()", 1),
        ApiEntry("console.time", "console.time(label)", "Starts a timer.", "undefined", null, "console.time(\"load\");", G_OUT, "console.time(\"\")", 2),
        ApiEntry("console.timeEnd", "console.timeEnd(label)", "Writes how long the timer ran.", "undefined", null, "console.timeEnd(\"load\");", G_OUT, "console.timeEnd(\"\")", 2),
    )

    /** Top-level names, outside any object. */
    val globals = listOf(
        ApiEntry("sleep", "sleep(ms)", "Same as av.sleep(ms).", "undefined", null, "sleep(1000);", G_FLOW, "sleep()", 1)
    )

    val all: List<ApiEntry> get() = entries + globals

    private val byName: Map<String, ApiEntry> = all.associateBy { it.name }

    fun find(name: String): ApiEntry? = byName[name]

    /** The members of one owner, for suggestions after "av." */
    fun membersOf(owner: String): List<ApiEntry> = entries.filter { it.owner == owner }

    fun isKnown(owner: String, member: String): Boolean = byName.containsKey("$owner.$member")

    /** Closest known name, or null when nothing is close. */
    fun closest(owner: String, member: String): String? {
        val names = membersOf(owner).map { it.member }
        var best: String? = null
        var bestD = Int.MAX_VALUE
        for (n in names) {
            val d = distance(member.lowercase(), n.lowercase())
            if (d < bestD) { bestD = d; best = n }
        }
        val limit = if (member.length <= 4) 1 else 2
        return if (best != null && bestD <= limit) best else null
    }

    /** Suggestions for what has been typed so far, such as "av.cl" or "vars.". Most useful first, at most [limit]. */
    fun suggest(typed: String, limit: Int = 8): List<ApiEntry> {
        if (typed.isEmpty()) return emptyList()
        val dot = typed.indexOf('.')
        if (dot < 0) {
            val t = typed.lowercase()
            val heads = listOf("av", "vars", "console", "sleep").filter { it.startsWith(t) && it != t }
            return heads.map { h -> if (h == "sleep") find("sleep")!! else ApiEntry(h, h, "", "", null, "", "", "$h.", 0) }.take(limit)
        }
        val owner = typed.substring(0, dot)
        val prefix = typed.substring(dot + 1).lowercase()
        if (owner !in owners) return emptyList()
        val members = membersOf(owner)
        val starts = members.filter { it.member.lowercase().startsWith(prefix) }
        val contains = members.filter { !it.member.lowercase().startsWith(prefix) && prefix.length >= 2 && it.member.lowercase().contains(prefix) }
        // a name that has been typed in full needs no suggestion
        return (starts + contains).filter { !it.member.equals(prefix, ignoreCase = true) }.take(limit)
    }

    internal fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}
