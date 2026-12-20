# Handoff: read this first in a new chat

This file is the memory of the project. A new chat does not remember earlier chats, so everything it needs is here, in `ROADMAP.md`,
`PROJECT_SPEC.md`, `CHANGELOG.md` and `BUILD_PLAYBOOK.md`. **Update this file with every build.**

## The project in three lines
- **Savah** (package `savah.assistant`) is a personal Android assistant that can control the phone. The app owns every capability; an AI,
  later, can only call tools the app exposes (see `PROJECT_SPEC.md`).
- Built on a tested engine (accessibility, overlay, capture and OCR, triggers, scheduler, notification rules, scripts, backups, app lock).
- Built one roadmap step at a time (`ROADMAP.md`). Every step must end with something visible and a check that catches errors early.

## Where we are
- **Current version: 0.0.6-beta.1** (versionCode 9), **Step 1.6 built, waiting for the owner's check** (unit tests, Lint and the 10 leak checks not run yet by the owner).
  Phone taps #50 to #55 (in `SMOKE_TEST.md`). Steps 1.5 (0.0.5-beta.1, taps #42 to #49) and 1.4 (0.0.4-beta.1, taps #32 to #41, including the Accessibility keeper and the splash logo fix) are also still waiting for their phone taps.
- **Step 1.6 (Leak Watch, done in code, DEBUG BUILDS ONLY):** `core/LeakWatch.kt`. `LeakWatcher` is plain Kotlin (unit tested with pretend objects): `watch(obj, kind)` keeps only a weak reference and the class name;
  `check()` looks at everything whose 5 s wait is over, asks for one garbage collection, reports each object still alive once as a WARN line (amber in the Console, tag `LeakWatch`) and says
  `nothing leaked (n checked: ...)` when all were freed. `LeakWatch` (object) is the Android side: `Core.init` installs it behind `BuildConfig.DEBUG` (a release build installs nothing and every call does nothing),
  it hooks `onActivityDestroyed` for every screen, and the services call `LeakWatch.watch(this, "service")` in `onDestroy` (Overlay, Capture, Notification listener, Accessibility, and the Quick Settings tiles).
  Developer > Status > **Leak Watch** shows watched / freed / still in memory with Check now and Reset counts; the numbers are also in Copy diagnostics. Tests: `LeakWatcherTest` (18). Checks: `tools/leak-checks` (10).
  **If a new service is added it must call `LeakWatch.watch(this, "service")` in `onDestroy`** (the leak check fails when it does not). Not tested on a phone yet: the real garbage collector.
- **Step 1.5 (action log + replay, done in code):** `tools/ActionLog.kt`. `ToolRunner.run(..., recorder, replayOf)` tells an `ActionRecorder` about every run, whatever way it ended
  (`ok`, `failed`, `not verified`, `rejected`, `declined`). `ActionLog` keeps them in one text file, `filesDir/action_log.jsonl` (one JSON object per line, newest 200 kept, written through a side file,
  unreadable lines skipped). **Decision:** a small file now; Step 2.1 (Room) must read this file once and move it into the database. `ActionReplay.replay` parses the saved call and runs it through
  `ToolRunner` again (validation and the risk gate apply again: a high-risk replay asks again, default approver says no), then `ActionCompare` says SAME or lists the differences (result, message, check, steps; never the time).
  UI: Developer > **History** tab (`ui/ActionHistoryPanel.kt`: list, tap for the trace, Replay, Copy call, Copy all, Clear) and the confirmation box moved to `ui/ToolApproval.kt`, shared by Tools and History.
  Tests: `ActionLogTest`, `ActionReplayTest`. `tools/tool-checks` has 22 checks. The Developer tab bar uses the content version of `Tab` (no side padding) so five labels fit on a phone.
- Steps 1.1 to 1.3 are finished (tags v0.0.1-beta.2, v0.0.2-beta.1, v0.0.3-beta.1 once the owner tags it). Last confirmed gate result (0.0.3-beta.1): ALL GATES PASSED
  (unit tests, Lint, backup 18/18, schedule 43/43, notifications 45/45, repo 17/17, tools 10/10); the confirmation dialog and the trailing-text fix were confirmed on the phone
  in screenshots (2026-12-19).
- **Step 1.4 (executor, built in 0.0.4-beta.1, still to confirm):** `ToolRunner` retries (only retryable failures and timeouts, at most `spec.retries` up to 3, **never a high-risk tool**), then calls
  `Tool.verify` after a success (default "not checked"). `open_app.verify` checks the app is in front via `SavahAccessibilityService.activePackage()` (null when Accessibility
  is off, so "not checked"; do NOT use `Core.foregroundPackage`, it only follows apps the owner selected). Every run has a trace (`Execution.kt`, `RunReport.traceText()`),
  shown on the Tools screen and logged. New test tool `test_flaky`. Tests: `ExecutorTest`.
  Also in 0.0.4-beta.1: `accessibility/AccessibilityKeeper.kt` (Accessibility kept turning Off, probably after every reinstall). It switches the service back on at app start,
  after MY_PACKAGE_REPLACED and after boot, only if WRITE_SECURE_SETTINGS is granted and Developer > Status > "Keep Accessibility on" is on. The real cause was not proven:
  read the `Keeper` lines in the Console (they say whether it was off at that moment). It deliberately does NOT re-enable on service disconnect, so it never fights a manual switch-off.
  The splash logo has no white disc (`splash_logo*` are mark-only; light splash = dark mark, dark/AMOLED = white mark; `splash_logo_color` deleted; repo check keeps it that way).
- **Step 1.3 (risk gate):** `tools/RiskGate.kt`; high-risk tools run only after a clear yes. `ToolRunner.run(..., approver)` defaults to `Approver.DenyAll`.
- **Next step: Step 2.1, Database + migrations (Day 8)**: Room database for tasks, notes and reminders, a simple screen to add and list tasks, and a migration test.
  The action log file (`filesDir/action_log.jsonl`) must be read once and moved into the database (decided in Step 1.5). See `ROADMAP.md`.
- **Roadmap changed:** a new Step 1.6 "Leak Watch" (Day 7) was added, so every later day moved one day later (57 days in total). See `ROADMAP.md`.
- **Version naming:** use the playbook rule (a roadmap step bumps the patch number, a fix to a tagged build is `beta.2`) unless the owner names a version.
- Still open: detekt and ktlint (Step 0.2), and the Phase 0 phone checks in `SMOKE_TEST.md` if not yet confirmed.
- If `-Device` shows a red permission, run `.\scripts\setup_adb.ps1 -EnableAccessibility` (it grants them). If Android Lint stops with a Gradle
  `TimeoutException` while the PC is busy, run `.\gradlew.bat --stop` and repeat.

## Where things are in the app now
- **Developer** (Menu > More > Developer) has five tabs (Status now also has a **Leak Watch** section): **History** (Step 1.5, the saved actions with a Replay button; see below) and **Console** (the live app log, coloured by level, full height, chips for Add line / All levels /
  Handled error / Tools / Copy / Share / Clear / Crash test), **Events** (the engines' live event log, scrolls in its own box, last 200),
  **Status** (crash report, log settings, diagnostics, overlay, engine states) and **Tools** (the tool contract and a note on leaks).
  The old separate "Dev Console" menu entry is gone; `--es screen console` still works and opens Developer.
- The side menu scrolls as one page (title, master switch, pages, About).
- `Dest.CONSOLE` still exists in `MainActivity.kt` only so that old `--es screen console` commands keep working.

## Dev tools that can be removed (keep them removable)
- **LeakCanary** (the separate "Leaks" icon on debug builds, no internet, data stays on the phone): one line, `debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")`
  in `app/build.gradle.kts`. Delete it and the Leaks icon is gone; nothing in the app source uses it. The owner wants it kept for now (turn off
  "Dump heap automatically" on its About page to stop heap snapshots). Step 1.6 added Savah's own Leak Watch beside it.
- **Leak Watch** (debug only, Step 1.6): `core/LeakWatch.kt` plus one install line in `Core.init` (behind `BuildConfig.DEBUG`), one `LeakWatch.watch(this, "service")` line in each service's `onDestroy`,
  the Status section in `ui/MenuScreens.kt` and one line in `ui/Diagnostics.kt`. It never keeps a destroyed object alive (weak references only) and is independent of LeakCanary: remove either one without touching the other.
- **StrictMode** (debug only) lives in `core/DebugGates.kt`.

## What exists for tools (Step 1.1)
- Code: `app/src/main/java/savah/assistant/tools/` (`ToolModel.kt` spec, risk, results; `ToolValidation.kt` the rules; `ToolRegistry.kt` plus `Tools.get(context)`;
  `ToolSchema.kt` JSON text; `ToolCallParser.kt` JSON in (rejects trailing text), verdict text out; `BuiltInTools.kt`; `OpenAppTool.kt`, `AppResolver.kt`,
  `AppLauncher.kt` for `open_app`; `RiskGate.kt` the confirmation gate (Step 1.3); `Execution.kt` trace stages and verification results (Step 1.4); `ToolRunner.kt` the executor, the only caller of `execute`; `ActionLog.kt` the saved list, the comparison and the replay, Step 1.5). Screens: `ui/ToolsScreen.kt` (Dest.TOOLS), `ui/ActionHistoryPanel.kt` (Developer > History), `ui/ToolApproval.kt` (the one confirmation box). Tests use `FakeLauncher` (`ToolTestSupport.kt`).
- Docs: `docs/TOOLS.md`. Check: `tools/tool-checks/run_checks.py` keeps `BuiltInTools.kt` and `docs/TOOLS.md` in step.
- The Tools screen validates calls (Check) and runs them (Run) through `ToolRunner`. A high-risk call opens a confirmation dialog first (Step 1.3); the trace of each run is shown under the result (Step 1.4). Every run is also saved in the action log (Step 1.5).
- Dev Console colours: `core/LogLines.kt` decides the level of each line, `ui/DevConsoleScreen.kt` paints it.

## The owner's setup (do not ask again)
- Windows PC, **Windows PowerShell 5.1** (keep `.ps1` files ASCII only), Android Studio, Python 3.14 installed with `cryptography` and `tzdata`.
- Project folder: `C:\Users\Boniface\Desktop\GitHub\savah-assistant`
- adb folder: `C:\Users\Boniface\Desktop\tools\platform-tools` (adb is on PATH when run from there; the scripts in the project need adb on PATH).
- Phone: Android 13 (API 33), serial `1113955431006031`. minSdk 26, compileSdk and targetSdk 34, Kotlin 2.0.20, Gradle 8.14.3.
- The owner uses the **Claude phone app**. Keep replies short, lead with the answer, give exact PowerShell commands and say which folder.
- The owner had never run tests before this project: explain what a result means in one line, no jargon.

## How the owner works with files
- The assistant (Claude) **cannot compile or run Android code**. It edits the project, then hands back (a) a small zip of only the changed files in
  their project folder structure and (b) the full project zip. The owner unzips over the project ("Replace all"), builds and runs the gate.
- Always say honestly what was not tested. Mark a step "built, waiting for your check" until the owner confirms on the phone.

## Rules that must not be broken
- **Only the current Savah logo** (hexagon with three gears, in `branding/` and the `ic_logo*`, `ic_launcher*` and `splash_logo*` drawables) may be in the project
  and in any zip. The old "A V" mark must never come back (it once survived in `drawable-night/splash_logo.xml`). `tools/repo-checks` fails if it does.
  There is no night-only splash drawable.
- **`docs/NEW_CHAT_PROMPT.txt` is kept up to date by Claude after every build** and sent to the owner with the zip. He never has to ask for it.
- `setup_adb.ps1` / `setup_adb.sh` (and every other script pair) change together, in the same commit.
- `.ps1` files: ASCII only. No `$var:` directly followed by text inside strings (use `${var}`).
- The app stays offline: the `INTERNET` permission stays removed from the merged manifest. `allowBackup` stays `false`.
- Never reproduce earlier bugs: encrypted backups use the header `SVXE`; script line numbers come from `ScriptRuntime.constructError`.
- Every build ends with the steps in `BUILD_PLAYBOOK.md`, including the commit message and description in two code blocks.

## Known leftovers (not blocking)
- 69 Lint warnings (see the last report). Worth fixing later: `ClickableViewAccessibility` in `FanWindows.kt`, `SelectedPhotoAccess` (Android 14 partial photo access),
  `OldTargetApi` (only matters for publishing).
- detekt and ktlint are not installed yet.
- **LeakCanary (the yellow "Leaks" app on the phone) reported 2 leaks** on 0.0.1-beta.2: `SavahNotificationListener` (4 times, 4.4 kB, the service object
  stays referenced by Android's notification wrapper after `onDestroy`, typically after a reinstall or a listener restart) and
  `ResourcesImpl.mAppContext` (2 times). Probably Android-internal and harmless, but the full traces were not read: look at them in a quiet step
  (ask the owner to share the leak trace "as text" from LeakCanary).
