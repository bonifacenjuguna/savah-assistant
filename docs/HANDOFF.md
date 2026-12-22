# Handoff: read this first in a new chat

> ## 0.0.19-beta.1 (5.2b) ✅ gates passed. 0.0.20-beta.1: Step 5.2c (learning and recording) built, waiting for your check. Taps S76 to S82.


This file is the memory of the project. A new chat does not remember earlier chats, so everything it needs is here, in `ROADMAP.md`,
`PROJECT_SPEC.md`, `CHANGELOG.md` and `BUILD_PLAYBOOK.md`. **Update this file with every build.**

## The project in three lines
- **Savah** (package `savah.assistant`) is a personal Android assistant that can control the phone. The app owns every capability; an AI,
  later, can only call tools the app exposes (see `PROJECT_SPEC.md`).
- Built on a tested engine (accessibility, overlay, capture and OCR, triggers, scheduler, notification rules, scripts, backups, app lock).
- Built one roadmap step at a time (`ROADMAP.md`). Every step must end with something visible and a check that catches errors early.

## Where we are
- **0.0.20-beta.1: Step 5.2c built, waiting for check (S76 to S82; nothing compiled).** `speech/Learning.kt` (`LearnStore`: phrases by hour, corrections seen twice, voice options, export; in `filesDir/words/learned.tsv`, in backups), `Tuning.kt` (quiet-voice boost, sentence repairs, guess picking), Send mode, pause and cancel (`ui/VoicePanel.kt`), `ui/LearningScreen.kt`. Learning happens when Go is tapped on Home. 0.0.19-beta.1 ✅ gates passed (owner); S64 to S75 and accuracy scores still open. Not built: noise suppression, engine command mode. **Next: 5.3 + 5.4.**
- **0.0.19-beta.1: Step 5.2b built, waiting for check (S69 to S75; nothing compiled).** `speech/Corrector.kt` (entries, then command and app repairs, teach), `Words.kt` (your dictionary in `filesDir/words`, fixed lexicon, import), `Sounds.kt`, `AndroidWords.kt`, `assets/words_*.txt` (English from SCOWL, hand-written Swahili/Sheng starter), `ui/DictionaryScreen.kt`. Independent of Vosk. Real words are never changed unless the dictionary says so. Glued commands split in `RuleBrain.glued`. Not built: second guesses and command mode (engine extras), "Did you mean" between two command readings, noise hint and pause setting, dictionary entries in global search. 5.2 S64 to S68 and baseline scores still open. **Next: 5.3 + 5.4.**
- **➡️ NEXT: Step 5.2b (speech accuracy, see `ROADMAP.md`).** 0.0.18-beta.1 ✅ gates passed; S62, S63 seen in screenshots; S64 to S68 and accuracy scores still to do. Keep the corrections independent of the model. Replaces the "waiting" note below.
- **0.0.18-beta.1: Step 5.2 built, waiting for check (S62 to S68; nothing compiled).** Code in `speech/`: `SpeechSession` (stop rules, plain Kotlin), `SpokenText` (number and time rules; its Python twin and shared lines are in `tools/speech-checks` and `test/resources/speech`, change all together), `WordAccuracy`, `AccuracyLog` (one note, "Speech test log"), `SpeechModel` (safe zip import into filesDir, not in backups), `AndroidSpeech` (Vosk + AudioRecord). Screen `ui/VoiceScreen.kt`. Console brain dropdown: `brain/Brains.kt` (memory only). New dependencies: `vosk-android:0.3.47`, `jna:5.13.0` (first build needs internet for Gradle). Not possible: listening while Savah is off screen (Android sends silence), no wake word. **Next: 5.3 + 5.4.**
- **➡️ NEXT: Step 5.2.** 0.0.17-beta.1 ✅ quality gates and phone checks passed (owner). Still open: console brain dropdown.
- **0.0.16-beta.2: 4.4 completed (theme and notification scenarios with cleanup), waiting for check S60; not compiled. S57 ✅ S59 ✅ (owner).** Replaces older notes saying 4.4 is partly done. Open: OCR accuracy recording.
- **0.0.16-beta.1 ✅ quality gates passed (owner).** This replaces the "waiting" and "nothing compiled" notes below about this build. The owner said the phone is good; S57 to S61 were not reported one by one and stay open. 4.3 ✅, 4.4 ⚠️ (toggle-setting and notification scenarios, OCR accuracy recording). **Next: finish 4.4.**
- **0.0.16-beta.1: Step 4.3 built, waiting for check (S57; nothing compiled).** `read_screen` calls `ScreenReader.ocr()` (reuses `automation/OcrReader`) on a weak tree or with `use_ocr`. Words stay out of history. OCR accuracy recording is left for 4.4. Same build (not yet built by the owner): planner screens tidied, note writing on screen, `clear_shown_reminders` (no unit test yet), smoke tap S58. Also 11 more tools, Tasks search, whole-word matching in `ScreenMatch` (smoke tap S59). **4.4 built too** (`tools/Scenarios.kt`, `run_scenarios`, smoke tap S60; no toggle-setting or notification scenario yet). Also `ui/ToolboxScreen.kt` (`Dest.TOOLBOX`), `suggest_next_task`, `focus_plan` (no unit tests yet, smoke tap S61). **Next: confirm 4.3 and 4.4.**
- **0.0.15-beta.4 ✅ confirmed by the owner (quality gates, S55, S56).** This replaces any "waiting" or "not reported" note below about 0.0.15 gates. Phone taps N1 to N10 and S41 to S54 were not reported one by one and stay open. **Next: 4.3 + 4.4.**
- **0.0.15-beta.4: Tools page tidy-up, waiting for check (S56; nothing compiled).** S55 ✅ confirmed on the phone. The beta.3 quality table was not reported. Check a call is first, then Open an app, then the closed, searchable tool list. **Next: 4.3 + 4.4.**
- **0.0.15-beta.3: tap fix, waiting for check (S55; nothing compiled).** 0.0.15-beta.2 ✅ quality gates passed. On the owner's phone "Dark theme" is plain text under a picture with a round button; `clickNode` now presses the paired button, else touches the words. **Next: 4.3 + 4.4.**
- **0.0.15-beta.2 also has: Supported Apps with every app on by default (waiting for check, S50 to S54; nothing compiled).** `apps/AppCatalog.kt` (rules) and `apps/AndroidApps.kt`. `Store.apps_seen` remembers apps already offered, so turned-off apps stay off; it is not backed up. Everyone's earlier selection became "all on". Anything that checks `selectedApps` is unchanged. Never build app pickers from all of `selectedApps`: use `AndroidApps.pickable`.
- **0.0.15-beta.2: fix build, waiting for the owner's check (S48, S49). Nothing was compiled.** The open page is saved (`MainActivity.kt`), theme and size changes no longer rebuild the screen (manifest `configChanges`), Tools runs live in `ui/ToolRuns.kt`, `switch` stays in its own row. 4.1 + 4.2 ✅ gates passed. The owner's phone uses round buttons for Light/Dark theme, not a switch. Why the phone rebuilt the screen on app switching is not known. **Next: 4.3 + 4.4.**
- **0.0.15-beta.1: Steps 4.1 + 4.2 built, waiting for the owner's check (S41 to S47). Nothing was compiled.** Code: `screen/ScreenMatch.kt` (finding, switch state, risky words), `tools/ScreenAct.kt` (observe, act, verify) and one file per tool. Actions are methods on `ScreenReader`, using the same service calls as flows. No new screen, permission or table. Not possible: an Enter key (it can send a message with no confirmation); long-press and swipe; risky words are English only. **Next: 4.3 + 4.4.**
- **2026-12-22: 0.0.14-beta.1 ✅ Step 4.0e (44 more tools; `tools/PhoneControl.kt`, `AndroidPhoneControl.kt`) done: the owner confirmed the quality gates. Phone taps N1 to N10 still to do.** The owner put 4.1 + 4.2 off until later. Version 0.0.14.
- **2026-12-22: 0.0.13-beta.1 ✅ Steps 4.0a to 4.0d done. The owner confirmed all quality gates and phone checks (H1, T1-T3, L1-L3, B1-B2).** Run tool step: `tools/ToolStep.kt`, `ActionType.RUN_TOOL`. Backup: `backup/PlanBackup.kt`. Scripts cannot run tools yet. Rule: Every new feature must be deeply integrated, not added beside the app: usable from flows (a tool, run by the Run tool step), built from the shared UI parts (Group, ListRow, EmptyState, SectionHeader), reachable from Home, found by search, shown in Activity, included in backup when it stores data, and reusing existing engines instead of adding a second way. **Next: 4.1 + 4.2.**
- **0.0.12-beta.1 ✅ Step 3.3 done. The owner confirmed (2026-12-21) that everything passes, phone taps included (P1 to P6, C1 to C8, D1 to D4, Z1 to Z6).** This replaces any older "waiting", "still to report" or "not reported" note below. Open: detekt, ktlint. **Next: Steps 4.1 + 4.2.**
- **0.0.12-beta.1: Step 3.3 (Shizuku) built, waiting for the owner's check** (gates, taps Z1 to Z6). Nothing was compiled. Code: `shizuku/` (`ShellCommands` is the fixed command list, `Shell` the interface, `AndroidShell` the Shizuku user service connection, `ShellService` runs in Shizuku's process), `aidl/.../IShellService.aidl`, `tools/ShizukuCommandTool.kt`. Uses a UserService, not the deprecated `newProcess`. New command = add it to `ShellCommands`, never pass typed text to the shell. **Next: Steps 4.1 + 4.2.**
- **0.0.11-beta.1 ✅ Steps 3.1 + 3.2 done: all quality gates passed on the owner's PC (2026-12-21).** `read_screen` seen working on the phone (Claude app, 32 useful elements). Phone taps P1, P3 to P6 still to report. Code: `permissions/PrivilegeManager.kt` (preference order per job; Shizuku is never available until 3.3, add `Grant.SHIZUKU` in `PrivilegeStatus.grants` there), `screen/ScreenTree.kt`, `screen/ScreenReader.kt`, `tools/ReadScreenTool.kt`. `ToolResult.Success.historyMessage` keeps screen text out of the action log (the app log does hold it). `read_screen` needs Supported Apps and the Accessibility engine on. No database change. **Next: Step 3.3.**
- **2026-12-21: 0.0.10-beta.1 ✅ Steps 2.4 + 2.5 done: ALL GATES PASSED on the owner's PC (unit tests, Lint, every check); phone taps C3, C6, D1 confirmed by screenshots (event added and verified, overlap named, Today page with overlaps marked). Still to do on the phone: C1, C4, C5, C7, C8, D2 (task part), D3, D4.** This replaces any "waiting" note below. Open: detekt, ktlint. Lint warns that `Icons.Outlined.Rule` and `StickyNote2` are deprecated (AutoMirrored versions exist): harmless, fix in a quiet step. Tools `create_event` (medium) and `list_events` (low) in `tools/CreateEventTool.kt` and `ListEventsTool.kt`; calendar code in `calendar/` (`CalendarModel.kt` types and `CalendarAccess`, `EventRules.kt` how events are written and which day they belong to, `DayPlanner.kt` the Today rules, `AndroidCalendarAccess.kt` the real provider); new page `ui/TodayScreen.kt` (`Dest.TODAY`, Menu > Plan > Today). New permissions READ_CALENDAR and WRITE_CALENDAR (manifest, `Permissions.calendar`, a Calendar line in Privilege Status; `setup_adb` grants them by itself because it grants every dangerous permission the app declares). `DataAccess` has a new `calendar` member (tests pass a pretend one). **Rules:** all-day events are stored as UTC midnights with the end on the next midnight (Android's rule, see `CalendarModel.kt`); an overlap is a warning, not a refusal; a task saved with a date only is due 23:59 and the Today page shows it as "Due today" without a time. Tests: `EventRulesTest`, `DayPlannerTest`, `CalendarToolsTest`. Check: `tools/tool-checks` (calendar entry). The remaining phone taps are listed above. **Next: Steps 3.1 + 3.2.**
- **Honest gaps (2.4):** the real calendar provider (insert, read, permission dialog) is only proven on the phone; calendar choice when several calendars exist is the rule in `CalendarPicker` (visible, primary, syncing, lowest id). Calendar events are not part of Backup & Restore (they live in the phone's calendar).
- **2026-12-21: 0.0.9-beta.2 ✅. Step 2.3 done; all gates and phone taps (up to S5) confirmed by the owner.** This replaces any older "waiting" or "not reported" note below. Open: detekt, ktlint. **Next: Steps 2.4 + 2.5** (combined build plan in `ROADMAP.md`; 3.4 and 6.5 parked).
- **0.0.9-beta.2: Reminders screen (`ui/RemindersScreen.kt`) built, waiting for the owner's check** (taps S4, S5). This finishes Step 2.3 once confirmed; then the next roadmap step.
- **2026-12-21: 0.0.9-beta.1 gates ALL PASSED; the owner marked everything built ✅, including phone taps #56 to #78 and S1 to S3.** This replaces any older "not reported" or "waiting" note below. Open: Reminders screen, detekt, ktlint.
- **0.0.9-beta.1: Step 2.3 core built, waiting for the owner's check.** `set_reminder`, `reminders/Reminders.kt`. Still to do: Reminders screen (list, delete), taps S1-S3 in SMOKE_TEST.md. The older lines below describe 0.0.8.
- **Current version: 0.0.8-beta.1** (versionCode 11), **Step 2.2 ✅ done: all quality gates passed on the owner's PC.** Step 2.1 (0.0.7-beta.1) is ✅ done too. Phone taps #56 to #78 are **not reported yet**: they stay open in `SMOKE_TEST.md` and in the "Still to do" line of the next commit. Everything before Step 2.1 was confirmed earlier.
  Only detekt and ktlint (Step 0.2) are still open from Phase 0.
- **Step 2.2 (Task and note tools, built in 0.0.8-beta.1, ✅ done, phone taps #66 to #78 not reported yet):** tools `create_task`, `update_task`, `create_note` (medium) and `search_notes` (low), **one tool per file** in `tools/` (`tools/tool-checks` reads them that way:
  a second `: Tool` class in the same file would not be found). They get the database, the clock and the time zone from `tools/DataAccess.kt` (`AndroidDataAccess` in the app, pretend ones in tests, `DataAccess.Unavailable` as the default of `BuiltInTools.all(launcher, data)` so older tests still build).
  Rules live in `data/`: `TaskRules` (title/notes limits, `sameTitle`, order), `TaskRepository` (`findOpen`, `update` with `TaskChange`/`UpdateResult`), `DueDate` (`2026-12-31` = 23:59 that day, `2026-12-31 18:30`, `none`; past, impossible and more than 10 years ahead are refused),
  `NoteRules`, `NoteSearch` (every word must match, capitals and accents ignored, title matches first), `NoteRepository`. New DAO query `TaskDao.update` (no table change, so no version bump and no migration). New screen `ui/NotesScreen.kt` (`Dest.NOTES`, Menu > Plan > Notes: list, search, open, delete; notes are added with the `create_note` tool for now).
  Decisions: a past due time is refused; `create_task` refuses a second open task with the same title unless `allow_duplicate` is true (the Tasks screen still allows duplicates); finished tasks never count as duplicates; `update_task` needs at least one change and saves nothing when any part is invalid.
  Both create tools and `update_task` check the database again after running (`verified` in the trace). Tests: `DataToolsTest` (36), `DueDateTest`, `NoteRepositoryTest`, more in `TaskRulesTest` and `TaskRepositoryTest`. Check: new `tools/tool-checks` entry (risk levels, due-date and duplicate rules kept, IO thread, tests, docs). Docs: `docs/TOOLS.md`.
  Also in this build: the gate no longer rewrites the committed test files differently on every run (`tools/backup-checks` fixed salt and zip time stamp for the committed fixture, `tools/notif-checks` UTF-8 with LF); a new repo check keeps it so. If `git status` is dirty after a gate run again, that check or a new generator is the place to look.
  **Gates:** the Android build, the unit tests, Lint and every check passed on the owner's PC. **Not reported yet:** phone taps #66 to #78.
- **Step 2.1 (Database + migrations, built in 0.0.7-beta.1, ✅ done, phone taps #56 to #65 not reported yet):** Room 2.6.1 with KSP (`id("com.google.devtools.ksp") version "2.0.20-1.0.25"` in the root `build.gradle.kts`; its first number must equal the Kotlin version).
  Code in `data/`: `Entities.kt` (tables `tasks`, `notes`, `reminders`, `action_log`), `Daos.kt` (plain blocking methods: call them off the main thread), `SavahDatabase.kt` (`VERSION = 1`, `FILE_NAME = "savah.db"`, and `Databases`: opens it, `warmUp`, `counts`),
  `Migrations.kt` (empty at version 1), `RoomActionHistory.kt` (`RoomActionHistory`, `LazyActionHistory`, `ActionRows`), `ActionLogMigration.kt` (the one-time move), `TaskRepository.kt` (`TaskRules`, `TaskRepository`).
  `ActionLogs.get(context)` now returns the database-backed `ActionHistory` (new interface in `tools/ActionLog.kt`, which the old file-based `ActionLog` also implements; it stays only to read the old file's format and for its tests).
  `Core.init` starts a small thread `savah-db-warmup` that opens the database and moves `filesDir/action_log.jsonl` in **once** (old ids kept, rows inserted with "ignore if the id exists", file deleted only after every entry was found in the database; the Console says what happened).
  UI: `ui/TasksScreen.kt` (`Dest.TASKS`, Menu > **Plan** > Tasks): add, tick, delete, delete finished; the database is only touched inside `withContext(Dispatchers.IO)`.
  Tests (new folder `app/src/test/.../data`): `TaskRulesTest`, `TaskRepositoryTest`, `ActionHistoryDbTest`, `ActionLogMigrationTest` with pretend tables (`FakeTaskDao`, `FakeActionDao`). Checks: new `tools/db-checks` (12 checks). Docs: `docs/DATABASE.md` (**read it before touching a table**).
  **Rules:** change an entity => raise `SavahDatabase.VERSION` + add a `Migration` in `Migrations.kt` + build once + commit `app/schemas/` (the files for every version stay in git). Never add `fallbackToDestructiveMigration` or `allowMainThreadQueries` (the gate fails).
  **Gates:** the build (KSP/Room code generation) and the unit tests passed on the owner's PC. **Not reported yet:** phone taps #56 to #65 (real Room on a real database). The first build writes `app/schemas/savah.assistant.data.SavahDatabase/1.json`: **commit it**.
  **Honest gap:** the real migration test (Room's `MigrationTestHelper`, old database into new schema) needs a device or emulator run that would wipe the owner's app data, so it is not in `quality.ps1`. Do it on an emulator when the first real migration is written.
  Tasks, notes and reminders are **not** in Backup & Restore yet (a later step must add them).
- **Step 1.6 (Leak Watch, done and confirmed, DEBUG BUILDS ONLY):** `core/LeakWatch.kt`. `LeakWatcher` is plain Kotlin (unit tested with pretend objects): `watch(obj, kind)` keeps only a weak reference and the class name;
  `check()` looks at everything whose 5 s wait is over, asks for one garbage collection, reports each object still alive once as a WARN line (amber in the Console, tag `LeakWatch`) and says
  `nothing leaked (n checked: ...)` when all were freed. `LeakWatch` (object) is the Android side: `Core.init` installs it behind `BuildConfig.DEBUG` (a release build installs nothing and every call does nothing),
  it hooks `onActivityDestroyed` for every screen, and the services call `LeakWatch.watch(this, "service")` in `onDestroy` (Overlay, Capture, Notification listener, Accessibility, and the Quick Settings tiles).
  Developer > Status > **Leak Watch** shows watched / freed / still in memory with Check now and Reset counts; the numbers are also in Copy diagnostics. Tests: `LeakWatcherTest` (18). Checks: `tools/leak-checks` (10).
  **If a new service is added it must call `LeakWatch.watch(this, "service")` in `onDestroy`** (the leak check fails when it does not). The real garbage collector was confirmed on the phone (taps #50 to #55).
- **Step 1.5 (action log + replay, done and confirmed; since 0.0.7-beta.1 stored in the database, see Step 2.1):** `tools/ActionLog.kt`. `ToolRunner.run(..., recorder, replayOf)` tells an `ActionRecorder` about every run, whatever way it ended
  (`ok`, `failed`, `not verified`, `rejected`, `declined`). `ActionLog` keeps them in one text file, `filesDir/action_log.jsonl` (one JSON object per line, newest 200 kept, written through a side file,
  unreadable lines skipped). **Decision (carried out in Step 2.1):** a small file first; Step 2.1 read it once and moved it into the database. `ActionReplay.replay` parses the saved call and runs it through
  `ToolRunner` again (validation and the risk gate apply again: a high-risk replay asks again, default approver says no), then `ActionCompare` says SAME or lists the differences (result, message, check, steps; never the time).
  UI: Developer > **History** tab (`ui/ActionHistoryPanel.kt`: list, tap for the trace, Replay, Copy call, Copy all, Clear) and the confirmation box moved to `ui/ToolApproval.kt`, shared by Tools and History.
  Tests: `ActionLogTest`, `ActionReplayTest`. `tools/tool-checks` has 22 checks. The Developer tab bar uses the content version of `Tab` (no side padding) so five labels fit on a phone.
- Steps 1.1 to 1.3 are finished (tags v0.0.1-beta.2, v0.0.2-beta.1, v0.0.3-beta.1 once the owner tags it). Last confirmed gate result (0.0.3-beta.1): ALL GATES PASSED
  (unit tests, Lint, backup 18/18, schedule 43/43, notifications 45/45, repo 17/17, tools 10/10); the confirmation dialog and the trailing-text fix were confirmed on the phone
  in screenshots (2026-12-19).
- **Step 1.4 (executor, built in 0.0.4-beta.1, confirmed):** `ToolRunner` retries (only retryable failures and timeouts, at most `spec.retries` up to 3, **never a high-risk tool**), then calls
  `Tool.verify` after a success (default "not checked"). `open_app.verify` checks the app is in front via `SavahAccessibilityService.activePackage()` (null when Accessibility
  is off, so "not checked"; do NOT use `Core.foregroundPackage`, it only follows apps the owner selected). Every run has a trace (`Execution.kt`, `RunReport.traceText()`),
  shown on the Tools screen and logged. New test tool `test_flaky`. Tests: `ExecutorTest`.
  Also in 0.0.4-beta.1 (confirmed, taps #38 to #41): `accessibility/AccessibilityKeeper.kt` (Accessibility kept turning Off, probably after every reinstall). It switches the service back on at app start,
  after MY_PACKAGE_REPLACED and after boot, only if WRITE_SECURE_SETTINGS is granted and Developer > Status > "Keep Accessibility on" is on. The real cause was not proven:
  read the `Keeper` lines in the Console (they say whether it was off at that moment). It deliberately does NOT re-enable on service disconnect, so it never fights a manual switch-off.
  The splash logo has no white disc (`splash_logo*` are mark-only; light splash = dark mark, dark/AMOLED = white mark; `splash_logo_color` deleted; repo check keeps it that way).
- **Step 1.3 (risk gate):** `tools/RiskGate.kt`; high-risk tools run only after a clear yes. `ToolRunner.run(..., approver)` defaults to `Approver.DenyAll`.
- **Next step:** see the top of this list and the combined build plan in `ROADMAP.md`.
- **Roadmap changed:** a new Step 1.6 "Leak Watch" (Day 7) was added, so every later day moved one day later (57 days in total). See `ROADMAP.md`.
- **Version naming:** use the playbook rule (a roadmap step bumps the patch number, a fix to a tagged build is `beta.2`) unless the owner names a version.
- Still open: detekt and ktlint (Step 0.2), phone taps #56 to #78 (Steps 2.1 and 2.2) in `SMOKE_TEST.md`, and the Phase 0 phone checks if not yet confirmed.
- **Git history was rewritten** (18 commits, one tag per release, not pushed yet). Every commit and tag now comes as one paste-ready PowerShell block: see `COMMITS.md`.
- If `-Device` shows a red permission, run `.\scripts\setup_adb.ps1 -EnableAccessibility` (it grants them). If Android Lint stops with a Gradle
  `TimeoutException` while the PC is busy, run `.\gradlew.bat --stop` and repeat.

## Where things are in the app now
- **Today** (Menu > Plan > Today, Steps 2.4 + 2.5): one day merged from calendar events, tasks and reminders, Previous / Today / Next, overlaps in red. `--es screen today` opens it.
- **Notes** (Menu > Plan > Notes, Step 2.2): saved notes, newest first, search box (same rules as `search_notes`), tap to read, bin to delete. `--es screen notes` opens it.
- **Tasks** (Menu > Plan > Tasks, Step 2.1): add, tick, delete and delete-finished tasks, saved in the database. `--es screen tasks` opens it.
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
- Project folder (the repo): `C:\Users\Boniface\Desktop\GitHub\savah-assistant`. This is the folder that goes after `cd` in the commit block (`COMMITS.md`).
- adb folder: `C:\Users\Boniface\Desktop\tools\platform-tools` (adb is on PATH when run from there; the scripts in the project need adb on PATH).
- Phone: Android 13 (API 33), serial `1113955431006031`. minSdk 26, compileSdk and targetSdk 34, Kotlin 2.0.20, Gradle 8.14.3.
- The owner uses the **Claude phone app**. Keep replies short, lead with the answer, give exact PowerShell commands and say which folder.
- The owner had never run tests before this project: explain what a result means in one line, no jargon.

## How the owner works with files
- The assistant (Claude) **cannot compile or run Android code**. It edits the project, then hands back (a) a small zip of only the changed files in
  their project folder structure and (b) the full project zip. The owner unzips over the project ("Replace all"), builds and runs the gate.
- Always say honestly what was not tested. Mark a step "built, waiting for your check" until the owner says the quality gates passed; then mark it ✅. Phone taps the owner has not reported stay listed as still to do.

## Rules that must not be broken
- **Only the current Savah logo** (hexagon with three gears, in `branding/` and the `ic_logo*`, `ic_launcher*` and `splash_logo*` drawables) may be in the project
  and in any zip. The old "A V" mark must never come back (it once survived in `drawable-night/splash_logo.xml`). `tools/repo-checks` fails if it does.
  There is no night-only splash drawable.
- **`docs/NEW_CHAT_PROMPT.txt` is kept up to date by Claude after every build** and sent to the owner with the zip. He never has to ask for it.
- `setup_adb.ps1` / `setup_adb.sh` (and every other script pair) change together, in the same commit.
- `.ps1` files: ASCII only. No `$var:` directly followed by text inside strings (use `${var}`).
- The app stays offline: the `INTERNET` permission stays removed from the merged manifest. `allowBackup` stays `false`.
- Never reproduce earlier bugs: encrypted backups use the header `SVXE`; script line numbers come from `ScriptRuntime.constructError`.
- Every build ends with the steps in `BUILD_PLAYBOOK.md`, including the commit as **one PowerShell block** in the format of `COMMITS.md` (the same format in every repo).

## Known leftovers (not blocking)
- Step 2.1 first build: Gradle must download the KSP plugin and Room (internet for Gradle only; the app stays offline). If Gradle says the KSP version does not exist, keep its first number equal to the Kotlin version and pick the newest `2.0.20-1.0.x` from the KSP releases.
- The first build writes `app/schemas/savah.assistant.data.SavahDatabase/1.json`: commit it (it is not git-ignored). Without it the next schema change cannot be checked.
- The real migration test (`MigrationTestHelper`) is not in the gate (see `docs/DATABASE.md`).
- 69 Lint warnings (see the last report). Worth fixing later: `ClickableViewAccessibility` in `FanWindows.kt`, `SelectedPhotoAccess` (Android 14 partial photo access),
  `OldTargetApi` (only matters for publishing).
- detekt and ktlint are not installed yet.
- **LeakCanary (the yellow "Leaks" app on the phone) reported 2 leaks** on 0.0.1-beta.2: `SavahNotificationListener` (4 times, 4.4 kB, the service object
  stays referenced by Android's notification wrapper after `onDestroy`, typically after a reinstall or a listener restart) and
  `ResourcesImpl.mAppContext` (2 times). Probably Android-internal and harmless, but the full traces were not read: look at them in a quiet step
  (ask the owner to share the leak trace "as text" from LeakCanary).
