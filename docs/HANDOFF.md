# Handoff: read this first in a new chat

This file is the memory of the project. A new chat does not remember earlier chats, so everything it needs is here, in `ROADMAP.md`,
`PROJECT_SPEC.md`, `CHANGELOG.md` and `BUILD_PLAYBOOK.md`. **Update this file with every build.**

## The project in three lines
- **Savah** (package `savah.assistant`) is a personal Android assistant that can control the phone. The app owns every capability; an AI,
  later, can only call tools the app exposes (see `PROJECT_SPEC.md`).
- Built on a tested engine (accessibility, overlay, capture and OCR, triggers, scheduler, notification rules, scripts, backups, app lock).
- Built one roadmap step at a time (`ROADMAP.md`). Every step must end with something visible and a check that catches errors early.

## Where we are
- **Current version: 0.0.1-beta.2** (versionCode 3). Step 1.1 (tool contract) and the coloured Dev Console are **built, waiting for the owner's check**
  (quality gate and phone taps #13 to #16 in `SMOKE_TEST.md`).
- Last confirmed gate result (version 0.0.1-beta.1, owner said "all quality checks pass", 2026-12-18): 609 unit tests, Android Lint 0 errors,
  backup 18/18, schedule 43/43, notifications 45/45. Beta.2 adds 3 test classes (about 55 tests) and `tools/tool-checks` (6 checks): the owner
  has not sent the new table yet.
- ADB setup on the owner's phone (Android 13): 24 actions ok, 0 failed, 20 verified ok.
- **Next step: Step 1.2, `open_app`** (see `ROADMAP.md`). It is the first tool that does something real: add it to `BuiltInTools.all()`, add a row in
  `docs/TOOLS.md`, and add the "debug box" screen that runs a validated call.
- **Version naming:** the owner asked for the name `0.0.1-beta.2` for Step 1.1. The playbook rule would give `0.0.2-beta.1` for a roadmap step.
  Ask which one for Step 1.2 only if the owner does not say; otherwise follow the owner's message.
- Still open: detekt and ktlint (Step 0.2), and the on-device checks in `SMOKE_TEST.md` that the owner has not confirmed yet.

## What exists for tools (Step 1.1)
- Code: `app/src/main/java/savah/assistant/tools/` (`ToolModel.kt` spec, risk, results; `ToolValidation.kt` the rules; `ToolRegistry.kt`;
  `ToolSchema.kt` JSON text; `ToolCallParser.kt` JSON in, verdict text out; `BuiltInTools.kt`). Screen: `ui/ToolsScreen.kt` (Dest.TOOLS).
- Docs: `docs/TOOLS.md`. Check: `tools/tool-checks/run_checks.py` keeps `BuiltInTools.kt` and `docs/TOOLS.md` in step.
- Nothing runs a tool from the UI yet. The Tools screen only validates.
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
