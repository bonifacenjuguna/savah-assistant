# Flow Debugger (v0.0.4)

The Flow Debugger runs a flow one step at a time so you can see what it does, why it stops, and what to change. Open a flow in
the editor and tap **Debug** in the bottom bar.

## Three ways to run

| Mode | What happens | Touches the phone? |
|---|---|---|
| **Simulation** | The flow runs against a pretend screen you choose (everything there, nothing there, slow, accessibility lost, wrong app in front, flaky). Time is virtual: a 30 second wait finishes at once but is still counted, so "would this time out?" is answered truthfully. | No. It does not use the Automation Engine and writes nothing to run history. |
| **Observe** | Reads and conditions use the real screen. Clicks, scrolls, launches, screenshots and messages are only described ("would click Confirm"). | Looks only. |
| **On device** | Runs for real, one step at a time. | Yes, with the safeguards below. |

All three walk the same interpreter code that normal runs use, so what you debug is what runs.

## Controls

- **Continue**, **Step over**, **Pause** (stops before the next step; a step already running finishes first), **Stop**.
- **Skip step** and **Go Yes / Go No** at a stop, to try a different path without editing the flow.
- **Run to** a chosen step, and the same controls on the status pill, so you can drive a session while the other app is in front.
- A session starts stopped before the first step, so you can bring the target app forward.

## Breakpoints

Tap the dot on a step (or the bug icon over a selected node on the Canvas). Besides step breakpoints you can stop:
when any step fails, before a risky tap (words like pay, delete, send), at every condition, and just after a named variable changes
(a watchpoint). A breakpoint can carry a condition (`n > 3`), run only every Nth visit, fire once, or be a **log point**
that writes a line to the trace and never stops. Breakpoints are saved per flow, encrypted, and do nothing for flows that start by themselves.

## Variable Inspector and Watch Expressions

Every variable shows where it came from (typed in the flow, read from the screen, worked out, set by you), its type, and its changes.
At a stop you can set a value by hand for this session. Watch expressions follow the flow's own variable rules: `n + 1`, `price contains USD`,
`n >= 3`, `len(name)`, `isset(x)`; they update at each stop and mark what changed.

## Execution Trace

A timeline of every step, condition, stop, skip, edit and failure with times (paused time left out). Share it as text:
values are never included and flow names are replaced when you share.

## Failure Inspector

A failing step stops (instead of ending the flow) and the inspector names the likely cause, says what Savah saw, and offers fixes:
the closest label on screen, a longer wait, a check before the step. Fixes change the flow in the editor (undoable) and never the running session.
You can **Retry** after fixing the screen, or **Skip** the step and carry on.

## Replay and Explore

- **Replay** forces the same condition answers and step results as a past run, in the pretend screen. Sources: the debugger's own
  recordings and reconstructions from run history, including runs that started by themselves. If the flow has changed, the replay says where it stopped matching.
- **Explore all paths** lists every route through the flow, the best and worst case time of each, steps that can never run, whether the slowest path can
  outlast the timeout, what each failing step would do, and the result of running each path in simulation.

## Safeguards

- A session exists only because you started it. Flows started by a schedule, trigger or rule never stop at a breakpoint.
- On device, a step with a risky word stops first with a warning; stepping on while another app is in front asks once.
- A stopped session nobody touches ends itself (5 minutes by default), so it never holds the engine. Emergency stop works as always.
- It works on a copy of the flow taken at the start. Protected flows ask for your fingerprint or screen lock before a device or observe session.
- Time spent stopped does not count toward the flow's timeout.
- Only one session at a time, and it takes the engine like any run does.

## Privacy

Text read from the screen is *tainted*: it, and anything built from it, is masked (`•••••`) until you tap the eye, stays in memory, and is never written to a
recording, the trace, an export or the run history. Password fields are never read. Recordings store only values you typed into the flow; they are encrypted
(at most 5 per flow, 25 overall). On-device debug runs appear in run history as "Debug · …", are left out of the AAI summaries, and a run you stopped is not recorded.
