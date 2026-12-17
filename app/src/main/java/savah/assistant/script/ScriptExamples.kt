package savah.assistant.script

/**
 * The built-in examples. Every one is run against a pretend screen in the unit tests (ScriptExamplesTest), so none of them can be
 * broken without the build saying so. [setup] names a local number variable the example expects to find.
 */
class ScriptExample(
    val id: String,
    val title: String,
    val blurb: String,
    val category: String,
    /** 1 starter, 2 everyday, 3 advanced. */
    val level: Int,
    val source: String,
    val setup: String = ""
) {
    /** What the code asks for, found by reading it. */
    fun needs(): Set<ScriptPermission> = ScriptScan.analyze(source).needs
}

object ScriptExamples {
    val categories = listOf("Start here", "Screen", "Variables and logic", "Reliability", "Advanced")

    /** What a new script starts with. */
    val starter: String = """// A new script. Open Examples for ideas, or API for everything you can call.
// Add calls such as av.click("OK") and Savah will tell you which
// permissions the script needs.

console.log("Hello from", av.flow);
"""

    val all: List<ScriptExample> = listOf(
        ScriptExample("hello", "Hello, Savah", "Your first script: the Console, a variable and a message. Touches nothing on the screen.", "Start here", 1,
            """// Your first script. Press Run, choose Simulate, then look at the Console.
console.log("Hello from", av.flow);
console.log("Mode:", av.mode, "· dry run:", av.dryRun);

vars.set("greeting", "Hi there");
console.info("Variable set:", vars.get("greeting"));

console.log("Today is", vars.get("weekday"), vars.get("date"), "at", vars.get("time"));
av.toast("Hello from a script");
""", ""),
        ScriptExample("wait-and-tap", "Wait for a button, then tap it", "Waits up to 10 seconds for a button and taps it. Stops with a clear message if it never shows.", "Screen", 1,
            """// Waits for "Continue", then taps it.
if (!av.waitFor("Continue", 10000)) {
  av.fail("The Continue button did not appear");
}
av.click("Continue");
console.log("Tapped Continue");
""", ""),
        ScriptExample("dismiss-popups", "Dismiss pop-ups until the screen is clear", "Looks for common close buttons, taps what it finds and stops when nothing is left.", "Screen", 2,
            """var closers = ["Not now", "No thanks", "Skip", "Close"];
var dismissed = 0;

for (var round = 0; round < 5; round++) {
  var found = false;
  for (var i = 0; i < closers.length; i++) {
    if (av.exists(closers[i])) {
      av.click(closers[i], { optional: true });
      dismissed++;
      found = true;
      av.sleep(400);
    }
  }
  if (!found) break;   // nothing left to close
}
console.log("Dismissed", dismissed, "pop-up(s)");
""", ""),
        ScriptExample("scroll-find", "Scroll until you find it", "Scrolls a page by page until an element shows up, with a limit so it can never scroll forever.", "Screen", 2,
            """var target = "Settings";
var maxPages = 8;
var page = 0;

while (!av.exists(target) && page < maxPages) {
  av.scrollForward({ optional: true });
  page++;
  av.sleep(300);
}
if (!av.exists(target)) {
  av.fail("Did not find " + target + " after " + page + " scrolls");
}
av.click(target);
console.log("Found after", page, "scroll(s)");
""", ""),
        ScriptExample("tap-counter", "Count taps with a variable", "Taps a button up to five times and keeps count in a variable.", "Variables and logic", 2,
            """vars.set("taps", 0);

while (vars.get("taps") < 5) {
  if (!av.exists("Like")) break;
  av.click("Like", { optional: true });
  vars.add("taps");
  av.sleep(300);
}
console.log("Tapped", vars.get("taps"), "time(s)");
""", ""),
        ScriptExample("read-price", "Read a price and decide", "Reads text from the screen, pulls out a number with a pattern and acts on it.", "Variables and logic", 2,
            """// Text read from the screen is hidden in the Console. Tap the eye to reveal it.
var raw = av.text("Price");
if (raw === null) av.fail("No price on the screen");

var match = /([0-9]+(?:\.[0-9]+)?)/.exec(raw);
if (!match) {
  console.warn("No number found in the price text");
  av.stop("Nothing to compare");
}

var price = parseFloat(match[1]);
if (price <= 20) {
  av.toast("Good price");
} else {
  av.toast("Too expensive");
}
""", ""),
        ScriptExample("retry", "Retry a flaky step", "A reusable retry helper: try again a few times, wait between tries, then give up.", "Reliability", 3,
            """function retry(times, pauseMs, work) {
  for (var attempt = 1; attempt <= times; attempt++) {
    try {
      work();
      return true;
    } catch (e) {
      console.warn("Attempt " + attempt + " failed: " + e.message);
      av.sleep(pauseMs);
    }
  }
  return false;
}

var ok = retry(3, 1000, function () {
  av.click("Submit", { timeout: 2000 });
});
if (!ok) av.fail("Submit never worked");
console.log("Submitted");
""", ""),
        ScriptExample("time-gate", "Only run at certain times", "Stops quietly on weekends and outside daytime hours, using the built-in time and weekday.", "Variables and logic", 2,
            """var hour = parseInt(vars.get("time").split(":")[0], 10);
var weekday = vars.get("weekday");

if (weekday === "Sat" || weekday === "Sun") av.stop("Skipping: it is the weekend");
if (hour < 7 || hour >= 22) av.stop("Skipping: outside 07:00 to 22:00");

av.toast("Running at " + vars.get("time"));
""", ""),
        ScriptExample("tap-list", "Tap a list of buttons safely", "Goes through a list of labels and taps the ones that are there.", "Screen", 2,
            """var buttons = ["Accept", "Allow", "OK"];
var tapped = [];

buttons.forEach(function (name) {
  if (av.exists(name) && av.click(name, { optional: true })) {
    tapped.push(name);
  }
});

console.log("Tapped:", tapped.join(", ") || "nothing");
""", ""),
        ScriptExample("launch-verify", "Open an app and check it came to the front", "Opens the flow's target app and waits until it is really in front before going on.", "Reliability", 2,
            """// Choose a target app for the flow first (Flow settings).
av.launch();

var tries = 0;
while (!av.isActive() && tries < 10) {
  av.sleep(500);
  tries++;
}
if (!av.isActive()) av.fail("The app did not come to the front");
console.log("App is in front after", tries * 500, "ms");
""", ""),
        ScriptExample("saved-counter", "Remember a number between runs", "Counts runs in a saved variable. Create the variable first; the script tells you if it is missing.", "Variables and logic", 2,
            """// First make a number variable called runs: Flow settings > Variables.
// Leave "Keep its value between runs" on.
if (!vars.has("runs")) av.fail("Create a number variable called runs first");

var n = vars.add("runs");
console.log("This flow has run", n, "time(s)");
av.toast("Run number " + n);
""", "runs"),
        ScriptExample("formulas", "Use expressions and formulas", "The same expressions, formulas, {placeholders} and checks the Steps use, from a script.", "Variables and logic", 3,
            """vars.set("qty", 3);
vars.set("price", 4.5);

var total = av.formula("({price|num} * {qty}) * 1.2");
console.log("Total with tax:", total);

if (av.expr("{qty} >= 3 and {price} < 10")) {
  av.toast("Bulk discount applies");
}

console.log(av.fmt("Order: {qty} x {price|round:1}"));

if (av.check("VAR_BETWEEN", "qty=1..5")) {
  console.log("Quantity is in range");
}
""", ""),
        ScriptExample("find-pattern", "Pull an order number out of the screen", "Reads the words on the screen and searches them with a regular expression.", "Advanced", 3,
            """var words = av.readScreen({ optional: true });
if (words === null) av.stop("Nothing could be read from the screen");

var m = /[A-Z]{3}-[0-9]{4}/.exec(words);
if (m) {
  console.log("Order number:", m[0]);
} else {
  console.warn("No order number on screen");
}
""", ""),
        ScriptExample("timing-debug", "Time a step and try the debugger", "console.time, console.assert and a debugger statement for finding out where the time goes.", "Advanced", 3,
            """console.time("load");
av.waitFor("Loading", 3000);
console.timeEnd("load");

var items = 4;
console.assert(items > 0, "expected at least one item");

// Remove the two slashes in front of the next line and run with
// Debug on: the script pauses there and shows its variables.
// debugger;
console.log("done");
""", ""),
        ScriptExample("helpers", "Write your own helper functions", "Small functions keep a long script readable: tap if present, tap the first of several.", "Advanced", 3,
            """function tapIfThere(label) {
  if (av.exists(label)) {
    av.click(label, { optional: true });
    return true;
  }
  return false;
}

function tapFirst(labels) {
  for (var i = 0; i < labels.length; i++) {
    if (tapIfThere(labels[i])) return labels[i];
  }
  return null;
}

var which = tapFirst(["Accept all", "Accept", "Agree"]);
console.log(which ? "Tapped " + which : "No consent button");
""", ""),
        ScriptExample("handle-errors", "Handle errors and stop cleanly", "try/catch around a tap, a readable message when it fails, and av.fail to end the run on purpose.", "Reliability", 2,
            """try {
  av.click("Next", { timeout: 1500 });
} catch (e) {
  console.error("Could not tap Next:", e.message);
  av.fail("Giving up: " + e.message);
}
console.log("This line runs only if the tap worked");
""", "")
    )

    private val byId = all.associateBy { it.id }
    fun find(id: String): ScriptExample? = byId[id]
    fun inCategory(c: String): List<ScriptExample> = all.filter { it.category == c }
}
