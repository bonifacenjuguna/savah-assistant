# Changelog

## 0.0.25-beta.1

### App
- Model test: accuracy exam (quick 8 or full 22) for the rules and every model, a "rules then model" score, mistakes list and a try-your-own box. Nothing is run.
- Tool-calling models get the tools natively, others are asked in text. Scores are in backups and in benchmark_results.

- Text models get an example-based question, so they give values instead of copying descriptions.

### Docs and tests
- New AccuracyTestTest, smoke taps S140 to S143.

## 0.0.24-beta.1

### App
- Step 6.2: Model test page (Home, menu, search). Lists FunctionGemma 270M, Gemma 3 1B and Gemma 4 E2B, with Test all and the fastest so far. Add a .litertlm file, test it on the processor or graphics chip, compare results.
- Gradle downloads from Google's copy of Maven Central first.
- Redesigned notification bell: app icons, cards, Clear all, swipe to dismiss, tap for actions, age on each.
- A model test that hangs (seen on the graphics chip) now gives up and says so.
- Fixed a crash when a model finished answering. Lint 8.13.2, so Lint can read the new library.
- The local AI library is LiteRT-LM 0.16.1. Tools benchmark_model and benchmark_results, usable in flows. Results are in backups; model files are not.
- Kotlin 2.2.21, KSP 2.2.21-2.0.5 and Room 2.8.5, needed by that library.

### Docs and tests
- New BenchResultTest and ModelStoreTest, a repo check for the pinned library, smoke taps S127 to S139.
- 0.0.23-beta.1 marked confirmed.

## 0.0.23-beta.1

### App
- Home is shorter: two tiles to a row, grouped as Plan, Voice, Automate and More. The second "Voice Control" link is gone (Talk to Savah stays).
- New reminder button on the Reminders page. It understands "tomorrow at 5pm" or "in 20 minutes" and shows in History.
- Deleting a task, note, reminder or phrase asks first.
- Dates read like "today, 18:30" or "Tue 5 Jan 2027, 23:59".
- Developer wording removed from the Tasks, Notes and Reminders pages.
- Every other one-tap clear or remove now asks first: Activity, events, app log, crash report, backup history, dictionary words, learned items, saved scripts.
- The side menu uses the same groups as Home (Plan, Voice, ...).
- Search on Home finds reminders.
- Today has buttons to Tasks and Reminders.
- A new task can have a time, for example "tomorrow at 5pm".

### Docs and tests
- New FriendlyDateTest and tools/ui-checks, smoke taps S116 to S126.
- New README with a wide logo banner (branding/savah-banner.png).

## 0.0.22-beta.2 (confirmed 2026-12-23)

### App
- Step 6.1b, batch 2.
- Shopping and named lists by voice, typing or the new Lists page. In backups.
- Calendar dates: "5 January", "Jan 12 at 10am", "the 5th", "next week", "in 2 weeks".
- Questions about your own data: "what's due tomorrow", "am I free on Friday", "when is my next reminder".
- New Phrases page with a "try a sentence" box.
- Lists and phrases are on Home, in the menu and in search. Changes from the pages appear in History.
- Tools: add_to_list, show_list, tick_item, remove_list_item, clear_list, ask_data.

### Docs and tests
- GitHub Actions: quality checks on every push, a pre-release APK for every version tag.
- New BatchTwoTest, two more vectors, smoke taps S108 to S115. 0.0.22-beta.1 marked confirmed.

## 0.0.22-beta.1

### App
- Step 6.1b, batch 1: Savah understands everyday wording offline ("it's too dark", "don't let me forget to call mum tomorrow at 5", some Swahili).
- Teach phrases by voice or typing: "when i say movie time i mean volume 80", with one * for any words. In backups.
- After a miss, say "remember that" (or tap Remember on Home) and the earlier sentence means the same next time.
- Follow-ups: "make it 10", "louder", "off", "eggs too", "again".
- "Did you mean" for near misses; a day in a task becomes its due date; saved words get capitals and apostrophes.
- Tools: teach_phrase, forget_phrase, list_phrases, fix_grammar.

### Docs and tests
- New UnderstandingTest, understand.rules with vectors.tsv, tools/understand-checks, smoke taps S100 to S107.

## 0.0.21-beta.2 (quality gates passed)

### App
- Voice Control Center (Home > Talk to Savah): a talk button that moves with your voice, the conversation, Do it and Cancel, typing.
- Tabs: Talk, Say (searchable examples you can tap), Shortcuts (your own phrases), Settings, Status (what to fix).
- One-tap modes: Everyday, Careful, Hands free, Silent. Trust level, quiet hours, voice, speed and pitch.
- A phrase's name alone runs it ("good night"), and its steps can use everyday wording.
- "good morning" gives your day; "speak slower" and "speak faster" change the speed.
- Reminders can be spoken when they ring (off by default; never on a silent phone or in quiet hours).
- "Talk" Quick Settings tile and a shortcut when you hold the Savah icon.

### Docs and tests
- New ControlCenterTest, three more voice checks, smoke taps S91 to S99.

## 0.0.21-beta.1 (quality gates passed)

### App
- Step 5.3 + 5.4, part 1: say a command, Savah does it and answers aloud (offline voice).
- It asks "yes or no" when unsure or before changes; high-risk actions are never done by voice.
- Yes and no in English or Swahili; "stop", "repeat", "help"; follow-up answers such as "at 5 pm".
- Tools: voice_turn, ask_aloud, speak, stop_speaking, voice_out_status, set_voice_replies, voice_stats.
- "say ..." and "be quiet" work in the Home box. Voice settings are included in backups.

### Fixes
- Listening now stops Savah's own speech first, with a small buzz when recording starts.

### Docs and tests
- New TalkTest, VoiceAgentTest, TalkToolsTest and tools/voice-checks. Smoke taps S83 to S90.

## 0.0.20-beta.2 (quality gates passed)

### Fixes
- Editing heard words on Home now teaches Savah; before, the edit was not compared.
- "Undo fixes" or changing a word back no longer teaches the reverse.

### Docs and tests
- One new LearningTest. 0.0.20-beta.1 marked as passed.

## 0.0.20-beta.1 (quality gates passed)

### App
- Savah learns from what you send: finishes your sentences, suggests what you usually say now, applies an edit after seeing it twice.
- Menu > Plan > Learning: settings, progress, forget, export and import.
- Recording panel with Pause, Send and Cancel; an "I tap Send" mode; adjustable pause.
- Accuracy: quiet voice boost, weighing other guesses, "um" and stutters removed, "scratch that", too-quiet and noisy hints.
- Tools: predict_text, learning_stats, learning_forget. listen has `manual`.

### Docs and tests
- New LearningTest. 0.0.19-beta.1 passed the quality gates.

## 0.0.19-beta.1 (quality gates passed)

### App
- Step 5.2b: a correction layer that works with any speech model.
- Menu > Plan > Dictionary: your own words, spell check, word list import. Fixed English dictionary plus a Swahili and Sheng starter.
- Heard words show fixes with Undo, "Did you mean", and tap-a-word to teach. Unsure words are marked with "?".
- Accuracy test: your own sentences, score with your dictionary, one-tap teaching.
- Tools: correct_text, dictionary_add, dictionary_remove, dictionary_list, spell_check, find_words.
- Your dictionary is included in backups.

### Fixes
- "open chrome remind me to..." is now two commands.

### Docs and tests
- New unit tests and tools/words-checks. SCOWL licence in licenses/.

## 0.0.18-beta.1 (quality gates passed)

### App
- Step 5.2: offline speech to text (Vosk). New page Menu > Plan > Voice: import a model, try the microphone, run a quiet/noisy accuracy test.
- Home has a Speak button. It only fills the command box; nothing runs until you tap Go.
- New tools: listen, speech_status, speech_accuracy, speech_report. listen works in a Run tool flow step while Savah is on screen.
- Spoken numbers and times become digits ("six fifteen a m" gives 6:15 am, "twelve hundred" gives 1200).
- Developer > Console: a Brain dropdown (Rules or Fake), which finishes Step 6.1.

### Docs and tests
- New unit tests for listening, the model zip, number rules, accuracy and the voice tools.
- New check tools/speech-checks. NOTICES lists Vosk and JNA.

## 0.0.17-beta.1 (quality gates passed)

### App
- Live answers: battery, network, tasks and more update by themselves while the app is open.
- Battery now says when the charger is connected.
- Reminders and tasks accept spoken times; links without https work; clearer storage and due lists.
- Accuracy: sums (commas, x, percent), dates and times written loosely, unit names, extract tools, rounding.
- Fixed: scroll with no target now finds the list; chains with "timer ten"; quick_command runs medium tools such as the torch.
- Notification bell on Home: count badge, priority filters, copy codes, snooze, make task, sweep.
- Home command box uses the new brain and accepts follow-up answers.
- Steps 5.1 + 6.1: Brain interface, RuleBrain, FakeBrain, brain_plan preview tool.
- quick_command now repairs typos, reads times and spoken numbers, and chains low-risk commands.

## 0.0.16-beta.4 (quality gates passed)

### App
- 30 more offline tools: money, shapes, travel, dates and text.
- Home has an assistant panel: today at a glance, the command box, quick asks and routines.
- Routines: "save routine bed: torch off then alarm 7", then run it with one tap. Saved as notes.
- The command box can add tasks, notes, reminders, timers and alarms, open apps and maps, and chain with "then". It asks before doing.
- Toolbox opens with a plain-English command box (quick_command).
- Flows: "#{name}" passes an earlier answer into a number field.
- Date tools accept today, tomorrow and yesterday.
- calculate understands sqrt(), abs(), round() and pi.
- convert_units adds mm, cm, inch, yard, gram, ounce, ml, cup, spoons and speed.
- History has a filter box; the Home shortcut describes the new Toolbox.
- search_everything matches words in any order, ignores accents and puts title matches first.
- Screen tools find labels that differ only by spaces or punctuation.
- Toolbox lists every low-risk tool, with a search box and fields built from each tool.

### Fixes
- Crash on opening: triangle_side had one-letter argument names, which the tool rules reject.
- Crash on opening: number_stats was registered twice.
- Toolbox text boxes take several lines and up to 2000 characters.
- find_replace can remove text (empty replacement).

## 0.0.16-beta.3 (quality gates passed)

### App
- 21 offline quick tools, with Toolbox cards.

### Fixes
- Calculator reads × ÷ − and 1,000; tiny results no longer show as 0.

### Docs and tests
- QuickToolsTest; TOOLS.md lists the new tools.

## 0.0.16-beta.2

Version code 24. ✅ Confirmed by the owner.

App
- Step 4.4 completed: scenarios now change the theme and put it back, and read a notification.

Docs and tests
- Owner confirmed S57 and S59.

## 0.0.16-beta.1

Version code 23. ✅ Quality gates passed on the owner's PC.

App
- Tasks, Notes, Reminders and Today screens tidied; notes can be written on screen.
- New tool `clear_shown_reminders`. OCR in `read_screen` keeps up to 2000 characters.
- 11 new tools (money, dates, numbers, tasks, reminders). Tasks has a search box. Screen tools prefer a whole word over part of a word.
- Step 4.4: 10 golden scenarios with a pass/fail table (Tools page and `run_scenarios`).
- New Toolbox screen (Home > Plan): input boxes and answers for planner, focus, money and date tools. New `suggest_next_task` and `focus_plan`.
- Fixed a crash on opening the tools: the `run_scenarios` time limit was too long. New check `tools/limit-checks`.
- `read_screen` reads the words with on-device OCR when an app tells Accessibility very little, or when `use_ocr` is true (Step 4.3).

Docs and tests
- Two unit tests, smoke tap S57.

## 0.0.15-beta.4

Version code 22. ✅ Confirmed by the owner.

App
- Tools: Check a call is at the top. The tool list is closed until you open it, has a search box and scrolls inside its own box.

Docs and tests
- Smoke tap S55 confirmed by the owner (tap on the theme names). New screen check, smoke tap S56.

## 0.0.15-beta.3

Version code 21. ✅ Confirmed by the owner.

Fixes
- `tap` (and the flow click step) now works on words that are not pressable themselves, such as "Dark theme": it presses the round button or box that belongs to them, or touches the words.

Docs and tests
- 0.0.15-beta.2 quality gates confirmed by the owner. New column test and screen check. Smoke tap S55.

## 0.0.15-beta.2

Fixes from the owner's phone, and every app in Supported Apps. Version code 20. ✅ Confirmed by the owner.

App
- Every app is on by default, system apps included; newly installed apps are turned on too. Turn off any you like.
- Supported Apps: filters with counts, sorting, sections by type or category, turn all shown on or off.
- New permission QUERY_ALL_PACKAGES, so Android shows apps that have no icon.
- The keyboard, notification shade and system pop-ups no longer count as opening another app.
- Screen words are only read when observing or a text trigger needs them.

Fixes
- Savah no longer goes back to Home when the screen is rebuilt after switching apps or changing theme.
- A tool run on the Tools screen keeps going when you leave it.
- `switch` only presses a switch in the same row as the words.

Docs and tests
- 0.0.15-beta.1 gates confirmed by the owner. New switch test, two new screen checks. Smoke taps S48, S49.

## 0.0.15-beta.1

Steps 4.1 + 4.2: screen tools with observe, act, verify. Version code 19. Built, waiting for the owner's check.

App
- New tools: `find_element`, `tap`, `tap_confirmed`, `type_text`, `scroll`, `press_key`, `wait_for`, `screen_tool_stats`.
- They work in the Run tool flow step and use the same tap and scroll as flows.
- Each action looks before and after. A change that is not seen is "not verified" and stops the flow. Nothing is repeated.
- `tap` refuses things like Send, Pay or Delete. `tap_confirmed` asks first. Passwords are never typed into.
- `read_screen` shows [on] and [off] for switches.

Docs and tests
- New `ScreenToolsTest`, `tools/screen-checks`. Smoke taps S41 to S47.

## 0.0.14-beta.1

Step 4.0e: more tools. Version code 18. Done: quality gates confirmed by the owner. Phone taps N1 to N10 still to do.

- 16 new tools: `battery_status`, `storage_status`, `network_status`, `flashlight`, `set_volume`, `media_control`, `vibrate`, `copy_text`, `open_settings_page`, `open_link`, `list_tasks`, `list_reminders`, `cancel_reminder`, `delete_task`, `delete_note`, `daily_briefing`.
- All work in the Run tool flow step. Deleting is high risk. Home has a Tools shortcut.
- 28 further tools: `calculate`, `convert_units`, `days_between`, `random_pick`, `generate_password`, `hash_text`, `text_transform`, `search_everything`, `complete_task`, `snooze_reminder`, `week_agenda`, `find_free_time`, `productivity_stats`, `clear_done_tasks`, `show_notification`, `share_text`, `dial_number`, `compose_sms`, `compose_email`, `open_map`, `web_search`, `set_alarm`, `set_timer`, `list_apps`, `memory_status`, `screen_state`, `device_info`, `ringer_status`.
- New permission SET_ALARM (for alarms and timers).
- New `SumsTest`, `PhoneToolsTest`. Smoke taps N1 to N6.

## 0.0.13-beta.1

Steps 4.0a to 4.0d: deep integration. Version code 17. Done: all quality gates and phone checks confirmed by the owner.

App
- Home has a Plan section; search finds tasks and notes; Activity and History has a Tools tab.
- New flow step "Run tool", so flows, schedules and notification rules can use the tools. High-risk tools are refused.
- Tasks, Notes, Reminders and Today use the shared UI parts.
- Backup & Restore includes tasks, notes and reminders. Restoring only adds missing ones.

Docs and tests
- New rule: every future feature is deeply integrated. New `ToolStepTest`, `PlanBackupTest`, `tools/home-checks`.
- Scripts cannot run tools yet.

## 0.0.12-beta.1

Step 3.3: Shizuku. Version code 16. Done: confirmed by the owner.

App
- New tool `shizuku_command` (medium): `whoami`, `get_setting`, `key` (home, back, recents) and `open_settings`. Only these; no typed text reaches the shell.
- Back, Home and Recents fall back to Accessibility when Shizuku is not ready.
- Privilege Status shows the Shizuku state; tap the row to allow Savah. It is optional, so never red.
- Developer > Console has a **Shizuku test** chip.
- New libraries: Shizuku API and provider 13.1.5. The app stays offline.

Docs and tests
- New `ShizukuCommandToolTest` (8); `BuiltInToolsTest` expects fifteen tools. New check in `tools/tool-checks`. Smoke taps Z1 to Z6.
- The owner confirmed that everything passes.

## 0.0.11-beta.1

Steps 3.1 and 3.2: privilege manager and screen reading. Version code 15. Done: all quality gates passed on the owner's PC; read_screen seen working on the phone. Some phone taps still to report.

App
- Privilege Status has a new list, **What Savah can do now**: each job, the way it is done and what takes over if that is missing. Copy report includes it.
- New tool `read_screen` (low): the elements of a supported app as a tree, shown in Developer > Console. `delay_seconds` gives time to switch apps. A chip **Read screen in 5 s** does the same.
- The action history saves only a summary of a screen read, never the words on the screen. The words are in the app log, so Console > Share includes them.
- Password fields now hide their description as well as their text.

Docs and tests
- New unit tests `PrivilegeManagerTest` (6), `ReadScreenToolTest` (5); `BuiltInToolsTest` expects fourteen tools. New check in `tools/tool-checks`. Smoke taps P1 to P6.
- Android build, unit tests and Lint passed on the owner's PC.

## 0.0.10-beta.1

Steps 2.4 and 2.5: calendar and the Today page. Version code 14. Done: all quality gates passed on the owner's PC; create_event, the overlap message and the Today page confirmed on the phone.

App
- **Two new tools** (Developer > Tools > Check a call): `create_event` (medium) adds an event to the phone's own calendar, the one the Calendar app shows; `list_events` (low) reads it. `start` `2026-12-31` makes an all-day event, `2026-12-31 18:30` a timed one (60 minutes unless you give an `end`). A past start, an end before the start and the same event twice are refused (`allow_duplicate` overrides the last). An overlapping event is added and the message names what it overlaps. After adding, the tool reads the event back (`Verified`).
- **Calendar permission.** The app now asks for Calendar (read and write). Without it the tools fail with a plain sentence and save nothing; with no calendar on the phone `create_event` says so. Privilege Status has a new Calendar line.
- **New page: Menu > Plan > Today.** One scrolling page for a day (Previous, Today, Next) with Overdue, All day, Schedule and Due today. Events, tasks and reminders are merged in time order; overlapping events are marked in red; a day with 8 hours or more of events says `busy day`; an empty day says so. Without the calendar permission it still shows tasks and reminders and offers **Allow calendar**.

Fixes to existing code
- `DueDate.parse` takes an optional word for its messages (`start`, `end`); tasks and reminders still say `due time`.

Docs and tests
- New unit tests: `EventRulesTest` (25), `DayPlannerTest` (20), `CalendarToolsTest` (23). `BuiltInToolsTest` expects the thirteen tools.
- New check in `tools/tool-checks` (risk levels, permission handling, read-back, Today wired, tests, docs).
- `docs/TOOLS.md` (rows and a Calendar section), `docs/SMOKE_TEST.md` taps C1 to C8 and D1 to D4.
- Not tested here: the Android build and the unit tests (nothing was compiled). Not done: calendar items are not in Backup & Restore (they live in the phone's calendar).

## 0.0.9-beta.2

Step 2.3: Reminders screen. Version code 13. Done and confirmed by the owner.

App
- Menu > Plan > Reminders: list and delete (delete cancels the alarm).

Docs and tests
- Smoke taps S4 and S5. Not tested here: nothing was compiled.

## 0.0.9-beta.1

Step 2.3 core: reminders. Version code 12. Done and confirmed by the owner.

App
- New tool `set_reminder` (title, at). Exact alarm and notification; alarms are set again after a restart; missed ones show late.
- No Reminders screen yet.

Docs and tests
- New `SetReminderToolTest`. Not tested here: nothing was compiled.

## 0.0.8-beta.1

Step 2.2 (Phase 2): task and note tools. Version code 11. Done and confirmed by the owner.

App
- **Four new tools** (Developer > Tools > Check a call): `create_task`, `update_task`, `create_note` (medium risk, logged prominently) and `search_notes` (low). Each result says `#N` so you can refer to it. After running, the create and update tools look in the database again and say `Verified`.
- **`create_task`** refuses an empty title, a title over 200 characters, a due time in the past and a due time it cannot read (`tomorrow`). A date alone (`2026-12-31`) is due at 23:59 that day, so today is allowed; a date and time is written `2026-12-31 18:30`. It also refuses a second **open** task with the same title (capitals and spaces ignored) and names the first one; `allow_duplicate: true` adds it anyway. A finished task never blocks a new one.
- **`update_task`** changes a task by its number: `title`, `notes` (an empty text clears them), `done` (true or false) and `due` (`none` removes it). Only what you give changes; with nothing to change, or a bad part, nothing is saved. An unknown number says `There is no task #N.`
- **`create_note`** saves a title and an optional text (up to 5000 characters). **`search_notes`** finds notes that contain every word of the query, ignoring capitals and accents (`cafe` finds `Café`), title matches first, then the newest; `limit` 1 to 20, default 5. No match is a normal answer.
- **New screen: Menu > Plan > Notes.** The saved notes, newest first, with a search box that uses the same rules as the tool, tap to read all of a note, bin to delete. Notes are added with `create_note` for now.

Fixes to existing code
- **The quality gate no longer dirties git.** Every run rewrote the backup test files (`*.svx`: random salt, current time in the zip entries) and `matcher_vectors.tsv` (the computer's own text encoding), so every commit was followed by a second "noise" commit. Both are now reproducible (fixed salt and time stamp for the committed fixture only, UTF-8 and LF everywhere); the committed files were regenerated once. New repo check `fixtures: the generated test files are the same bytes on every run`.
- `overlay/Geometry.kt`: a code comment with `[a..b]` made KSP stop the build ("Closing bracket expected"). It now says the same in plain words.
- `BuiltInTools.all(launcher, data)` takes the new `DataAccess` (default: no database), so every older test still builds. `TaskDao` has one new query (`update`); the tables did not change, so the database version stays 1 and no migration is needed.

Docs and tests
- New unit tests: `DataToolsTest` (36, through the real runner), `DueDateTest` (15), `NoteRepositoryTest` (19), and 14 more in `TaskRulesTest` and `TaskRepositoryTest`. `BuiltInToolsTest` now expects the ten tools.
- New check in `tools/tool-checks`: the four tools exist with the right risk, still refuse past dates and duplicates, use the database off the main thread, are registered with the real database, and have their tests and docs. `tools/db-checks` now also expects the new tests.
- `docs/TOOLS.md` (rows and a new section), `docs/SMOKE_TEST.md` taps #66 to #78, `docs/HANDOFF.md`, `docs/ROADMAP.md` (Step 2.1 marked done on the owner's word).
- Not tested here: the Android build and the unit tests (nothing was compiled).

## 0.0.7-beta.1

Step 2.1 (Phase 2): the database. Version code 10. Done and confirmed by the owner.

App
- **A real database.** Savah now keeps what you save in one private database file, `savah.db` (Room). It has four tables: tasks, notes, reminders and the action log. It never leaves the phone and an app update keeps it.
- **New screen: Menu > Plan > Tasks.** Type a task, tap Add task. Tick the box to finish it (it moves down and is crossed out), tap the bin to delete it, **Delete finished** (asks first) clears the ticked ones. Open tasks with the soonest due date come first. The list scrolls inside its own box. A line under the list shows the database version and how many rows each table has.
- **The action log moved into the database.** The History tab (Developer > History) looks the same, but its entries now live in the database. At the first start after the update, the old `action_log.jsonl` is read once, every readable entry is copied with its old number (so `replay of #N` still works), checked, and only then is the file deleted. The Console says what happened. Anything doubtful keeps the file and tries again at the next start.
- The database is opened in a small background thread at app start, and every screen reads it off the main thread, so nothing waits for the disk.

Fixes to existing code
- `ActionLogs.get` now returns the database-backed log through a new `ActionHistory` interface. The old file-based `ActionLog` class stays only to read the old file's format (and for its tests, which are unchanged).

Docs and tests
- New unit tests (folder `app/src/test/.../data`): `TaskRulesTest` (title cleaning, 200-character limit, notes limit, order), `TaskRepositoryTest` (add, finish, delete, delete finished, database problems never crash), `ActionHistoryDbTest` (row and record are identical both ways, newest first, limit 200, clear, ids never reused, replay link, a failing save never breaks a run, the one-time move runs once), `ActionLogMigrationTest` (ids kept, unreadable lines skipped, crash then retry makes no duplicates, an existing row is never overwritten, the file is kept when an entry cannot be confirmed, newest 200 kept).
- New check folder `tools/db-checks` (12 checks, found by `scripts/quality.*` by itself): the version is declared once and the schema exported, every entity is in the database, Gradle has Room and a KSP that matches Kotlin, no destructive fallback and no main-thread queries, **every version step has a Migration**, the exported schema matches the code, **a committed schema file never changes under the same version** (that is how a forgotten version bump is caught), schema files are not git-ignored, the database is private and opened off the main thread, the old log is moved safely, the tests exist, the docs exist.
- `docs/DATABASE.md` (what is in the database and the exact steps to change a table), `docs/SMOKE_TEST.md` taps #56 to #65, `docs/HANDOFF.md`, `docs/ROADMAP.md`, `docs/TOOLS.md`, `docs/NEW_CHAT_PROMPT.txt`.
- Roadmap statuses: Steps 0.1, 0.3, 0.4, the UI fixes of 0.0.2-beta.2, 1.4 and 1.5 are now marked done (confirmed by the owner, together with 1.6).
- Not tested here: the Android build (Room and KSP generate code when you build), the unit tests, and real Room on a real database. Room's own migration test (`MigrationTestHelper`) is not in the gate because running it on your phone would wipe the app's data; do it on an emulator when the first real migration exists (see `docs/DATABASE.md`).

## 0.0.6-beta.1

Step 1.6 (Phase 1): Leak Watch. Version code 9. Done and confirmed by the owner. Debug builds only.

App
- **Savah's own leak watcher.** When a screen or a service is destroyed, Leak Watch keeps a weak note of it (it never keeps the object alive itself). After 5 seconds and a
  garbage collection, an object that is still in memory is a leak: the Developer > Console shows an **amber line** naming it, for example
  `LeakWatch: SavahNotificationListener (service) is still in memory 5 s after it was destroyed. Something is holding on to it.` When everything was freed, one normal line says
  `LeakWatch: nothing leaked (1 checked: MainActivity)`.
- **Developer > Status > Leak Watch** (new section): how many were watched, freed and are still in memory, with a green `clean` or an amber `N leaked` label,
  plus **Check now** (looks at everything whose 5 seconds are over) and **Reset counts**. The numbers are also in **Copy diagnostics**.
- Every screen is watched automatically. The four services (Overlay, Capture, Notification listener, Accessibility) and the Quick Settings tiles hand themselves over in `onDestroy`.
- Developer > Tools > Memory leaks now lists Leak Watch above LeakCanary. **LeakCanary is untouched** (its Leaks icon and its one line in `app/build.gradle.kts`).
- **Debug builds only.** Core.init installs it behind `BuildConfig.DEBUG`; in a release build every call does nothing.

Docs and tests
- New unit tests `LeakWatcherTest` (18): a held object is reported, a released one is not, nothing is reported (and no garbage collection is asked for) before the wait is over,
  a leak is reported once, counts add up, a leak freed later stops counting as "still in memory", lists never grow without limit, a broken log or collector never breaks a check.
- New check folder `tools/leak-checks` (10 checks, found by `scripts/quality.*` by itself): debug only, weak references only, every screen and every service reports, LeakCanary untouched and
  removable, Console and Status wired, tests and docs exist.
- `docs/SMOKE_TEST.md` taps #50 to #55, `docs/HANDOFF.md`, `docs/ROADMAP.md`.
- Not tested here: the Android build, the unit tests and the real garbage collector (it only exists on the phone). The tests use pretend objects on purpose.

## 0.0.5-beta.1

Step 1.5 (Phase 1): the action log and replay. Version code 8. Done and confirmed by the owner.

App
- **Every action is saved.** Each call that goes through the tool runner (run from the Tools screen, or replayed) is written down: the call, how it ended
  (`ok`, `failed`, `not verified`, `rejected` or `declined`), the message, how many tries and the full trace. The last 200 are kept.
- **New tab Developer > History.** The list shows the newest first. Tap an entry for its full trace. **Replay** runs the saved call again and tells you
  `SAME` or `DIFFERENT` (with what changed: result, message, check or steps). **Copy call** copies the JSON. **Copy all** copies the whole history as text
  (handy to paste into a chat). **Clear** empties it after asking.
- **Replay goes through the same door as everything else.** It is validated again, and a replayed high-risk action asks you again (a yes is never remembered).
  A replay is saved as a new entry that says "replay of #N".
- Developer now has five tabs. Their labels share the width, so every word stays whole on a narrow phone.
- Where it is stored (decided in this step): one small text file in the app's private folder (`action_log.jsonl`, one entry per line). It never leaves the phone
  and is not part of any backup. Room arrives in Step 2.1; the file is then moved into it.

Fixes to existing code
- The confirmation box for high-risk tools moved to its own file (`ui/ToolApproval.kt`) so the Tools screen and Replay share exactly one box. It behaves as before.

Docs and tests
- New unit tests `ActionLogTest` (every kind of run is saved, order and ids, restart, damaged lines, size limit, a failing log never breaks a run) and
  `ActionReplayTest` (same result, every kind of difference, a high-risk replay asks again and never runs without a yes, never retried, damaged saved call).
- `tools/tool-checks` grew from 14 to 22 checks: the runner records every run, replay goes through the runner and the gate, the History tab is wired,
  the confirmation box has exactly one "yes", the log stays small and private, the docs name every outcome, the tests exist.
- `docs/TOOLS.md` (the action log and replay), `docs/SMOKE_TEST.md` taps #42 to #49 (tap #22 now says five tabs), `docs/HANDOFF.md`, `docs/ROADMAP.md`.

## 0.0.4-beta.1

Step 1.4 (Phase 1): the executor with retries and the verifier. Version code 7. Done and confirmed by the owner.

App
- **Every run now has a trace** shown under the result on the Tools screen and written to the Dev Console, for example
  `proposed -> approved -> executed -> verified -> reported`. A failing run reads `proposed -> approved -> failed -> retried -> failed -> reported`.
- **Retries**: a tool can say how many times it may be tried again (`retries`, at most 3). Only a failure marked retryable, or a timeout, is retried,
  with a growing pause. **A high-risk tool is never retried**, and a crash or a plain failure is not retried either.
- **Verifier**: after a success the tool checks that its expected outcome really happened. `open_app` now checks that the app came to the front
  (needs Accessibility on; otherwise "not checked"). If the check looks and does not see it, the report is a failure ("NOT verified"), and it is not retried.
- New test tool `test_flaky` (low risk, changes nothing): it fails its first tries on purpose, so you can watch the retries.

Fixes to existing code
- **Accessibility no longer stays off after a build.** Android (and some phone makers) can switch an app's Accessibility Service off when the app is
  reinstalled, restarted or crashes. Savah now checks when it is opened, after a reinstall or update (every build) and after the phone starts, and switches its
  own service back on. It needs the Secure settings permission from `setup_adb` (already granted on your phone). **Developer > Status > Keep Accessibility on**
  turns this off. Each check writes one line (tag `Keeper`) to the Console, so the log shows whether it was off at that moment.

- **Splash logo has no background.** The white disc behind the Savah mark is gone, so the mark sits straight on the splash background. It is a dark mark on the
  light splash and a white mark on the dark and AMOLED splash (the default one switches with the phone's day/night mode). The old `splash_logo_color` drawable is deleted.
  The launcher icon on the home screen is unchanged.

Docs and tests
- `scripts/quality.ps1` now prints **which unit test failed and why** (class, test name, message) right under the report, instead of only "1 failed".
- New repo check `splash logo has no background disc` (fails if a disc comes back, or a mark would be invisible on its background).
- New unit tests `AccessibilityKeeperTest` and a repo check that keeps the keeper wired (receiver, app start, permission, test).
- New unit tests `ExecutorTest` (trace for every path, retry limits, high risk never retried, failed or crashing or hanging checks, `open_app` verification,
  `test_flaky`). The runner's old results are unchanged: `ok (42 ms)` still reads the same when nothing was retried or checked.
- `tools/tool-checks` grew from 10 to 14 checks: high risk is never retried, retries are bounded, every trace stage is documented, the executor tests exist.
- `docs/TOOLS.md` (the executor and the verifier), `docs/SMOKE_TEST.md` taps #32 to #41, tool count is now 6.

## 0.0.3-beta.1

Step 1.3 (Phase 1): the risk gate, plus four fixes found on the phone in 0.0.2-beta.2. Version code 6. Done and confirmed by the owner.

App
- **Confirmation dialog for high-risk tools.** In Developer > Tools, running a high-risk tool (for example `test_dangerous`) now opens a box:
  tool, risk, the values you passed, and what should happen. **Run it** runs the tool. **Cancel**, closing the box, turning the screen or waiting
  60 seconds runs nothing. Every call is asked again: a yes is never remembered.
- **The gate is fail-closed** (`tools/RiskGate.kt`): no approver, a "no", a crash while asking, no answer in time, or the screen going away all mean
  the tool does not run. `ToolRunner.run` has an `approver` that defaults to "deny all", so code that forgets to pass one can never run a high-risk tool.
  Low and medium tools are not asked. An invalid call is rejected before anyone is asked.
- The runner's old "needs confirmation" result is now "Declined" with the reason (you declined, no answer, could not ask).

Fixes to existing code
- **Trailing text after a call is rejected.** `{"tool": ...} ok you` used to show OK; it now says "There is extra text after the JSON".
- **Tools screen buttons**: Check, Run and Example are stacked one per line, so the labels are no longer cut to "Ch..." and "Ex...".
- **Side menu master switch**: the second line ("Everything is running") may use two lines, so it is no longer cut.
- **StrictMode DiskReadViolation** in `MediaRepository.deviceStorage` is fixed: the storage numbers are now read on the IO thread.

Docs and tests
- New unit tests: `RiskGateTest` (every way of saying no leaves the tool unrun, only a yes runs it, once; built-in high-risk tools never run
  without a yes) and `ToolCallParserTest` (trailing text, braces and quotes inside strings). `OpenAppToolTest` updated for "Declined".
- `tools/tool-checks` grew from 6 to 10 checks: the gate exists, **only `ToolRunner` may call `execute` on a tool** (no side door), the runner asks
  the gate first and defaults to no, only high risk needs confirmation, and the gate tests exist.
- `docs/TOOLS.md` (the gate), `docs/SMOKE_TEST.md` taps #26 to #31.

## 0.0.2-beta.2

UI fixes on top of Step 1.2, plus a roadmap change. Version code 5. Done and confirmed by the owner. No tool logic changed.

- **Old splash logo removed.** The old "A V" mark came from `drawable-night/splash_logo.xml`, which Android used on every phone in dark mode (and for the
  Leaks icon too). That file is deleted, so the splash always shows the Savah mark. A new repo check fails if the old mark or a night-only splash logo
  ever comes back. The branding folder was checked: it only holds the current logo.
- **Dev Console moved into Developer** (Menu > More > Developer), which now has four tabs: **Console** (the live log, coloured, fills the page; buttons are a
  single row of chips you can swipe, every label readable; a line count with warnings and errors; "Follow newest"), **Events** (the live event log in
  its own scrolling box, last 200 events), **Status** (crash report, log settings, diagnostics, overlay, engine states) and **Tools** (the tool contract and a
  note about leaks). The separate Dev Console menu and settings entries are gone; `--es screen console` still works.
- **The event log can no longer make the page long**: it scrolls in its own box.
- **The side menu scrolls as one page**: the Savah title, the master switch, the pages and About all move together; nothing is pinned.
- **Roadmap**: new Step 1.6 "Leak Watch" (Day 7), Savah's own small leak watcher beside LeakCanary. Every later day moved one day later (57 days in total).
  LeakCanary stays as it is and can be removed with one line (see `docs/HANDOFF.md`).
- **`docs/NEW_CHAT_PROMPT.txt` now updates itself**: Claude re-reads it after every build, edits it when how we work changed, and sends you the current copy.
- Docs and tests: three new repo checks (old logo gone, no night-only splash logo, NEW_CHAT_PROMPT exists and updates itself), smoke test taps #21 to #25.

## 0.0.2-beta.1

Step 1.2 (Phase 1): the first real tool, `open_app`. Version code 4. Done and confirmed by the owner.

- **`open_app` tool**: opens an installed app by name or package ("Chrome", "google maps", "com.android.settings"). Case, accents and
  spaces do not matter. An unknown name fails with a clear message and "Did you mean ...?"; a name that fits two apps (two "Files")
  opens nothing and lists their packages; an app without a screen, or one Android refuses to open, is a normal failure, never a crash.
- **Tool runner** (`ToolRunner`): validates a call, refuses every high-risk tool (they wait for the confirmation dialog in Step 1.3),
  runs the rest with the tool's own timeout and measures the time in milliseconds. A tool that throws or hangs becomes a failure.
- **Tools screen**: new "Open an app" box (type Chrome, tap Run open_app) and a Run button next to Check. The result is shown with its
  time and also written to the Dev Console log (normal line for success, amber for a failure).
- Docs and tests: `docs/TOOLS.md` (open_app, how names are matched, the runner); `tools/tool-checks` now also finds tools written as
  classes; unit tests `AppResolverTest`, `OpenAppToolTest` (includes the runner: high-risk never runs, throw, timeout, timing);
  smoke test taps #17 to #20.

## 0.0.1-beta.2

Step 1.1 (Phase 1, the tool contract) and a Dev Console fix. Version code 3. Done and confirmed by the owner.

- **Tool contract** (new package `savah.assistant.tools`, described in `docs/TOOLS.md`): a `Tool` has a spec with named, typed arguments,
  a risk level (low, medium, high), an expected outcome, a timeout, a retry count and an undo flag. A registry holds the tools, and one
  validator checks every call before anything can run: unknown tool (with a "did you mean"), missing, extra, wrong-type, out-of-range,
  not-allowed and too-long arguments, all reported at once. `"5"` is not a number and `"true"` is not a boolean. Only high-risk tools
  need confirmation (the confirmation dialog itself is Step 1.3). Nothing runs a tool from the screen yet.
- **Four built-in tools**: `echo` (low), `get_time` (low), `log_note` (medium) and `test_dangerous` (high, does nothing).
  Real phone tools start with `open_app` in Step 1.2.
- **Tools screen** (Dev Console > Registered tools, or `--es screen tools`): every tool with a coloured risk chip, tap one to see its
  JSON schema, copy one or all schemas, and a "Check a call" box that validates pasted JSON and says what would happen. It only checks.
- **Dev Console lines are now coloured**: red for errors and their stack lines, amber for warnings, grey for debug, normal for info,
  the time stamp dimmed. Colours follow the theme (light and AMOLED). New button "All levels" writes one line of each level so you can see it.
- Docs and tests: `tools/tool-checks` (6 checks: tool names, every tool registered, risk set, `docs/TOOLS.md` matches the code, no real
  high-risk tool before the confirmation gate); unit tests `ToolContractTest`, `BuiltInToolsTest` and `LogLinesTest`; smoke test
  taps #13 to #16.

## 0.0.1-beta.1

First step on the roadmap (Phase 0, Steps 0.1 to 0.4). Version name is now `0.0.1-beta.1`, version code 2.

- **Privilege Status** screen (Menu > Your data and safety, or Settings > Support): green or red for every privilege tier from the
  spec (standard permissions, ADB grants, Accessibility, Shizuku, Device Owner). Re-reads Android every 1.5 seconds. Tap a red row to
  copy its ADB command, or copy all fixes at once.
- **Dev Console** screen (Menu > More, or Settings > Support): live view of the on-device app log, "Add test log line", a handled test
  error, a confirmed test crash, copy, share and clear. Handled errors and crashes land in the same log.
- **Quality gate**: `scripts/quality.ps1` and `scripts/quality.sh` run unit tests, Android Lint, the Python reference checks and a script
  syntax check, and print one pass/fail table. `-SelfTest` / `--self-test` proves the gate fails on a bad line. Debug builds also get
  StrictMode (logged once per problem, never crashes) and LeakCanary. detekt and ktlint come later (see `docs/ROADMAP.md`).
- **ADB scripts rewritten** (`setup_adb.ps1` and `setup_adb.sh`, now equal in behaviour):
  - fixed the PowerShell `":$cur:"` bug (`$cur:` was read as a scope-qualified variable) that broke `-EnableAccessibility`;
  - grants every dangerous permission the app declares, plus `WRITE_SECURE_SETTINGS`, `READ_LOGS`, `DUMP`, the app-ops, notification
    access, battery whitelist and (optionally) Accessibility;
  - new **VERIFY** step reads every grant back from the phone instead of listing what the app declares, so a revoked permission shows as `[FAIL]`;
  - new `-VerifyOnly` / `--verify-only` (changes nothing), `--serial`, clearer exit codes (0 good, 1 failed or not granted, 2 setup problem);
  - failure detection no longer trips on harmless words in the output;
  - Device Owner is detected by its component name, not by the word "Device Owner" appearing anywhere.
- **Removed `INTERNET` from the merged manifest.** ML Kit merged it in even though the base removed it from the app's own manifest.
  Savah is offline by design. Text recognition uses the bundled model and does not need it.
- Fixed a test that did not compile in the base: `ScriptGenerationTest` passed the node list as the first argument of `FlowGraph`,
  which is the version number. It now uses named arguments. (This stopped `gradlew test` and the quality gate.)
- Fixed 7 failing unit tests that had never been run in the base (609 tests, 602 passed before):
  - **Encrypted backups used the wrong header.** `SvxCrypto` wrote `AVXE` while the docs, the Python reference and the test files all say
    `SVXE`. Fixed in the code (4 tests). No encrypted backup made by the base needs to be kept: none could be read back by the reference.
  - **Script line numbers were always 0** in logs, traces and breakpoints: `EvaluatorException("")` never fills in its line number.
    It now reads the line through `ScriptRuntime.constructError` (2 tests).
  - The runaway-regex test assumed an old Java: newer Java answers `false` quickly instead of running out of budget. The test now
    accepts both, and still fails if the answer is `true` or it takes too long (1 test).
  - "an Savah backup" is now "a Savah backup" in messages.
- **One entry point for all checks.** `scripts/quality.*` now finds every `tools/*-checks/run_checks.py` by itself, so new Python checks
  need no script changes. New switches: `-Fast`, `-List`, `-NoGradle`, and `-Device` (build, install on the phone, verify privileges,
  print the smoke test). The script syntax gate now covers every `.ps1`.
- New `tools/repo-checks`: 14 fast checks that keep the version consistent across build file, CHANGELOG, README, HANDOFF and ROADMAP,
  keep `.ps1` files ASCII only, keep every script paired as `.ps1` and `.sh`, and guard the privacy rules (INTERNET stays removed,
  allowBackup stays off, no hard-coded secrets).
- New `docs/HANDOFF.md` (project memory for a new chat), `docs/BUILD_PLAYBOOK.md` (what every build must finish with, including the commit
  message and description) and `docs/SMOKE_TEST.md` (3 minutes of taps on the phone). The roadmap Progress table is updated.
- Fixed the 12 Android Lint errors so the quality gate can pass (65 warnings remain and do not block):
  - `OcrReader`: the Android 11+ screenshot code now lives in a function marked `@RequiresApi(30)`; behaviour is the same (4 errors).
  - `SavahTiles`: the old `startActivityAndCollapse(Intent)` is only used below Android 14, so the lint rule is suppressed there (1 error).
  - `remember { Repo.init(ctx) }` returned Unit in three screens; it now returns `true` (3 errors).
  - Notification layouts keep `android:tint` because they are RemoteViews, which the system inflates and which do not support `app:tint`
    (4 errors, marked `tools:ignore`).
- Added `scripts/setup_python_checks.ps1` / `.sh` and `tools/requirements.txt`: checks Python, installs only the missing packages
  (`cryptography`, `tzdata`; Python itself through winget on Windows), then runs the three reference checks.
- Added `docs/ROADMAP.md` and `docs/PROJECT_SPEC.md` to the repository, with a progress table in the roadmap.
- Tests: `PrivilegeReportTest` (counting, fix commands, report text, and a check that the scripts use the same package and component
  names as the app).

## 0.0.0-base

The starting point for Savah. A copy of the earlier automation app, renamed and trimmed.

- Renamed: app name Savah, package and application ID `savah.assistant`, backup files `.svx`.
- New logo and icons: adaptive launcher icon, themed (monochrome) icon, splash and notification icons.
- Removed: the website and its server code, terms and policies screens, accounts and Google sign-in, the in-app updater,
  the old mascot and branding, the repository workflows, and the `INTERNET` and `REQUEST_INSTALL_PACKAGES` permissions.
  The app no longer uses the network at all.
- Release signing no longer reads the old key vault. See `app/build.gradle.kts` for the new optional setup.
- Added: `WRITE_SECURE_SETTINGS`, `PACKAGE_USAGE_STATS`, `READ_LOGS` and `DUMP` in the manifest, and `scripts/setup_adb.*`
  to grant them and the other special permissions over ADB.
- Checked: backup, schedule and notification-rule reference checks pass (18, 43 and 45 checks).
