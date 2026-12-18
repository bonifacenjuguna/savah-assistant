# Handoff: read this first in a new chat

This file is the memory of the project. A new chat does not remember earlier chats, so everything it needs is here, in `ROADMAP.md`,
`PROJECT_SPEC.md`, `CHANGELOG.md` and `BUILD_PLAYBOOK.md`. **Update this file with every build.**

## The project in three lines
- **Savah** (package `savah.assistant`) is a personal Android assistant that can control the phone. The app owns every capability; an AI,
  later, can only call tools the app exposes (see `PROJECT_SPEC.md`).
- Built on a tested engine (accessibility, overlay, capture and OCR, triggers, scheduler, notification rules, scripts, backups, app lock).
- Built one roadmap step at a time (`ROADMAP.md`). Every step must end with something visible and a check that catches errors early.

## Where we are
- **Current version: 0.0.2-beta.1** (versionCode 4). Step 1.2 (`open_app`) is **built, waiting for the owner's check** (gate run and phone taps #17 to #20
  in `SMOKE_TEST.md`).
- Step 1.1 (version 0.0.1-beta.2) is finished: gate passed, phone taps confirmed, committed and tagged by the owner (2026-12-18).
- Last confirmed gate result (0.0.1-beta.2): all gates passed, backup 18/18, schedule 43/43, notifications 45/45, repo 14/14, tools 6/6.
- ADB setup on the owner's phone (Android 13): run `.\scripts\setup_adb.ps1 -EnableAccessibility` if `-Device` shows a red permission; it grants them.
- **Next step: Step 1.3, validator and risk gate (Day 4)**: the confirmation dialog for high-risk tools. `ToolRunner` currently refuses every
  high-risk tool (`RunReport.NeedsConfirmation`); Step 1.3 replaces that with a real approval, and `tools/tool-checks` has a check
  ("no real high-risk tool before the confirmation gate") that looks for `tools/RiskGate.kt`. Tests must prove a high-risk tool can never run
  without a confirmation.
- **Version naming:** the owner named 0.0.1-beta.2 himself for Step 1.1. The playbook rule (patch bump per roadmap step) was used for 1.2
  (0.0.2-beta.1). Use the playbook rule unless the owner names a version.
- Still open: detekt and ktlint (Step 0.2), and the Phase 0 phone checks in `SMOKE_TEST.md` if not yet confirmed.

## What exists for tools (Step 1.1)
- Code: `app/src/main/java/savah/assistant/tools/` (`ToolModel.kt` spec, risk, results; `ToolValidation.kt` the rules; `ToolRegistry.kt` plus `Tools.get(context)`;
  `ToolSchema.kt` JSON text; `ToolCallParser.kt` JSON in, verdict text out; `BuiltInTools.kt`; `OpenAppTool.kt`, `AppResolver.kt`, `AppLauncher.kt` for
  `open_app`; `ToolRunner.kt` the small runner). Screen: `ui/ToolsScreen.kt` (Dest.TOOLS). Tests use `FakeLauncher` (`ToolTestSupport.kt`).
- Docs: `docs/TOOLS.md`. Check: `tools/tool-checks/run_checks.py` keeps `BuiltInTools.kt` and `docs/TOOLS.md` in step.
- The Tools screen validates calls (Check) and runs them (Run) through `ToolRunner`, which never runs high-risk tools yet.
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
