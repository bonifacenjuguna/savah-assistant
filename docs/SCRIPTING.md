# Scripting

Every flow has three views: **Steps**, **Canvas** and **Script**. A script is the same kind of automation written as JavaScript, for the
moments a diagram gets in the way: loops, helper functions, text handling, anything that is quicker to say than to draw.

The Script tab is a small coding space, not a text box: colours, line numbers, auto-indent, bracket pairing, suggestions, find and replace,
undo, an output panel and a debugger. Everything in it is built to stay inside limits you control.

> Status: new in v0.0.5, beta. The unit tests (`app/src/test/.../script/`) cover the engine, the sandbox, the checks, the generator and
> every example, but this feature still needs a pass on real devices before it should be called finished.

---

## 1. How a script relates to a flow

- A flow always keeps its Steps and Canvas. It also may have a script.
- **Runs this flow** (the switch at the top of the Script tab) decides which one runs. Off: the steps run, as always. On: the script runs
  instead, and Steps and Canvas show a note that they are kept but do not run. Switching back loses nothing.
- Triggers, schedules, notification rules, the widget, shortcuts, the Automation Engine's "one flow at a time", run history, the emergency
  stop and version history all work for a script flow exactly as for any flow. The trigger is still a setting of the flow; the script is
  what runs once it starts.
- Test run in the flow editor runs whichever is switched on. The Script tab's own **Run** can try the script without switching it on.

### Steps and Canvas to Script: always possible

*Write from my steps* turns the whole flow into a script. Every trigger, action and condition has a script form, so nothing a visual flow
can do is out of reach of a script.

| In the flow | In the script |
|---|---|
| Click, Scroll, Back, Home, Launch, Screenshot, Show message, Wait, Stop | `av.click`, `av.scrollForward`/`av.scrollBack`, `av.back`, `av.home`, `av.launch`, `av.screenshot`, `av.toast`, `av.sleep`, `av.stop` |
| *Skip step and continue* | `{ optional: true }` on the call |
| A step's wait time | `{ timeout: ms }` |
| A step guard | an `if` around the step (and `av.fail` when the guard says stop) |
| Set variable | `vars.set(...)`; `{n}+1` becomes `Number(vars.get("n")) + 1`; `=formula` becomes `av.formula(...)` |
| Read text / Read screen text | `vars.set("name", av.read("label"))` / `av.readScreen()` |
| `{placeholders}` in a text | `av.fmt("... {name|upper} ...")` |
| Element exists, App is in front | `av.exists(...)`, `av.isActive(...)` |
| Every other condition (variable comparisons, text checks, expressions, groups, logic blocks) | `av.check("TYPE", "value")`, which is the same code the steps use |
| A step that several paths lead into | a small function, written once |
| The trigger | a comment, and it stays a setting of the flow |

Steps that are not connected to the trigger never ran, so they are left out and the dialog says so.

### Script to Steps: not in general

A script can loop, define functions, parse text and decide things a diagram cannot show, so it cannot always be drawn. That is why a
flow keeps its steps untouched while it runs a script, and why there is no "convert back". Switch the script off to use the steps again.

---

## 2. The editor

- **Colours** that follow the app theme (light, dark, AMOLED). Names that are not part of the API are underlined.
- **Line numbers.** Tap one for a **breakpoint**. Numbers turn red for errors, yellow for warnings.
- **Typing help:** the line above's indent is kept, `{` `(` `[` `"` `'` close themselves, typing a closing one moves over it, deleting an
  empty pair removes both, **Tab** and a symbol bar sit above the keyboard.
- **Suggestions** above the keyboard for `av.`, `vars.`, `console.`, keywords and your own function and variable names.
- **Find and replace**, **go to line**, **tidy indentation**, **comment or uncomment**, **text size**, **undo and redo** (the top bar's
  buttons work on the script while the Script tab is open).
- Checking as you type: syntax, unknown API names (with "did you mean"), permissions the code needs but does not have, loops with no exit,
  bad variable names, expressions and formulas that do not parse, apps that are not in Supported Apps.
- **Examples** (16, from "Hello" to retry helpers), the **API reference** (searchable, with an Insert button), **Write from my steps**.
- Lines never wrap; long ones scroll sideways, which keeps every line number true.

The text goes into the flow a moment after typing stops, and always before the flow is saved, run or closed.

---

## 3. Running and debugging

**Run** has three places to run (tap the label beside it):

| Where | What it does |
|---|---|
| **Simulate** (default) | A pretend screen, the same one the Flow Debugger uses, with scenarios (everything there, nothing there, slow, flaky, another app in front). Nothing on the phone is touched and waiting costs no time. |
| **Observe** | Looks at the real screen. Taps, scrolls, launches, Back and Home do nothing. Good for checking that labels are found. |
| **On this phone** | Runs for real, through the Automation Engine, so the emergency stop, the run history and "one flow at a time" apply. |

`av.mode` and `av.dryRun` tell a script which of these it is in.

**Debug** runs with the debugger: it pauses at the first line (or at your breakpoints), and the bar offers **Continue**, **Step over**,
**Step into**, **Step out** and **Stop**. While paused the Variables tab shows the script's own values and the flow's variables. A
`debugger;` line also pauses. Time spent paused does not count toward the time limit.

The output panel:

| Tab | Shows |
|---|---|
| Console | what the script wrote with `console.*`, timestamped, with the line; tap a line to jump to it |
| Problems | what the checker found, and why the last run ended, with the line |
| Variables | the variables the script touched; the script's own values when paused |
| Trace | every call to the phone, whether it worked and how long it took (calls only, never labels or values) |
| Stats | operations and actions used against the limits |

**Privacy in the output.** Text the script reads from the screen is hidden in the Console and Variables tabs (shown as dots) until you tap
the eye. Copying the Console copies what is shown. The Console, Trace and Variables are kept in memory only and are never saved, backed up
or sent anywhere. The run history keeps only a one-line result and the calls, as for any flow.

---

## 4. The language

JavaScript, run by Mozilla Rhino (MPL-2.0) in interpreted mode. A script is the body of a function, so `return` works at the top.

- **Works:** ES5, plus `let`, `const`, arrow functions and template strings; `Math`, `JSON`, `Date`, `RegExp`, arrays, strings, `try/catch`.
- **Does not work:** classes, `async`/`await`, modules (`import`/`export`), `?.` and `??`. The checker says so in plain words.
- **No `await`.** Every `av` call waits for its result.
- **Python is not available.** The honest reason: a Python interpreter cannot be restricted the way scripts have to be here (permissions
  checked at each call, an operation counter, no access to the system), and it would add tens of megabytes to the app. The language list,
  file extension and engine interface are already in place (`ScriptLanguage.PYTHON`), so it can be added as an engine without touching the
  rest, if a way to sandbox it properly is found.
- Script length is capped at 40,000 characters.

---

## 5. API reference

`av` is the phone, `vars` the variables, `console` the output. The same list is in the app (API button), generated from one catalog
(`ScriptApi.kt`), and a unit test proves every entry exists in the running engine.

Failures: the calls that **act** (`click`, `scrollForward`, `scrollBack`, `back`, `home`, `launch`) and the calls that **read or insist**
(`read`, `readScreen`) throw a normal JavaScript error when they cannot do their job, which `try/catch` can handle, unless the options say
`{ optional: true }`. Questions (`exists`, `waitFor`, `waitGone`, `text`, ...) never throw; they answer. `av.stop()`, `av.fail()`, limit
errors and permission errors end the run and **cannot be caught**.

### Look at the screen

| Call | What it does | Gives | Needs |
|---|---|---|---|
| `av.exists(label)` | Is an element with this label, text or id on screen right now? | true or false | See the screen |
| `av.waitFor(label, timeoutMs = 5000)` | Waits until the element appears. Never stops the script; tell by the answer. | true if it appeared in time | See the screen |
| `av.waitGone(label, timeoutMs = 5000)` | Waits until the element is no longer on screen. | true if it went away in time | See the screen |
| `av.text(label)` | The text of an element, or null when it is not there or is a password field. Never stops the script. | text, "" or null | See the screen |
| `av.read(label)` | Like av.text, but stops the script when the element is missing, empty or a password field (the Read text step). | text | See the screen |
| `av.readScreen(options?)` | Reads the words on the screen picture (text recognition). Stops the script when none could be read, unless {optional: true}. | text, or null if optional | See the screen |
| `av.activeApp()` | The package name of the app in front. | text such as "com.android.settings" | See the screen |
| `av.isActive(package?)` | Is this app in front? With no package it checks the flow's target app. | true or false | See the screen |
| `av.connected()` | Is the accessibility service connected? Without it nothing on the screen can be seen or tapped. | true or false | — |

### Tap and scroll

| Call | What it does | Gives | Needs |
|---|---|---|---|
| `av.click(label, options?)` | Taps the element, trying again until the timeout. Stops the script if it never appears, unless {optional: true}. | true (false if optional and not found) | Tap and scroll |
| `av.scrollForward(label?, options?)` | Scrolls a scrollable container forward. With no label it scrolls the first one it finds. | true (false if optional and nothing scrolled) | Tap and scroll |
| `av.scrollBack(label?, options?)` | Scrolls a scrollable container back. | true (false if optional and nothing scrolled) | Tap and scroll |
| `av.back(options?)` | Presses Back. | true | Tap and scroll |
| `av.home(options?)` | Presses Home. | true | Tap and scroll |

### Apps, screenshots, messages

| Call | What it does | Gives | Needs |
|---|---|---|---|
| `av.launch(package?, options?)` | Opens an app that is in Supported Apps. With no package it opens the flow's target app. | true | Open apps |
| `av.screenshot()` | Takes a screenshot into your Library. | undefined | Take screenshots |
| `av.toast(message)` | Shows a short message on the screen. | undefined | Show messages |

### Variables

| Call | What it does | Gives | Needs |
|---|---|---|---|
| `vars.get(name, fallback?)` | The value of a variable. Numbers and yes/no variables come back as numbers and booleans. Built in: time, date, weekday, app, flow. | text, number or boolean | Use variables |
| `vars.set(name, value)` | Sets a variable. A saved variable keeps its type and range rules and may refuse the value. | the value stored | Use variables |
| `vars.has(name)` | Does this variable exist? | true or false | Use variables |
| `vars.add(name, amount = 1)` | Adds to a number variable, starting from 0 when it has no value. | the new number | Use variables |
| `vars.names()` | The names of every variable the script can see. | array of text | Use variables |

### Checks and formulas

| Call | What it does | Gives | Needs |
|---|---|---|---|
| `av.check(type, value)` | Runs any flow condition by its type name, for example av.check("VAR_GREATER", "n=3"). The same check the Steps and Canvas use. | true or false | — |
| `av.expr(text)` | Works out a yes/no expression such as {n} > 3 and contains({title}, "ok"), with this flow's logic blocks. | true or false | Use variables |
| `av.formula(text)` | Works out a formula such as ({price\|num} * {qty}) * 1.2 and gives back its value as text. | text | Use variables |
| `av.fmt(template)` | Fills in {placeholders} and transformations such as {name\|trim\|upper}, like the text boxes of a step do. | text | Use variables |
| `av.matches(text, pattern)` | Does the whole text fit the pattern? Safe: a bad pattern cannot freeze the script. | true or false | — |

### Control the run

| Call | What it does | Gives | Needs |
|---|---|---|---|
| `av.sleep(ms)` | Waits. Up to 60 seconds in one call; the run's time limit still applies. Also available as sleep(ms). | undefined | — |
| `av.stop(message?)` | Ends the run now and counts it as completed, like the Stop step. Cannot be caught by try/catch. | never returns | — |
| `av.fail(message?)` | Ends the run now and counts it as failed. Cannot be caught by try/catch. | never returns | — |
| `av.now()` | The time in milliseconds. In a simulation it is the pretend clock, which jumps ahead when the script sleeps. | number | — |
| `av.mode` | "simulate", "observe" or "device": how this run touches the phone. | text | — |
| `av.dryRun` | True when nothing real is being tapped (a simulation or Observe mode). | true or false | — |
| `av.flow` | The name of the flow. | text | — |
| `av.target` | The flow's target app (package name), or "". | text | — |
| `sleep(ms)` | Same as av.sleep(ms). | undefined | — |

### Output

| Call | What it does | Gives | Needs |
|---|---|---|---|
| `console.log(...values)` | Writes a line to the Console. Objects are shown as JSON. | undefined | — |
| `console.info(...values)` | Like log, marked as information. | undefined | — |
| `console.warn(...values)` | A warning line, shown in yellow. | undefined | — |
| `console.error(...values)` | An error line, shown in red. The script keeps going. | undefined | — |
| `console.debug(...values)` | A quiet line for details. | undefined | — |
| `console.assert(condition, message?)` | Writes an error line when the condition is false. The script keeps going. | undefined | — |
| `console.time(label)` | Starts a timer. | undefined | — |
| `console.timeEnd(label)` | Writes how long the timer ran. | undefined | — |

---

## 6. Permissions

Each script has its own permissions. They are checked in Kotlin at the moment of each call, so no script can get around them.

| Permission | Allows |
|---|---|
| See the screen | `exists`, `waitFor`, `waitGone`, `text`, `read`, `readScreen`, `activeApp`, `isActive`; screen checks in `av.check`/`av.expr` |
| Tap and scroll | `click`, `scrollForward`, `scrollBack`, `back`, `home` |
| Open apps | `launch`, for apps in Supported Apps |
| Take screenshots | `screenshot` |
| Show messages | `toast` |
| Use variables | `vars.*`, `av.fmt`, `av.expr`, `av.formula`, variable checks; changes this run's temporary variables and the flow's own saved ones |
| Change shared variables | setting a global variable |

- The Permissions sheet lists each one with what the script uses, and one tap allows what it uses.
- A call without its permission stops the run with a message that names the permission.
- A flow whose script needs a permission it does not have is flagged by the flow checker and will not be switched on until it is fixed.
- **Permissions never travel.** A script that arrives through a backup restore, a template, or an imported file has everything switched off,
  and the person who received it allows what they are comfortable with. The safety review shows what a script flow would tap.

---

## 7. Limits

| Limit | Default | Can be raised to |
|---|---|---|
| Operations (interpreter work) | 20 million | 200 million |
| Actions (taps, scrolls, Back, Home, launches, screenshots) | 300 | 2,000 |
| Time | the flow's timeout | 10 minutes |

Presets: Light, Standard, Heavy. Fixed for every script and not changeable: 40,000 characters of code, 150 nested calls, 1,000 lines
of output (2,000 characters each), 60 seconds for one `sleep`, 60 seconds for one wait, at most 32 temporary variables of 500 characters,
and 96 MB of memory growth. When a limit is reached the run stops and says which.

---

## 8. Safety model

- **No access to the system.** The interpreter has no Java bridge: `java`, `Packages` and class loading are not defined, and a class
  shutter refuses every class anyway. The only way out of the interpreter is the functions in the catalog, written in Kotlin.
- **Locked host objects.** `av`, `vars` and `console` are read-only and sealed; a script that tries to replace them gets an error.
- **No network, no files, no clipboard, no timers or background work.** None of these exist for scripts. A script ends when its run ends.
- **Same scope as the flows.** Taps and reads only reach apps in Supported Apps (the accessibility service enforces it); `av.launch`
  refuses apps that are not in Supported Apps; password fields are never read.
- **Same variable rules.** Saved variables keep their type, range, read-only and screen-text rules, and refuse a bad value with an error.
- **Stops that cannot be swallowed.** Limits, permission errors, `av.stop`, `av.fail` and the emergency stop are raised as Java `Error`s,
  which the interpreter does not let `try/catch` or `finally` see.
- **Watchdog.** Each run has its own thread. If a run is cancelled and does not answer within 3 seconds (a catastrophic regular expression
  is the one thing the operation counter cannot see into), it is abandoned and the engine carries on.
- **Observe and Simulate** cannot act on the phone, by construction (the same device wrappers the Flow Debugger uses).

### What screen-text hiding does and does not do

Text read with `av.text`, `av.read` or `av.readScreen` is remembered for the run. Output that contains it (or a piece of it) is shown as
dots, and a value that is, contains or is a piece of it is refused by a saved variable that does not allow screen text. This is **content
matching, not tracking**: a value *worked out* from screen text (for example `parseFloat` of a price, then times two) is a new value and is
not recognised. Flows built from steps carry the "from screen" mark through formulas and transforms; scripts cannot promise that. Keep
sensitive material out of scripts, and do not put a screen-text variable in a shared one on the strength of this check alone.

---

## 9. Variables in scripts

- `vars.get` returns numbers for number variables and booleans for yes/no variables. Temporary variables remember the type they were set
  with during the run.
- `vars.set` on a declared variable goes through the Variable Manager's rules (type, range, read-only, screen text, persistence) and throws
  with the reason when it refuses. Anything else becomes a temporary variable for the run.
- Built in and read-only: `time`, `date`, `weekday`, `app`, `flow`.
- The Variables screen's usage list finds variables a script names in plain text (`vars.get("count")`). **Renaming a variable does not
  rewrite scripts.** Variables built as text at run time cannot be found.

---

## 10. The script library

Menu, Automate, **Scripts**: saved scripts (search, star, edit, duplicate, export, delete), the examples, import, and *Make a flow from it*.
Inside a flow, the Script tab's folder menu saves the current script, inserts or replaces from a saved one, imports and exports.

A saved script holds code only. Sharing is a plain `.js` file with a comment block on top (name, description, what it needs, and a note
that permissions are not included); a plain `.js` file imports too. The header is information for people: what a script needs is worked
out from its code, and nothing in a file can grant a permission.

---

## 11. Known limits of this release

- Saved library scripts are not in `.svx` backups yet (a flow's own script is, and comes back with its permissions off). Export them as
  `.js` files. This needs a new backup category and a format change, which is better done with a device to test on.
- No Python (section 4), no reverse conversion (section 1).
- Screen-text hiding is best effort (section 8).
- `RegExp` inside a script is not counted by the operation counter; `av.matches` is the safe alternative for untrusted patterns.
- The debugger shows locals declared with `var` and parameters; block-scoped `let` and `const` may not appear.
- Autocorrect on some keyboards can change what you type. Turn it off for Savah if it gets in the way.

---

## 12. For developers

```
app/src/main/java/savah/assistant/
  script/
    ScriptModels.kt      languages, permissions, limits, FlowScript and its JSON
    ScriptApi.kt         the catalog: the one list the editor, linter, reference and tests read
    ScriptLexer.kt       tokenizer, line arithmetic, the reader that finds what a script needs (ScriptScan)
    ScriptLint.kt        linter and the flow-level checks (ScriptChecks)
    ScriptEngine.kt      Rhino sandbox, the host (limits, permissions, privacy), the debugger
    ScriptSession.kt     one run as the screen sees it, the hub, the runner thread and watchdog
    FlowToScript.kt      Steps and Canvas to script
    ScriptExamples.kt    the built-in examples
    ScriptLibrary.kt     library model, repository, share file format
  ui/
    ScriptEditing.kt     typing helpers, undo, breakpoints (pure, tested)
    ScriptEditor.kt      highlighter, code editor, key bar
    ScriptWorkbench.kt   the Script tab, output panel, debug bar
    ScriptSheets.kt      permissions, limits, examples, API, library, find
    ScriptsScreen.kt     the Scripts page
```

**Adding a call.** (1) Add an `ApiEntry` to `ScriptApi.entries`. (2) Add the method to `ScriptHost` (check the permission with `need`, count
actions with `act`, never put values in the trace). (3) Register it in `ScriptEngine.install`. The test `every entry of the catalog exists in
the engine` fails until all three agree.

**Engine notes.** Rhino runs in interpreted mode (`optimizationLevel = -1`, because Android cannot load generated classes), language
version ES6, `observeInstructionCount` every 1,000 instructions. The debugger uses Rhino's `Debugger`/`DebugFrame` interfaces and blocks the
script thread while paused. A script is wrapped as `(function(){ ... })();` with no line break added in front, so line numbers are the
person's own.

**Tests.** `ScriptToolsTest` (lexer, scanner, linter, formats), `ScriptEngineTest` (engine, sandbox, limits, privacy, debugger),
`ScriptGenerationTest` (generator equivalence with the interpreter, every example, flow integration), `ScriptEditingTest` (editor logic).
