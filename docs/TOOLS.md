# Tools: the contract (Step 1.1)

A **tool** is the only way anything (you now, an AI later) can make Savah do something. The code is in
`app/src/main/java/savah/assistant/tools/`. See it on the phone: **Developer > Tools > Registered tools** (or the Tools chip in Developer > Console)
(or `adb shell am start -n savah.assistant/.ui.MainActivity --es screen tools`).

## The rules
1. A call is `{"tool": "<name>", "args": {...}}`. A name that is not registered is rejected (the message suggests the closest name).
2. Every argument is checked before anything runs: required ones present, no extra ones, the right type, inside min/max, in the allowed
   list, not too long. `"5"` is not a number and `"true"` is not a boolean. Every problem is reported at once.
3. Every tool has a **risk**: `low` runs by itself, `medium` runs and is logged prominently, `high` must be confirmed by you first
   (the confirmation itself is built in Step 1.3).
4. Every tool says what it **expects** to happen (checked by the Verifier, Step 1.4), has a **timeout**, a **retry** count and says if it
   can be **undone**.
5. Results are `Success(message)` or `Failure(reason)` and go back to the Brain as context.

## Built-in tools
Keep this table in step with `BuiltInTools.kt`: `tools/tool-checks` fails when a name or risk differs.

| Tool | Risk | What it does |
|---|---|---|
| `echo` | low | Repeats a text (1 to 5 times, optionally in capitals). Changes nothing. |
| `get_time` | low | Tells the date and time (`iso`, `time` or `date`). Changes nothing. |
| `log_note` | medium | Writes a note into Savah's own log. The only side effect. |
| `open_app` | low | Opens an installed app by name or package (Step 1.2). Unknown or ambiguous names fail with a clear message and open nothing. |
| `test_dangerous` | high | Pretends to be dangerous and does nothing. It exists so Step 1.3 has something to guard. |

Real phone tools (`open_app` first, Step 1.2) are added the same way: write the tool, add it to `BuiltInTools.all()`, add a row here.

## What the schema looks like
`ToolSchema.toJson(spec)` gives the text shown on the Tools screen and later handed to a model:

```json
{"name":"echo","description":"...","risk":"low","needs_confirmation":false,"expect":"...","timeout_ms":10000,"retries":0,"undoable":false,
 "parameters":{"type":"object","properties":{"text":{"type":"string","description":"...","maxLength":200}},"required":["text"],"additionalProperties":false}}
```

## Running a tool (Step 1.2)
`ToolRunner.run(registry, call, approver)` is the small runner behind the Run buttons on the Tools screen: it validates the call, asks the
**risk gate** (below), runs the tool with its own timeout, and measures the time in ms.
A tool that throws or hangs becomes a normal failure, never a crash. The time shown is how long Savah took to ask Android to open the
app, not how long the app takes to appear (the Verifier in Step 1.4 checks that the app really came to the front).

How `open_app` finds an app (`AppResolver`): exact package, then exact name, then a name that starts with the text, then a name that
contains it. Case, accents and spaces do not matter. If two apps fit (for example two called "Files"), nothing opens and the message
lists the packages. Only apps with a launcher icon are visible (the manifest `queries` entry).

## The risk gate (Step 1.3)
Code: `tools/RiskGate.kt` (the gate, `Approver`, `ConfirmationRequest`), used by `ToolRunner`. Dialog: `ui/ToolsScreen.kt`.

1. Low and medium tools run without asking. A **high** tool first calls the `Approver` (the dialog) with the checked call: tool, risk, values, expected result.
2. Only a clear **yes** runs it. A "no", closing the box, a crash while asking, no answer in 60 seconds, or the screen going away all mean it does **not** run
   (fail-closed). The default approver is `Approver.DenyAll`, so any code that does not pass one can never run a high-risk tool.
3. A yes is never remembered: the next call asks again. An invalid call is rejected before anyone is asked.
4. **No side door:** `ToolRunner` is the only place that calls `execute` on a tool. `tools/tool-checks` fails if another file that uses the tools package does.
5. Results: `Declined` (you said no, no answer, could not ask) or `Done` (it ran). Both are written to the Dev Console log.

Try it: Developer > Tools > Check a call, paste `{"tool": "test_dangerous", "args": {"label": "x"}}`, tap Run. `test_dangerous` still does nothing even after a yes.

## Not built yet
The executor with retry and the verifier (1.4) and the action log (1.5).
