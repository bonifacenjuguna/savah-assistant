# Handoff: read this first in a new chat

This file is the memory of the project. A new chat does not remember earlier chats, so everything it needs is here, in `ROADMAP.md`,
`PROJECT_SPEC.md`, `CHANGELOG.md` and `BUILD_PLAYBOOK.md`. **Update this file with every build.**

## The project in three lines
- **Savah** (package `savah.assistant`) is a personal Android assistant that can control the phone. The app owns every capability; an AI,
  later, can only call tools the app exposes (see `PROJECT_SPEC.md`).
- Built on a tested engine (accessibility, overlay, capture and OCR, triggers, scheduler, notification rules, scripts, backups, app lock).
- Built one roadmap step at a time (`ROADMAP.md`). Every step must end with something visible and a check that catches errors early.

## Where we are
- **Current version: 0.0.3-beta.1** (versionCode 6), **Step 1.3 built, waiting for the owner's check** (gate not run yet by the owner: unit tests, Lint, 10 tool checks).
  Phone taps #26 to #31 (in `SMOKE_TEST.md`). 0.0.2-beta.2 (UI fixes) was confirmed from screenshots (drawer and Developer tabs).
- Steps 1.1 and 1.2 are finished and tagged (v0.0.1-beta.2 and v0.0.2-beta.1). Last confirmed gate result (0.0.2-beta.1): all gates passed, backup 18/18,
  schedule 43/43, notifications 45/45, repo 14/14, tools 6/6, privilege 20 ok.
- **Step 1.3 (done in code):** `tools/RiskGate.kt` plus a confirmation dialog in `ui/ToolsScreen.kt`. High-risk tools run only after a clear yes; any other
  outcome means they do not run. `ToolRunner.run(registry, call, approver)` defaults to `Approver.DenyAll`. `tools/tool-checks` (now 10 checks) fails if any
  other file calls `execute` on a tool. Tests: `RiskGateTest`, `ToolCallParserTest`. The four leftovers from 0.0.2-beta.2 are fixed.
- **Next step: Step 1.4, executor + verifier (Day 5)**: retry and timeout around the runner, then check the expected outcome (for example the foreground app
  changed), with a log that shows `proposed -> approved -> executed -> verified`. Keep every tool call going through `ToolRunner`/`RiskGate`.
- **Roadmap changed:** a new Step 1.6 "Leak Watch" (Day 7) was added, so every later day moved one day later (57 days in total). See `ROADMAP.md`.
- **Version naming:** use the playbook rule (a roadmap step bumps the patch number, a fix to a tagged build is `beta.2`) unless the owner names a version.
- Still open: detekt and ktlint (Step 0.2), and the Phase 0 phone checks in `SMOKE_TEST.md` if not yet confirmed.
- If `-Device` shows a red permission, run `.\scripts\setup_adb.ps1 -EnableAccessibility` (it grants them). If Android Lint stops with a Gradle
  `TimeoutException` while the PC is busy, run `.\gradlew.bat --stop` and repeat.

## Where things are in the app now
- **Developer** (Menu > More > Developer) has four tabs: **Console** (the live app log, coloured by level, full height, chips for Add line / All levels /
  Handled error / Tools / Copy / Share / Clear / Crash test), **Events** (the engines' live event log, scrolls in its own box, last 200),
  **Status** (crash report, log settings, diagnostics, overlay, engine states) and **Tools** (the tool contract and a note on leaks).
  The old separate "Dev Console" menu entry is gone; `--es screen console` still works and opens Developer.
- The side menu scrolls as one page (title, master switch, pages, About).
- `Dest.CONSOLE` still exists in `MainActivity.kt` only so that old `--es screen console` commands keep working.

## Dev tools that can be removed (keep them removable)
- **LeakCanary** (the separate "Leaks" icon on debug builds, no internet, data stays on the phone): one line, `debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")`
  in `app/build.gradle.kts`. Delete it and the Leaks icon is gone; nothing in the app source uses it. The owner wants it kept for now (turn off
  "Dump heap automatically" on its About page to stop heap snapshots). Step 1.6 adds Savah's own Leak Watch beside it.
- **StrictMode** (debug only) lives in `core/DebugGates.kt`.

## What exists for tools (Step 1.1)
- Code: `app/src/main/java/savah/assistant/tools/` (`ToolModel.kt` spec, risk, results; `ToolValidation.kt` the rules; `ToolRegistry.kt` plus `Tools.get(context)`;
  `ToolSchema.kt` JSON text; `ToolCallParser.kt` JSON in (rejects trailing text), verdict text out; `BuiltInTools.kt`; `OpenAppTool.kt`, `AppResolver.kt`,
  `AppLauncher.kt` for `open_app`; `RiskGate.kt` the confirmation gate (Step 1.3); `ToolRunner.kt` the small runner, the only caller of `execute`). Screen: `ui/ToolsScreen.kt` (Dest.TOOLS). Tests use `FakeLauncher` (`ToolTestSupport.kt`).
- Docs: `docs/TOOLS.md`. Check: `tools/tool-checks/run_checks.py` keeps `BuiltInTools.kt` and `docs/TOOLS.md` in step.
- The Tools screen validates calls (Check) and runs them (Run) through `ToolRunner`. A high-risk call opens a confirmation dialog first (Step 1.3).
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
