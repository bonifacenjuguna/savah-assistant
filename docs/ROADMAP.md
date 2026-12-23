# Savah Roadmap: Build Visible, Catch Errors Early

> ## 🟢 0.0.25-beta.1: accuracy exam built, waiting for your check (S140 to S143). Then Step 6.3.

> ## ✅ 2026-12-23: 0.0.24-beta.1 confirmed by the owner, everything passed (Step 6.2 done). Leftovers stay open. ➡️ Next: Step 6.3 LocalLlmBrain, ready, not started.

> ## ✅ 2026-12-23: 0.0.23-beta.1 confirmed by the owner, everything passed. Leftovers stay open.

> ## ✅ Confirmed by the owner (2026-12-23): 0.0.22-beta.2 (Step 6.1b complete), everything passed. ➡️ Next: UI/UX changes and fixes, then Step 6.2.


> Rule of this roadmap: **every step ends with something you can see or run**, and **every step has a check that catches errors before the next step begins**.
> Durations are rough estimates for a solo developer. Adjust freely; the order matters more than the dates.

---

## Progress (updated with every commit)

Legend: ✅ done and verified · 🟢 built, quality gate passes · 🔲 your check on the phone is still to do · ⏳ not started · ⚠️ partly done

> ## ➡️ NOW: 6.3 LocalLlmBrain (ready, not started)
> Done last: 6.2 ✅

**Current version: 0.0.25-beta.1** 🟢 (waiting for your check). **2026-12-23: the owner confirmed everything built up to 0.0.21-beta.2 passed: quality gates and phone checks, including every earlier tap listed as still to do (N1 to N10, S41 to S99).** This replaces any older "waiting", 🔲 or "still to do" note about them. Open: detekt and ktlint (not added yet); accuracy and OCR scores were not written down.

### Integration phase (added 2026-12-22, before 4.1)

| Step | What | Status |
|---|---|---|
| 4.0a | Plan pages on Home | ✅ |
| 4.0b | One engine: "Run tool" flow step, answers into variables, high risk refused | ✅ |
| 4.0c | One look: shared UI parts, search finds tasks and notes, tool actions in Activity | ✅ |
| 4.0d | One backup: tasks, notes, reminders | ✅ |
| 4.0e | 44 more tools (phone, planner, maths, text) | ✅ quality gates and phone taps passed |

4.1 + 4.2 are postponed by the owner. 4.1 must reuse the flow engine's click and scroll, not add a second way.


| Step | Status | Notes |
|---|---|---|
| 0.1 Project skeleton | ✅ | Builds and installs on the phone (Android 13). Version 0.0.1-beta.1. About shows the version (confirmed). |
| 0.2 Quality gates | ⚠️ | ✅ Lint (0 errors), unit tests (609), Python reference checks, repo checks, `-SelfTest`, StrictMode, LeakCanary, one entry point `scripts/quality.*`. **Missing:** detekt and ktlint. |
| 0.3 Dev Console | ✅ | Built and confirmed by the owner (smoke test #4 to #7: log line, handled error, rotation, crash survives restart). |
| 0.4 ADB setup + Privilege Status | ✅ | Script verified on Android 13: 24 actions ok, 0 failed, 20 verified ok. Screen confirmed by the owner (smoke test #3, #8, #9). |
| Quality system (new) | ✅ | `quality.*` auto-runs every `tools/*-checks/run_checks.py`; `-Fast`, `-List`, `-SelfTest`, `-Device`; `docs/SMOKE_TEST.md`; repo checks keep versions, scripts and privacy rules consistent. |
| Handoff system (new) | ✅ | `docs/HANDOFF.md` and `docs/BUILD_PLAYBOOK.md` let a new chat continue without memory. |
| 1.1 Tool contract | ✅ | Built in 0.0.1-beta.2, gate passes, phone check done. Also fixed: Dev Console lines are coloured by level. |
| 1.2 `open_app` | ✅ | Built in 0.0.2-beta.1, gate passes, phone taps #17 to #20 confirmed. |
| UI fixes (0.0.2-beta.2) | ✅ | Old A/V splash logo removed (it was a night-mode leftover), Dev Console moved into **Developer** (tabs Console, Events, Status, Tools), full-height log, event log scrolls, menu scrolls as one page. Confirmed (smoke test #21 to #25). |
| 1.3 Validator + risk gate | ✅ | Built in 0.0.3-beta.1 (Day 4). High-risk tools ask in a dialog; no answer or a "no" runs nothing; only `ToolRunner` may execute a tool (checked). Also fixed: trailing text after a call, Tools buttons, drawer switch text, StrictMode disk read. Phone check: smoke test #26 to #31. |
| 1.4 Executor + verifier | ✅ | Built in 0.0.4-beta.1 (Day 5). Retries (never for high risk), outcome check (`open_app` checks the app is in front), trace `proposed -> approved -> executed -> verified -> reported`. Confirmed by the owner: smoke test #32 to #37, plus #38 to #40 (Accessibility keeper fix) and #41 (splash logo fix). |
| 1.5 Action log + replay | ✅ | Built in 0.0.5-beta.1 (Day 6). Every run is saved (since 0.0.7-beta.1 in the database, before that in a small private file), Developer > History lists it with a Replay button, and a replay goes through the runner and the risk gate again (a high-risk action asks again) and says SAME or DIFFERENT. Confirmed by the owner: smoke test #42 to #49. |
| 1.6 Leak Watch | ✅ | Done and confirmed by the owner (quality gates and phone taps #50 to #55). Built in 0.0.6-beta.1 (Day 7). Debug builds only. A destroyed screen or service that is still in memory after 5 seconds is an amber line in Developer > Console and is counted in Developer > Status. LeakCanary untouched. Phone check: smoke test #50 to #55. |
| 2.1 Database + migrations | ✅ | Built in 0.0.7-beta.1 (Day 8), done: all gates passed on the owner's PC. Phone checks confirmed by the owner (2026-12-21). Room database `savah.db` (tables tasks, notes, reminders, action_log), the old `action_log.jsonl` moved into it once, **Menu > Plan > Tasks**, `tools/db-checks`, `docs/DATABASE.md`. Honest gap: Room's real migration test is not in the gate (needs an emulator). |
| 2.2 Task and note tools | ✅ | Built in 0.0.8-beta.1 (Day 9), done: all gates passed on the owner's PC Phone checks confirmed by the owner (2026-12-21).. Tools `create_task`, `update_task`, `create_note` (medium) and `search_notes` (low); a due time in the past, an empty title and a second open task with the same title are refused (`allow_duplicate` overrides the last one); new **Menu > Plan > Notes** screen with search. 84 new unit tests, a new tool check. Phone checks confirmed by the owner (2026-12-21). |
| 2.3 Reminders and alarms | ✅ | Built in 0.0.9-beta.1 and 0.0.9-beta.2: `set_reminder`, alarms, Menu > Plan > Reminders. Confirmed by the owner. |
| 2.4 Calendar | ✅ | Built in 0.0.10-beta.1, all gates passed; create_event verified on the phone (C3, C6). Tools `create_event` (medium) and `list_events` (low), Calendar permission, events read back after adding. |
| 2.5 Daily plan view | ✅ | Built in 0.0.10-beta.1, all gates passed; Today page confirmed on the phone (D1). Menu > Plan > Today merges events, tasks and reminders; overlaps and busy days are marked; an empty day is handled. |
| 3.1 Privilege manager | ✅ | Built in 0.0.11-beta.1, confirmed by the owner. |
| 3.2 Screen reading | ✅ | Built in 0.0.11-beta.1, `read_screen`, confirmed by the owner. |
| 3.3 Shizuku | ✅ | Built in 0.0.12-beta.1, confirmed by the owner. |
| 4.1 + 4.2 | ✅ | Built in 0.0.15-beta.1, gates and phone taps passed. |
| UI/UX pass (0.0.23-beta.1) | ✅ | Confirmed: shorter Home, menu groups, New reminder, task times, clear and remove ask first, friendly dates, search finds reminders. |
| 6.2 Model benchmark | ✅ | Confirmed (0.0.24-beta.1): Model test page. |
| 6.2b Accuracy exam | 🟢 | Built (0.0.25-beta.1), waiting for your check. |
| 6.3 LocalLlmBrain | ⚠️ | Ready to start. |
| 4.3 to 8.x | ⏳ | See the combined build plan below. |

### Combined build plan (decided 2026-12-21)

The remaining steps are built in this order. This replaces the one-step-per-day numbering; the details of each step stay below.

| Build | Steps | Status |
|---|---|---|
| 1 | 2.4 + 2.5 Calendar, daily plan | ✅ Done in 0.0.10-beta.1 |
| 2 | 3.1 + 3.2 Privileges, screen reading | ✅ Done in 0.0.11-beta.1 |
| 3 | 3.3 Shizuku | ✅ Done in 0.0.12-beta.1 |
| 4 | 4.1 + 4.2 Screen tools, verify | ✅ Done in 0.0.15-beta.1 (phone taps passed) |
| 5 | 4.3 + 4.4 Vision, scenarios | ✅ done (S57 ✅ S60 ✅). OCR accuracy not recorded yet |
| 6 | 5.1 + 6.1 Command rules, brain | ✅ |
| 7 | 5.2 Speech-to-text | ✅ 0.0.18-beta.1, gates passed |
| 7b | 5.2b Speech accuracy | ✅ 0.0.19-beta.1, gates passed |
| 7c | 5.2c Learning, recording controls | ✅ 0.0.20-beta.1, checks passed |
| 8 | 5.3 + 5.4 Voice in and out | ✅ 0.0.21-beta.1 and beta.2: gates and phone checks passed (owner) |
| 8b | 6.1b Smarter understanding, no AI | ✅ 0.0.22-beta.1 and beta.2: passed (owner) |
| 9 | 6.2 Model benchmark | ✅ |
| 10 | 6.3 Local AI | ⏳ |
| 11 | 6.4 Agent loop | ⏳ |
| 12 | 7.1 + 7.2 Watchdog, safe mode | ⏳ |
| 13 | 7.3 Undo, dry run | ⏳ |
| 14 | 7.4 + 7.5 Context, backup | ⏳ |
| 15 | 8.1 + 8.2 Measure, speed up | ⏳ |
| 16 | 8.3 + 8.4 Battery, stress | ⏳ |

Parked for later: 3.4 Device Owner, 6.5 second model.


### The quality system (the entry point for everything)

`scripts\quality.ps1` (Windows) or `scripts/quality.sh` is the **only command you need to remember**. It runs every check and prints one pass/fail table.

| You run | What it does | Time |
|---|---|---|
| `quality.ps1 -Fast` | Unit tests, Python checks, script syntax (no Lint) | about 3 min |
| `quality.ps1` | Everything in the table below | about 6 min |
| `quality.ps1 -Device` | Everything, then builds, installs on the phone, verifies privileges and prints the smoke test | about 12 min |
| `quality.ps1 -List` | Shows what would run, runs nothing | instant |
| `quality.ps1 -SelfTest` | Proves the gate fails on a deliberately bad line | about 1 min |

| Gate | Catches |
|---|---|
| Unit tests (JUnit) | Logic mistakes in Kotlin |
| Android Lint | Crashes on older Android, bad API use, Compose mistakes |
| Every `tools/*-checks/run_checks.py` | Anything written in Python: formats, schedules, rules, repo hygiene |
| Script syntax | A broken `.ps1` or `.sh` before you run it |
| `-Device` only: build, install, privilege verify | Things that only fail on a real phone |

**The Python checks keep growing, and the entry point never changes.** To add a check, either append a function to `tools/repo-checks/run_checks.py`,
or create a new folder `tools/<anything>-checks/` with a `run_checks.py` that prints `PASS`/`FAIL` lines and exits non-zero on failure.
`quality.*` finds it by itself on the next run. Add a check whenever a real mistake gets past the existing ones, not "just in case".
Each build also extends `docs/SMOKE_TEST.md` when it adds something only visible on the phone (see `docs/BUILD_PLAYBOOK.md`).

---

## Starting point

Phase 0 begins from **Savah v0.0.0-base** (see `Savah-v0.0.0-base.zip`), which already builds an engine for phone control. So Phase 0 is
"get the base building and running on your phone, then add the quality gates and Dev Console"; Phases 1 and 4 wrap and extend the existing engine
instead of writing it from scratch. The ADB setup scripts are in the project's `scripts/` folder.

---

## How to use this roadmap

Each step has three parts:

- **Build**: what to make
- **See it**: the visible result that proves it works
- **Catch errors**: the specific check that must pass before moving on

If "Catch errors" fails, fix it before continuing. Never stack new work on an unverified step.

---

## Permanent Error-Catching Toolkit (set up in Phase 0, used forever)

| Tool | Catches |
|---|---|
| Android Lint + detekt + ktlint | Code smells, bugs, style drift |
| Unit tests (JUnit) | Logic errors in validator, router, tools |
| StrictMode (debug builds) | Main-thread disk/network, leaks |
| LeakCanary | Memory leaks |
| In-app **Dev Console** | Live action log, latency, last errors, privilege status |
| Crash/exception log saved to file | Errors that happen when you are not watching |
| `FakeBrain` scenario tests | Whole task flows without any AI |
| Action-log replay | Reproduces bugs exactly |
| Benchmark script | Speed regressions |
| Git: one commit per working step | Easy rollback when something breaks |

---

## Phase 0: Foundation (Days 1-2)

**Goal: a running app on your phone on day one.**

### Step 0.1: Project skeleton (Day 1)
- **Status**: ✅ done. Builds and runs on the phone. ✅ Confirmed :#1 and #2 (launch, About shows 0.0.1-beta.1).
- **Build**: open the Savah v0.0.0-base project in Android Studio, build it, install it on your phone.
- **See it**: the app opens to its home screen; About shows "Savah", version 0.0.0-base, device model and Android version.
- **Catch errors**: clean build from scratch succeeds; app launches without crashes.

### Step 0.2: Quality gates (Day 1)
- **Status**: ⚠️ Lint, unit tests, StrictMode, LeakCanary, the repo checks and the gate script are in and passing. detekt and ktlint are deliberately **not** added yet: they could not be test-built together with Kotlin 2.0.20 and the Compose plugin in the environment this step was written in, and a broken Gradle sync would block your first build. Add them as the first task after the first successful build (`io.gitlab.arturbosch.detekt` and `org.jlleitschuh.gradle.ktlint`, pinned to versions that support Kotlin 2.0.x), then tick this step fully.
- **How**: `scripts\quality.ps1` (Windows) or `scripts/quality.sh`. Prove the gate works with `-SelfTest` / `--self-test`. StrictMode problems appear in the Dev Console as `W/StrictMode`; LeakCanary shows its own notification in debug builds.
- **Build**: add Lint, detekt, ktlint, StrictMode (debug), LeakCanary, and a script that runs them all.
- **See it**: one command prints a pass/fail report.
- **Catch errors**: the script fails if you deliberately add a bad line (prove the gate works).

### Step 0.3: Dev Console screen (Day 1)
- **Status**: ✅ built, gate passes. ✅ Confirmed (smoke test #4 to #7): rotate the phone (lines stay), tap "Handled error" and "Throw unhandled crash (test)", reopen the app, and confirm the crash card and the log line are there.
- **Where**: Menu > More > Developer > Console, or `adb shell am start -n savah.assistant/.ui.MainActivity --es screen console` (opens Developer).
- **Build**: a screen with a scrolling log view and a button "Add test log line".
- **See it**: log lines appear live and survive rotation.
- **Catch errors**: unhandled exceptions are caught and shown in this console and written to a file.

### Step 0.4: ADB setup script (Day 2)
- **Status**: ✅ script verified on Android 13 (24 ok, 0 failed, 20 verified). ✅ Privilege Status screen built. The script reads every grant back from the phone (`[9] VERIFY`) and has `-VerifyOnly`. ✅ Confirmed (smoke test #3, #8, #9): run it twice (must stay green), then `adb shell pm revoke savah.assistant android.permission.READ_LOGS` and confirm the row turns red in **Privilege Status** and `-VerifyOnly` reports `[FAIL] READ_LOGS`.
- **Where**: Menu > Your data and safety > Privilege Status, or `--es screen privilege`.
- **Build**: run `scripts/setup_adb.ps1` (or `scripts/setup_adb.sh`), which grants the Tier 1 permissions from the spec and prints which succeeded or failed. Add the matching service classes to the manifest first (see spec section 1b).
- **See it**: a **Privilege Status** screen in the app showing green/red for each permission.
- **Catch errors**: run the script twice (must be safe to repeat); revoke one permission manually and confirm the app shows red.

**Phase 0 is finished when every 🔲 above is ticked and detekt/ktlint are in.** Original definition: the app runs, you see privilege status, quality gates run, and the Dev Console shows errors.

---

## Phase 1: Action Engine (Days 3-7)

**Goal: the heart of the app (tools, validation, logging) working with no AI at all.**

### Step 1.1: Tool contract (Day 3)
- **Status**: ✅ done in 0.0.1-beta.2 (gate passed, phone check confirmed). Details: `docs/TOOLS.md`. Four built-in tools
  (`echo`, `get_time`, `log_note`, `test_dangerous`) prove the three risk levels. Running a tool comes in Step 1.2.
- **Where**: Developer > Tools > Registered tools (or the Tools chip in Console), or `--es screen tools`.
- **Build**: `Tool` interface, schema definition, registry, risk levels.
- **See it**: Dev Console lists all registered tools and their schemas.
- **Catch errors**: unit tests reject unknown tools and bad arguments.

### Step 1.2: First real tool, `open_app` (Day 3)
- **Status**: ✅ done in 0.0.2-beta.1 (gate passed, phone check confirmed).
- **Where**: Developer > Tools > Registered tools > "Open an app".
- **Build**: launch any installed app by name or package.
- **See it**: type "Chrome" into a debug box and tap Run; Chrome opens.
- **Catch errors**: unknown app name returns a clear error (not a crash); measure launch time and print it.

### Step 1.3: Validator + risk gate (Day 4)
- **Build**: validation pipeline, `low/medium/high` risk, confirmation dialog for high risk.
- **See it**: a test "dangerous" tool shows a confirmation popup.
- **Catch errors**: tests prove high-risk actions can never execute without confirmation.

### Step 1.4: Executor + verifier (Day 5)
- **Build**: runs actions with timeout and retry, then checks the expected outcome (e.g., foreground app changed).
- **See it**: log shows `proposed -> approved -> executed -> verified`.
- **Catch errors**: simulate a failure; log shows `failed -> retried -> reported`.

### Step 1.5: Action log + replay (Day 6)
- **Build**: save every action to the database; add a replay button.
- **See it**: Dev Console history list, with a "replay" button per entry.
- **Catch errors**: replaying a log produces the same results (or clearly shows differences).

### Step 1.6: Leak Watch (Day 7, added after Step 1.2)
- **Status**: ✅ done and confirmed by the owner (0.0.6-beta.1; code `core/LeakWatch.kt`, tests `LeakWatcherTest`, checks `tools/leak-checks`, smoke test #50 to #55).
- **Why**: LeakCanary (the separate "Leaks" icon on debug builds) stays exactly as it is. Leak Watch is Savah's own small watcher, so leaks show up in the
  Developer page without opening another icon. LeakCanary can be removed at any time by deleting its one `debugImplementation` line in
  `app/build.gradle.kts` (see `HANDOFF.md`); Leak Watch keeps working on its own.
- **Build**: a watcher (debug builds) that keeps weak references to every screen and service that was just destroyed. After a short wait and a garbage
  collection, anything still alive is reported as an amber line in Developer > Console and counted in Developer > Status.
- **See it**: open and close a few screens; the Console shows "Leak Watch: nothing leaked", or an amber line naming the class that stayed in memory.
- **Catch errors**: unit tests with pretend objects: a held object is reported, a released one is not, nothing is reported before the wait is over.

**Phase 1 done when**: you can run actions by hand, see the full pipeline in the log, and tests cover validation.

---

## Phase 2: Local Data (Days 8-13)

**Goal: the useful parts (tasks, notes, calendar, reminders) work offline.**

### Step 2.1: Database + migrations (Day 8)
- **Build**: Room database for tasks, notes, reminders.
- **See it**: add and list tasks in a simple screen.
- **Catch errors**: migration test (change schema, confirm old data survives).
- **Status**: ✅ done in 0.0.7-beta.1 (all gates passed on the owner's PC). Phone checks confirmed by the owner (2026-12-21). In the gate: `tools/db-checks` (a table changed without a version bump, a missing `Migration`, a missing or changed schema file, a destructive fallback) and unit tests for the rules, the repository and the move of the old action log. **Honest gap:** Room's own `MigrationTestHelper` (real SQLite, old data into new schema) needs a device or emulator run that would wipe the owner's app data, so it is not in `quality.ps1`; run it on an emulator when the first real migration exists. See `docs/DATABASE.md`.

### Step 2.2: Task and note tools (Day 9)
- **Build**: `create_task`, `update_task`, `create_note`, `search_notes` as registered tools.
- **See it**: run them from the debug box; data appears on the screens.
- **Catch errors**: unit tests for edge cases (empty title, past due date, duplicate).
- **Status**: ✅ done in 0.0.8-beta.1 (all gates passed on the owner's PC). Phone checks confirmed by the owner (2026-12-21). Decisions: a due time in the past is refused (a date alone means 23:59 that day, so today is fine); `create_task` refuses a second *open* task with the same title unless `allow_duplicate` is true (the Tasks screen still allows it); `create_task`, `update_task`, `create_note` are medium risk, `search_notes` low. See `docs/TOOLS.md`.

### Step 2.3: Reminders and alarms (Days 10-11)
- **Status**: ✅ done in 0.0.9-beta.2, confirmed by the owner.
- **Build**: exact alarms and notifications for reminders.
- **See it**: create a reminder for 1 minute from now; notification fires.
- **Catch errors**: reboot the phone and confirm reminders are restored; test with battery saver on.

### Step 2.4: Calendar (Day 12)
- **Build**: read/write the system calendar, `create_event`.
- **See it**: event created by the app appears in the phone's calendar app.
- **Catch errors**: handle permission denied and missing calendar gracefully.

### Step 2.5: Daily plan view (Day 13)
- **Build**: one screen merging today's tasks, events, reminders.
- **See it**: a clean "Today" screen.
- **Catch errors**: test with empty day, overloaded day, overlapping events.

**Phase 2 done when**: all productivity features work offline and survive reboot.

---

## Phase 3: Privilege Layer (Days 14-19)

**Goal: unlock the strong capabilities, safely.**

### Step 3.1: Privilege manager (Day 14)
- **Build**: detects tiers 0-4 and each capability's best mechanism.
- **See it**: Privilege Status screen with live tier info.
- **Catch errors**: unit tests with mocked tier availability; confirm fallback order.

### Step 3.2: Accessibility Service (Days 15-16)
- **Build**: service enabled automatically via `WRITE_SECURE_SETTINGS`; `read_screen` returns a structured tree.
- **See it**: open any app, press "Read screen" and see the element tree in the console.
- **Catch errors**: test on 3+ different apps (including one with a weak tree); confirm service reconnects after being killed.

### Step 3.3: Shizuku integration (Days 17-18)
- **Build**: connect to Shizuku; run safe commands (`input`, `am start`, `settings get`).
- **See it**: a console panel showing command output.
- **Catch errors**: handle Shizuku not running; confirm fallback to Accessibility.

### Step 3.4: Device Owner (Day 19, optional, do this on a spare or reset phone first)
- **Build**: admin receiver, a few safe policies (e.g., suspend/unsuspend a harmless app).
- **See it**: suspend a test app, then restore it.
- **Catch errors**: **test the removal path first**: confirm you can remove admin via ADB before trusting it on your main device.

**Phase 3 done when**: the app knows which privileges it has and can use the best one with a safe fallback.

---

## Phase 4: Phone Control (Days 20-26)

**Goal: reliable screen and app control, still with no AI.**

### Step 4.1: Screen tools (Days 20-21)
- **Status**: ✅ built in 0.0.15-beta.1, gates and phone taps passed. See `docs/TOOLS.md`.
- **Build**: `find_element`, `tap`, `type_text`, `scroll`, `press_key`, `wait_for`.
- **See it**: a scripted test that opens a settings screen and toggles a harmless switch.
- **Catch errors**: run each tool 50 times and record success rate; failures show in the console.

### Step 4.2: Observe-act-verify loop (Days 22-23)
- **Status**: ✅ built in 0.0.15-beta.1, gates and phone taps passed. See `docs/TOOLS.md`.
- **Build**: after each action, re-read the screen and verify the expected change.
- **See it**: log shows the "before/after" for each step.
- **Catch errors**: break the expected state on purpose; the loop must detect it and stop, not continue blindly.

### Step 4.3: Fallback vision (Days 24-25)
- **Status**: ✅ built in 0.0.16-beta.1, gates passed; S57 ✅. Accuracy is not recorded yet.
- **Build**: screenshot + on-device OCR when the accessibility tree is empty.
- **See it**: read text from an app that hides its tree.
- **Catch errors**: compare OCR result against known text; record accuracy.

### Step 4.4: Scripted scenarios (Day 26)
- **Status**: ✅ done in 0.0.16-beta.2 (gates passed, S60 ✅). Toggle-setting and notification scenarios still to add.
- **Build**: 10 "golden scenarios" (e.g., open app, search, toggle setting, read notification) as automated tests.
- **See it**: one button runs all scenarios and shows a pass/fail table.
- **Catch errors**: this table becomes your regression suite for the rest of the project.

**Phase 4 done when**: scenarios pass reliably (target above 95%) without any AI involved.

---

## Phase 5: Voice and Fast Path (Days 27-32)

**Goal: speak a command and see it happen quickly.**

### Step 5.1: Rule-based router (Days 27-28)
- **Build**: pattern matching for common commands ("open X", "remind me to X at Y", "add task X").
- **See it**: type a sentence, see the matched tool and arguments instantly.
- **Catch errors**: test table of 50 phrases (including typos and variations); track match accuracy.

### Step 5.2: Speech-to-text (Days 29-30)
- **Status**: ✅ 0.0.18-beta.1, gates passed (owner). Word accuracy and delay are recorded on the Voice page (taps S62 to S68).
- **Build**: offline speech with Vosk first (switch to Whisper later if accuracy is not enough).
- **See it**: press mic, speak, see the transcript.
- **Catch errors**: test in quiet and noisy rooms; record word accuracy and latency.

### Step 5.2b: Better speech accuracy (next)
- **Status**: ✅ 0.0.19-beta.1, gates passed. Items 1 to 6, 9, 10 (app names) and 12 are in; 7, 8, 11 are not. Problem: accent and pronunciation make words come out wrong.
- **Main rule**: do not replace the model. Build the improvements as a layer of Savah's own, between the speech engine and the command rules, so it keeps working (and keeps what it learned) if the model is replaced later. Features that need the engine (items 7 and 8) are optional extras of the engine, so the rest never depends on Vosk.

**Build first**
1. Fix: split commands said without "and" (seen on the phone: "open chrome remind me to call my mom at 5 pm" became one app name). Split before words like "remind me" or "set a timer", without breaking titles.
2. Owner's idea, real-time autocorrect: fix words while they appear, and again when the sentence ends.
3. Owner's idea, a dictionary inside the app: tap a wrong word, type the right one, Savah remembers "when I hear X, I mean Y". Add, edit and delete entries; also phrases, names and Swahili or Sheng words.
4. Sounds-like matching against installed app names, task titles and command words.
5. Every correction is shown and can be undone. Nothing runs without a tap.

**Then**
6. "Teach my voice": read about 15 sentences; Savah suggests dictionary entries from its mistakes.
7. Second guesses: ask the engine for several guesses and pick the one that makes sense as a command.
8. Command mode: tell the engine which phrases to expect. Keep free dictation separate, because it can force other speech into a command. Words the model does not know cannot be added this way.

**More ideas**
9. Underline words the engine was unsure of, so they are quick to fix.
10. "Did you mean ...?" with one tap when two readings are close.
11. A hint when the voice is too quiet or the room too noisy, and a setting for how long a pause ends the sentence.
12. Your own sentences in the accuracy test, and scores before and after corrections, labelled with the model name, so a new model can be compared fairly.

- **Deep integration**: tools for the dictionary (usable in flows), a page built from the shared parts, found by search, shown in Activity, included in backup.
- **Catch errors**: unit tests for every correction rule, including words that must NOT change; record accuracy before and after. Before building, record the test a few times in a quiet and a noisy room.

### Step 5.3: Voice to action (Day 31)
- **Status**: ✅ done, confirmed by the owner (0.0.21-beta.2).
- **Build**: transcript -> router -> validator -> executor.
- **See it**: say "open Chrome"; Chrome opens.
- **Catch errors**: measure end-to-end time (target: fast path under 100 ms after transcript).

### Step 5.4: Spoken feedback (Day 32)
- **Status**: ✅ done, confirmed by the owner (0.0.21-beta.2).
- **Build**: text-to-speech confirmations and questions.
- **See it**: the app says what it did.
- **Catch errors**: make sure it never speaks over itself or loops.

**Phase 5 done when**: you can control the phone by voice for basic commands, fully offline.

---

## Phase 6: The AI Brain (Days 33-41)

**Goal: add the local model without making anything slower or less safe.**

### Step 6.1: Brain interface + FakeBrain (Day 33)
- **Build**: `Brain` interface, `RuleBrain`, `FakeBrain`.
- **See it**: pick the active brain from a dropdown in the console.
- **Catch errors**: the same scenarios pass with `FakeBrain` and `RuleBrain` (proves the contract works).

### Step 6.2: Model benchmark (Days 34-35)
- **Build**: a simple benchmark screen that loads a model (start with Gemma 4 E2B via LiteRT-LM) and measures load time, first-token time, tokens/sec, RAM.
- **See it**: a results table for each model you try.
- **Catch errors**: **this decides your real targets.** If numbers are too slow, try a smaller model or GPU/NPU backend before building more.

### Step 6.3: LocalLlmBrain (Days 36-38)
- **Build**: prompt builder (tool list + state), strict JSON output, parser, one retry on bad output.
- **See it**: type "open Chrome and search for weather" and watch the proposed actions in the console.
- **Catch errors**: run 100 sample prompts; measure valid-JSON rate and correct-tool rate. Record it as your accuracy baseline.

### Step 6.4: Agent loop (Days 39-40)
- **Build**: multi-step loop with step budget, time budget, and verification after each action.
- **See it**: a multi-step task completes with a readable step-by-step log.
- **Catch errors**: test failure cases (app missing, element not found, model output nonsense); the loop must stop cleanly.

### Step 6.5: Swap test (Day 41)
- **Build**: add a second model adapter (e.g., E4B or another).
- **See it**: switch models from the dropdown without changing any other code.
- **Catch errors**: run the same 100 prompts on both and compare accuracy and speed.

**Phase 6 done when**: the AI works behind the interface, is measurably accurate, and is truly swappable.

---

## Phase 7: Reliability and Strength (Days 42-49)

**Goal: it keeps working when things go wrong.**

### Step 7.1: Foreground service + watchdog (Days 42-43)
- **Build**: stable background service; watchdog restarts brain, accessibility link, and listeners.
- **See it**: kill components manually; watch them recover in the console.
- **Catch errors**: leave it running overnight; check the log for gaps or crashes.

### Step 7.2: Safe mode + kill switch (Day 44)
- **Build**: crash-loop detection, drop to `RuleBrain`, persistent notification kill button.
- **See it**: trigger repeated crashes on purpose; app enters safe mode.
- **Catch errors**: confirm the kill switch stops an in-progress task within one second.

### Step 7.3: Undo and dry-run (Days 45-46)
- **Build**: undo for reversible tools; dry-run mode that shows planned actions without doing them.
- **See it**: toggle dry-run and run a task; nothing changes but the plan is shown.
- **Catch errors**: verify no tool performs side effects in dry-run (test every tool).

### Step 7.4: Notifications + context (Days 47-48)
- **Build**: notification listener, usage stats, filtered context for the Brain.
- **See it**: a live feed of notifications and usage in the console.
- **Catch errors**: make sure sensitive content is never logged where it should not be.

### Step 7.5: Backup and export (Day 49)
- **Build**: automatic database backup and manual export.
- **See it**: a backup file appears; restore it on a fresh install.
- **Catch errors**: restore test must reproduce all data.

**Phase 7 done when**: failures are survivable, visible, and reversible.

---

## Phase 8: Speed and Hardening (Days 50-57)

**Goal: measure, optimize, stress-test.**

### Step 8.1: Benchmark suite (Days 50-51)
- **Build**: automated measurements for every target in the spec.
- **See it**: a report with numbers vs targets.
- **Catch errors**: store each report; any regression against the last one is flagged.

### Step 8.2: Optimize hot paths (Days 52-54)
- **Build**: improve the slowest items (model warm-up, screen reads, DB queries, startup).
- **See it**: before/after numbers.
- **Catch errors**: golden scenarios still pass after every optimization.

### Step 8.3: Battery and memory (Days 55-56)
- **Build**: measure idle and active battery drain and RAM; tune background behavior.
- **See it**: a 24-hour battery report.
- **Catch errors**: no memory growth over a long run (LeakCanary and a soak test).

### Step 8.4: Stress and chaos tests (Day 57)
- **Build**: random interruptions (calls, rotation, low battery, app updates, kill the service).
- **See it**: pass/fail table.
- **Catch errors**: every failure becomes a new regression test.

**Phase 8 done when**: the benchmark report meets your targets and a multi-day soak test is clean.

---

## Phase 9: Advanced Growth (ongoing)

Pick from this list based on what you actually use:

- Per-app profiles (known layouts for apps you use most)
- Learned routines and proactive suggestions
- Better speech (Whisper) and a wake word
- Multimodal input (screen + camera) with a vision-capable model
- Automation rules ("when X happens, do Y")
- Plugin system for new tools
- Optional remote brain for hard tasks, off by default

---

## Weekly Habit (keeps errors early)

1. Run the full quality gate and golden scenarios every time you finish a step.
2. Read the Dev Console error log once a day.
3. Commit working steps only; tag each phase when it is done.
4. Re-run the benchmark weekly after Phase 6.
5. Update the spec when a decision changes.

---

## Summary Timeline

| Phase | What you can show | Days |
|---|---|---|
| 0 Foundation | App + privilege status + dev console | 1-2 |
| 1 Action Engine | Run and log actions manually | 3-7 |
| 2 Local Data | Tasks, notes, reminders, calendar offline | 8-13 |
| 3 Privilege Layer | Accessibility, Shizuku, admin tiers | 14-19 |
| 4 Phone Control | Reliable scripted phone control | 20-26 |
| 5 Voice | Speak a command, it runs | 27-32 |
| 6 AI Brain | Local model drives the app, swappable | 33-41 |
| 7 Reliability | Watchdog, safe mode, undo, backup | 42-49 |
| 8 Hardening | Benchmarks, soak and chaos tests | 50-57 |
