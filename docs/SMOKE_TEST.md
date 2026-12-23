# Smoke test: 3 minutes on the phone after every build

> ✅ 2026-12-23: the owner confirmed every tap below up to S99 passed (0.0.21-beta.2). Run them again after changes that touch them.

Tests find logic mistakes. This list finds the things that only look or feel wrong. Do it after `gradlew :app:assembleDebug` and `adb install -r`.
`.\scripts\quality.ps1 -Device` builds, installs and prints this list for you.

| # | Do this | You should see |
|---|---|---|
| 1 | Open Savah | Home appears, no crash, no blank screen |
| 2 | Settings > About | The version in `docs/HANDOFF.md`, your phone model, Android 13 |
| 3 | Menu > Your data and safety > Privilege Status | Tier 0 to 2 green. Shizuku and Device Owner grey |
| 4 | Menu > More > Developer > Console > Add line | The line appears within a second |
| 5 | Developer > Console > Handled error | A red "Last crash or handled error" card and a log line |
| 6 | Rotate the phone while in Dev Console | The log is still there, nothing resets |
| 7 | Developer > Console > Crash test > Crash | The app closes. Reopen it, open Developer > Console: the crash row is there |
| 8 | PC: `adb shell pm revoke savah.assistant android.permission.READ_LOGS` | Within 2 seconds Privilege Status shows "Read logs" red |
| 9 | PC: `.\scripts\setup_adb.ps1 -EnableAccessibility` | Ends with 0 failed. The row is green again |
| 10 | Open each tab: Home, Automate, Overlay, Settings | Each opens without a crash |
| 11 | Menu > Notifications | Opens. If the notification listener is on, no warnings |
| 12 | Lock and unlock the phone, reopen Savah | Still works, Accessibility still green in Privilege Status |
| 13 | Developer > Console > All levels | Four new lines: grey (D), normal with a coloured tag (I), amber (W), red (E). The time is dimmed |
| 14 | Developer > Console > Handled error | The error line and its stack lines under it are all red. Rotate the phone: colours stay |
| 15 | Developer > Tools > Registered tools | 6 tools: echo, get_time, open_app and test_flaky green "low", log_note amber "medium", test_dangerous red "high". Tap echo: the schema opens |
| 16 | Tools > Check, with the example call; then change `echo` to `ecco`; then change `"times": 2` to `"times": 9` | OK in green. Then red "Unknown tool 'ecco'. Did you mean 'echo'?". Then red "'times' must be at most 5". Also try `test_dangerous` with a `label`: OK, and it says it would ask for your confirmation first |
| 17 | Developer > Tools > Registered tools > "Open an app": type `Chrome`, tap Run open_app | Chrome opens. Come back to Savah: a green line "Opened Chrome (com.android.chrome) (NN ms)" |
| 18 | Same box: type `chrmoe`, Run | Red "No installed app matches 'chrmoe'. Did you mean: Chrome?" and nothing opens |
| 19 | Check a call: `{"tool": "test_dangerous", "args": {"label": "x"}}`, tap Run | (Since 0.0.3-beta.1) a confirmation box opens; see taps #26 to #29. Cancel gives red "Not run. 'test_dangerous' is high risk. You declined, so nothing ran." |
| 20 | Developer > Console | The run lines are there: normal for the success, amber for the failures |
| 21 | Close Savah completely, open it again. Do this once with the phone in dark mode and once in light mode | The splash shows the Savah mark (hexagon with three gears), never the old "A V" mark. Same for the Leaks icon |
| 22 | Menu > More > Developer | (Since 0.0.5-beta.1 five tabs: Console, Events, Status, Tools, History.) In Console the buttons are one row you can swipe sideways, every word readable, and the log fills the rest of the page |
| 23 | Developer > Events, then scroll | The list scrolls inside its own box (at most 200 events). Clear empties it. The other tabs do not get longer |
| 24 | Open the side menu and scroll it | The Savah title, the master switch, the pages and About all move together. Nothing stays pinned |
| 25 | PC: `adb shell am start -n savah.assistant/.ui.MainActivity --es screen console` | Savah opens the Developer page on the Console tab |
| 26 | Developer > Tools > Check a call: paste `{"tool": "test_dangerous", "args": {"label": "x"}}`, tap Run | A box "Confirm a high-risk tool" with the tool, `label = x`, and two buttons: Cancel and Run it |
| 27 | In that box tap Cancel | The box closes. Red text: "Not run. 'test_dangerous' is high risk. You declined, so nothing ran." The Console has an amber line |
| 28 | Run the same call again, tap Run it | Green text ending in a time in ms (the tool does nothing, but it ran). Run it a third time: the box appears again (a yes is not remembered) |
| 29 | Run it again and tap outside the box (or press Back), then run it and wait 60 seconds | Both times nothing runs and you see "You declined" or "No answer within 60 s" |
| 30 | Run `{"tool": "test_dangerous", "args": {"label": "x"}}` and turn the phone sideways while the box is open | The box goes away and the red text says the screen was turned and nothing ran |
| 31 | Check this call: `{"tool": "echo", "args": {"text": "hi"}} ok you`. Then look at the Tools screen buttons and the side menu switch | Red "There is extra text after the JSON". Check, Run and Example are full-width, one per line, labels readable. The switch text shows both lines ("Everything is running") |
| 32 | Developer > Tools > Check a call: paste `{"tool": "test_flaky", "args": {"fail_first": 2}}`, tap Run | Green "Worked on try 3. (NN ms) after 3 attempts" and under it `proposed -> approved -> failed -> retried -> failed -> retried -> executed -> not checked -> reported` |
| 33 | Same, with `"fail_first": 5` | Red "Planned failure 3 of 5. (NN ms) after 3 attempts" and `... failed -> retried -> failed -> retried -> failed -> reported` (it gives up after 3 tries) |
| 34 | Accessibility on. Box "Open an app": `Chrome`, Run open_app. Come back to Savah | Green "Opened Chrome ..." then "Verified: Chrome is in front." and a trace with `verified` |
| 35 | Turn Accessibility off for Savah (phone Settings), Run open_app Chrome again | Still green, but no "Verified" line and the trace says `not checked`. Turn Accessibility back on afterwards |
| 36 | Run `{"tool": "test_dangerous", "args": {"label": "x"}}`: once Cancel, once Run it | Cancel: `proposed -> declined -> reported`. Run it: `proposed -> approved -> executed -> not checked -> reported` (it never repeats, even if it failed) |
| 37 | Developer > Console after those runs | Each run has its normal line and a second indented line with the trace |
| 38 | With Accessibility on (Settings > Accessibility > Savah), reinstall from the PC: `adb install -r .\app\build\outputs\apk\debug\app-debug.apk`. Wait 10 seconds, then look at Settings > Accessibility > Savah | Still **On**. In Savah: Developer > Console shows a `Keeper` line ("Savah switched it back on" if Android had turned it off) |
| 39 | Turn Accessibility off for Savah in phone Settings, then open Savah | Within a few seconds it is **On** again. Console: `Keeper: Accessibility was OFF (Savah was opened). Savah switched it back on.` |
| 40 | Developer > Status > Accessibility: turn **Keep Accessibility on** off. Turn Accessibility off in phone Settings, open Savah | It stays Off (the Console says the keeper is off). Turn the switch back on afterwards |
| 41 | Close Savah completely and open it, in light mode and in dark mode (and in Settings > Theme try Light, Dark and AMOLED, closing and reopening each time) | The splash shows only the hexagon mark, no white circle or box behind it: dark mark on the light splash, white mark on the dark ones |
| 42 | Developer > Tools > Check a call: tap Example, then Run. Then open Developer > History | The newest entry at the top: `#N  echo`, a green `ok`, the call JSON, `hello hello` and `proposed -> approved -> executed -> not checked -> reported`. The five tab labels are whole in light, dark and AMOLED |
| 43 | History: tap that entry, then tap Copy call | The entry opens: every trace step on its own line, `1 try, NN ms`. Copy call says "Call copied" (paste it anywhere to see the JSON) |
| 44 | History: tap Replay on the echo entry | A box at the top, green: `Replay of #N: SAME. ok: hello hello` and the trace. A new entry appears, `replay of #N` |
| 45 | Tools: run `{"tool": "test_dangerous", "args": {"label": "x"}}` and tap Run it. In History tap Replay on that entry | The confirmation box appears AGAIN. Tap Cancel: red `Replay of #N: DIFFERENT`, `Result: was ok, now declined`. Nothing ran. Replay it again and tap Run it: green `SAME` |
| 46 | Tools: run `{"tool": "get_time", "args": {"format": "time"}}`, wait a few seconds, Replay it in History | `DIFFERENT` with `Message: was "HH:MM:SS", now "HH:MM:SS"` (a new time is expected) |
| 47 | Close Savah completely, open Developer > History. Rotate the phone | The entries are still there. The list scrolls inside its own box; the tab bar and the buttons do not move |
| 48 | History > Copy all, paste it into any text field | Text like `#1 2026-12-19 14:03:22 echo [ok]`, then `call:`, `message:`, `steps:` for each entry |
| 49 | History > Clear > Clear | A question first. After Clear the list says "No actions saved yet" |
| 50 | Install the debug build, open Savah, then Developer > Console | A normal line `I/LeakWatch: Leak Watch is on (debug build): ...` near the top of this session |
| 51 | Rotate the phone once (Savah recreates its screen), wait 8 seconds, look at Developer > Console | One normal line `LeakWatch: nothing leaked (1 checked: MainActivity)`. If you see an **amber** line naming `MainActivity` instead, that is a real leak: send me that line |
| 52 | Developer > Status > Leak Watch | Three rows: counts (`Watched N, freed N, still in memory 0, waiting 0`) with a green `clean` label, **Check now** and **Reset counts** |
| 53 | Phone Settings > Accessibility > Savah: switch it Off, wait 8 seconds, switch it On, open Savah, Developer > Console | A `LeakWatch:` line for `SavahAccessibilityService (service)`: either `nothing leaked (...)` or an amber one. Both are fine to send me; amber means Android or Savah kept the old service in memory |
| 54 | Developer > Status > Leak Watch > Check now (right after tap #51 or #53, within 5 seconds) | The row says `Nothing is due yet (N waiting)`. Wait 8 seconds and tap again: `Checked N: N freed, 0 leaked` |
| 55 | Leak Watch > Reset counts. Then Menu > More > Developer > Status > Copy diagnostics, paste it anywhere | Counts are back to 0. The pasted text has a `Leak Watch` block (`Watched ..., freed ..., leaked ..., still in memory ...`) |
| 56 | Install, open Savah, wait 5 seconds, Developer > Console | A normal line `Database: Opened savah.db (schema 1): N tasks, 0 notes, 0 reminders, N saved actions`. The first start after the update also has `Database: Moved N saved action(s) from action_log.jsonl into the database ... The old file was removed.` (only that once). An amber `Could not ...` line is a problem: send it to me |
| 57 | Developer > History | The same entries as before the update, same `#N` numbers, newest first. Tap one: its trace is still there |
| 58 | History: tap Replay on an echo entry | Green `SAME`. A new entry `replay of #N` appears at the top with a higher number than all old ones |
| 59 | Menu > Plan > Tasks. Type `Buy milk`, tap Add task | The task is at the top with an empty box, the text field is empty again, the line under the list says `1 open, 0 done` |
| 60 | Add `Call the dentist`. Tick the box of `Buy milk` | `Buy milk` moves below `Call the dentist` and is crossed out. The line above the list says `1 open, 1 done` |
| 61 | Close Savah completely (swipe it away), open it again, Menu > Plan > Tasks. Rotate the phone | Both tasks are still there in the same order. The list scrolls inside its own box (add 12 more tasks to see it); the add box and the buttons do not move |
| 62 | Clear the text field: the Add task button is grey. Type only spaces: still grey. Paste a text longer than 200 characters | The field stops at 200 characters. Nothing is added by an empty title |
| 63 | Tap the bin on one task. Tick another, tap Delete finished | The bin removes that task at once. Delete finished asks first (`Delete finished tasks?`, with the number): Cancel keeps it, Delete removes it |
| 64 | Developer > History > Clear > Clear. Developer > Tools > Example > Run. Open History | Only the one new entry, and its `#N` is higher than every number you saw before (numbers are never used twice) |
| 65 | From the PC: `adb install -r .\app\build\outputs\apk\debug\app-debug.apk`, then open Menu > Plan > Tasks | The tasks you left are still there (an update keeps the database) |
| 66 | Developer > Tools > Check a call. Paste `{"tool": "create_task", "args": {"title": "Buy milk", "due": "2027-01-05"}}` and tap Run. Then open Menu > Plan > Tasks | Green `Added task #N: Buy milk (due 2027-01-05 23:59)`, then `Verified: Task #N is in the database.` and a trace with `verified`. The task is on the Tasks screen with `Due Tue 5 Jan, 23:59` under it (use any date after today if that one has passed) |
| 67 | Run the same call again | Red `A task named 'Buy milk' is already open (#N). Nothing was added. Use allow_duplicate=true to add it anyway.` Still one `Buy milk` on the Tasks screen |
| 68 | Run `{"tool": "create_task", "args": {"title": "buy   MILK", "allow_duplicate": true}}` | Green `Added task #M: buy MILK`. Two tasks on the screen |
| 69 | Run `{"tool": "create_task", "args": {"title": "Late", "due": "2020-01-01"}}`, then `{"tool": "create_task", "args": {"title": "   "}}` | First: red `The due time 2020-01-01 23:59 is in the past...`. Second: red `Not run. The call is invalid` and `'title' must not be empty`. Neither task appears on the screen |
| 70 | Run `{"tool": "update_task", "args": {"id": N, "done": true}}` with the N from tap #66 | Green `Updated task #N: marked done`. On the Tasks screen that task is crossed out and has moved down |
| 71 | Run `{"tool": "update_task", "args": {"id": N, "due": "none", "notes": "from the tool"}}` | Green `Updated task #N: notes changed, due time removed`. The `Due ...` line is gone from that task |
| 72 | Run `{"tool": "update_task", "args": {"id": 9999, "done": true}}`, then `{"tool": "update_task", "args": {"id": N}}` | Red `There is no task #9999.` Then red `Nothing to change: give title, notes, done or due.` |
| 73 | Run `{"tool": "create_note", "args": {"title": "Shopping", "body": "milk, eggs, bread"}}` and `{"tool": "create_note", "args": {"title": "Café plans", "body": "meet at noon"}}` | Green `Saved note #1: Shopping` and `Saved note #2: Café plans`, each with `Verified: Note #N is in the database.` |
| 74 | Menu > Plan > Notes | Both notes, newest first (`#2` above `#1`), with the first words of each text. Tap one: it opens and shows all of its text and when it was saved. Tap again: it closes |
| 75 | Run these three, one after the other: `{"tool": "search_notes", "args": {"query": "milk"}}`, then `{"tool": "search_notes", "args": {"query": "cafe"}}`, then `{"tool": "search_notes", "args": {"query": "zebra"}}` | `Found 1 note for 'milk':` and `#1 Shopping: milk, eggs, bread`. Then `Found 1 note for 'cafe':` and `#2 Café plans: meet at noon` (the accent does not matter). Then green `No notes match 'zebra'.` |
| 76 | Notes screen: type `milk` in the search box. Then clear it. Then tap the bin on a note | `1 of 2 notes match` with only Shopping. Cleared: both again. The bin removes that note at once |
| 77 | Developer > History. Tap Replay on the first `create_task` entry (the one that worked) | Red `Replay of #N: DIFFERENT`, `Result: was ok, now failed` (the task is already open now). Replay a `search_notes` entry: green `SAME` |
| 78 | Close Savah completely, open Menu > Plan > Tasks and Notes. Rotate the phone | Everything you added is still there, in the same order. The lists scroll in their own box |
| 79 | Toolbox > Roman numeral, type 2026, run | `MMXXVI` | |
| 80 | Toolbox > type time in Search tools, tap Get time | The date and time | |
| 81 | Flow with two Run tool steps: calculate 6*7 into a, then roman_numeral with #{a} | `XLII` | |
| 82 | Toolbox > Type what you want: 20% off 500 | `400` | |
| 83 | Toolbox box: torch on then timer 5 minutes, tap Work it out, then Do it | Torch turns on and a timer starts | |
| 84 | Toolbox box: save routine bed: torch off then alarm 7, Do it; tap Routine: bed | The plan shows torch off and an alarm | |
| 85 | Home: tap What next, then type torch on, Go, Do it | An answer, then the torch turns on | |

When a build adds a screen or a permission, add its taps here in the same commit.

## Step 2.4 and 2.5 calendar and Today
Use a date a few days ahead (replace 2026-12-28). Taps C1 to C8 and D1 to D4.
- C1: Savah has no calendar permission yet. Developer > Tools > Check a call: `{"tool": "list_events", "args": {}}`, Run. Red message: Calendar permission is off ... Allow calendar. (Skip if you already allowed it.)
- C2: Menu > Plan > Today, tap **Allow calendar**, allow it. The button and the red note go away.
- C3: Run `{"tool": "create_event", "args": {"title": "Dentist", "start": "2026-12-28 09:30", "location": "Main street"}}`. Green "Added event #N: Dentist (2026-12-28 09:30 to 10:30)." and "Verified: Event #N is in the phone's calendar."
- C4: Open the phone's Calendar app, go to that day: Dentist 09:30-10:30 at Main street is there.
- C5: Run the same call again. Red: "An event named 'Dentist' already starts then". Nothing new in the Calendar app. Add `"allow_duplicate": true` to add it anyway.
- C6: Run `{"tool": "create_event", "args": {"title": "Call", "start": "2026-12-28 10:00"}}`. Green, ending with "Overlaps: 'Dentist'."
- C7: Run `{"tool": "create_event", "args": {"title": "Holiday", "start": "2026-12-30", "end": "2026-12-31"}}`. It shows in the Calendar app as an all-day event on both days.
- C8: Run `{"tool": "create_event", "args": {"title": "Old", "start": "2020-01-01 10:00"}}`. Red, "in the past". Then `{"tool": "list_events", "args": {"date": "2026-12-28"}}` lists Dentist and Call.
- D1: Menu > Plan > Today shows today with a one-line summary. Use Next until 2026-12-28: Dentist and Call under Schedule, both marked "Overlaps" in red.
- D2: Add a task due on that date without time (`create_task` with `"due": "2026-12-28"`) and a reminder at 14:00 (`set_reminder`). Today for that day shows the task under Due today and the reminder in the Schedule in time order.
- D3: Open a day with nothing: "Nothing planned for this day." The page scrolls as a whole; rotate the phone and the day stays.
- D4: Phone Settings > Apps > Savah > Permissions > Calendar: Deny. Open Today again: tasks and reminders still show, with the Allow calendar button. Allow it again afterwards.

## Step 2.3 reminders
- S1: run `set_reminder` 2 minutes ahead; a notification appears.
- S2: set one 5 minutes ahead and restart the phone; it still appears.
- S3: repeat S1 with battery saver on.
- S4: Menu > Plan > Reminders lists your reminders.
- S5: set one 2 minutes ahead, delete it there; no notification appears.

## Step 3.1 and 3.2 privileges and screen reading
- P1: Menu > Privilege Status. "What Savah can do now": Read the screen is Ready, "Via Accessibility"; Force stop an app says "Needs Shizuku".
- P2: Add Chrome, Settings and Calculator to Supported Apps, and turn the Accessibility engine on.
- P3: Developer > Console > Read screen in 5 s, then open Settings. Come back: a tree of Settings is in the Console.
- P4: Repeat for Chrome and Calculator. Note any that says "Weak tree".
- P5: Run the chip again and stay in Savah: amber line "Savah itself is in front". Developer > History: the good runs show only a summary line.
- P6: On the PC run `adb shell am force-stop savah.assistant`, open Savah, wait 5 seconds, repeat P3. It works again (needs the Secure settings grant and "Keep Accessibility on").

## Step 3.3 Shizuku
Use Developer > Tools > Check a call with `{"tool": "shizuku_command", "args": {...}}`.
- Z1: Before starting Shizuku: `{"command": "key", "key": "home"}` goes home "through Accessibility instead".
- Z2: Same state, `{"command": "whoami"}`: red, says why.
- Z3: Install and start Shizuku. Privilege Status > Shizuku > tap, allow. The row turns green.
- Z4: Developer > Console > Shizuku test: shows `uid=2000(shell)`.
- Z5: `{"command": "get_setting", "setting": "screen_off_timeout"}` shows a number; `{"command": "open_settings"}` opens Settings.
- Z6: Stop Shizuku, repeat Z1: it falls back again, no crash.

## Step 4.0a Plan on Home
- H1: Home shows Plan with Today, Tasks, Notes, Reminders above Shortcuts. Each opens its page and Back returns.

## Step 4.0b Tools in flows
- T1: New flow, add step Run tool with `{"tool": "create_task", "args": {"title": "From a flow"}}`, run it. The task is in Tasks and in Developer > History.
- T2: Run tool `said={"tool": "echo", "args": {"text": "hi"}}`, then Show message `{said}`: shows hi.
- T3: Run tool `{"tool": "test_dangerous"}`: the step fails, nothing runs.

## Step 4.0c One look
- L1: Tasks, Notes, Reminders, Today look like Schedule; add, tick, open and delete still work; long lists scroll.
- L2: Search a task's word on Home: it appears under Tasks. Same for a note.
- L3: Activity and History > Tools shows actions run by a flow.

## Step 4.0d One backup
- B1: Backup & Restore > create a backup with Tasks, notes and reminders on. Delete one task, restore that file: the task is back, nothing is doubled.
- B2: Restore the same file again: nothing is doubled.

## Step 4.0e More tools (Home > Tools > Check a call, then Run)
- N1: `{"tool": "battery_status"}`, `{"tool": "storage_status"}`, `{"tool": "network_status"}` match the phone.
- N2: `{"tool": "flashlight", "args": {"state": "on"}}` then `off`; `{"tool": "vibrate", "args": {"ms": 500}}`.
- N3: Play music: `{"tool": "set_volume", "args": {"percent": 30}}`, `{"tool": "media_control", "args": {"action": "play_pause"}}`.
- N4: `{"tool": "copy_text", "args": {"text": "hello"}}` then paste; `{"tool": "open_settings_page", "args": {"page": "wifi"}}`; `{"tool": "open_link", "args": {"url": "https://example.com"}}`.
- N5: `{"tool": "list_tasks"}`, `{"tool": "list_reminders"}`, `{"tool": "daily_briefing"}`; `cancel_reminder` with a listed id.
- N6: `{"tool": "delete_task", "args": {"id": 1}}` asks first; in a flow it is refused. Same for delete_note.
- N7: `{"tool": "calculate", "args": {"sum": "(12+3)*4"}}` gives 60; try convert_units, days_between, random_pick, generate_password, hash_text, text_transform.
- N8: search_everything, complete_task, snooze_reminder, week_agenda, find_free_time (`{"minutes": 60}`), productivity_stats, clear_done_tasks (asks first).
- N9: show_notification, share_text, dial_number, compose_sms, compose_email, open_map, web_search (nothing is sent by itself).
- N10: set_alarm, set_timer, list_apps, memory_status, screen_state, device_info, ringer_status.

## Steps 4.1 + 4.2 Screen tools (add Settings to Supported Apps first; Home > Tools)
- S41: `{"tool": "open_settings_page", "args": {"page": "display"}}`, go back to Savah, then `{"tool": "find_element", "args": {"target": "Dark theme", "delay_seconds": 5}}` and switch to that page: found, with switch state.
- S42: `{"tool": "tap", "args": {"target": "Dark theme", "switch": "on", "delay_seconds": 5}}`: the theme goes dark, result says Verified.
- S43: Run S42 again: already on, nothing tapped.
- S44: `{"tool": "tap", "args": {"target": "Dark theme", "expect": "Banana", "delay_seconds": 5}}`: NOT verified, and only one tap happened.
- S45: `scroll` with `{"direction": "forward", "delay_seconds": 5}`, `press_key` with `{"key": "back", "delay_seconds": 5}`, `wait_for` with `{"text": "Display", "delay_seconds": 5}`. In a search box: `type_text` with `{"text": "wifi", "delay_seconds": 5}`.
- S46: In a flow, a Run tool step with S44 then a Show message step: the flow stops and no message shows.
- S47: Run S42 and `find_element` many times (a flow loop can do it), then `{"tool": "screen_tool_stats"}`.
- S48: Open Tools, switch to another app for a minute, come back: still on Tools. Change light/dark theme and come back: still on Tools.
- S49: Run `{"tool": "tap", "args": {"target": "Light theme", "delay_seconds": 5}}` on Settings > Display & Brightness, then come back: the result is shown, not "interrupted".
- S50: Menu > Supported Apps: the count says all are on; Settings is on without touching it. Chips show All, Yours, System, Background, Off.
- S51: Turn off one app, close Savah fully, open it again: still off, and it is listed under Off.
- S52: Three dots: try Newest installed, By category, then filter Yours and Turn off all shown / Turn on all shown.
- S53: Install any new app: it appears already on.
- S54: With a flow that starts when an app is opened: typing with the keyboard or pulling down the notification shade does not start it again.
- S55: With Light theme selected, run `{"tool": "tap", "args": {"target": "Dark theme", "delay_seconds": 5}}` and switch to Settings > Display & Brightness: it turns dark and says Verified. Then the same with "Light theme".
- S56: Home > Tools: Check a call is at the top. Tap Show all tools, search `theme` or `tap`, scroll inside the box, open a schema, then Hide the tools.
- S57 ✅: Run `{"tool": "read_screen", "args": {"delay_seconds": 5, "use_ocr": true}}`, switch to Settings: the result ends with the words seen by OCR.
- S58: Open Tasks, Notes (save one with New note), Reminders (tap Clear shown) and Today: headings and buttons are readable.
- S59 ✅: Tools: run `{"tool": "split_bill", "args": {"total": 100, "people": 4, "tip_percent": 10}}`: each pays 27.50. In Tasks, type in Search tasks: the list narrows.
- S60 ✅: Home > Tools > Run all scenarios: Settings opens, then Savah shows a table with 10 PASS or FAIL rows. The theme ends as it started.
- S61: Home > Toolbox: tap "What should I do next?", then Split a bill with 100, 4, 10 (each pays 27.50) and tap Copy.

- [x] Tools > brain_plan, text "opne chrome and then timer ten minutes": two numbered steps, nothing runs.
- [x] Tools > quick_command, "torch on and then battery": torch lights, battery shown.
- [x] Home bell: badge count matches the shade; try Snooze, Make task, Sweep.
- [x] Home box: "remind me to call mom", then reply "at 5pm": one reminder is offered.

## Step 5.2 Voice (Menu > Plan > Voice)
First, once: in the phone browser open alphacephei.com/vosk/models and download `vosk-model-small-en-us-0.15.zip`. Do not unzip it.
- S62 ✅: Tap Microphone and allow it. Tap Import model zip, pick the file: "Model ready: vosk-model-small-en-us-0.15".
- S63 ✅: Tap Speak, say "set a timer for ten minutes": the text shows `set a timer for 10 minutes` and "Would do: set timer 600". No timer starts.
- S64: Home > Speak, say "open chrome": the box fills. Chrome opens only after Go and Do it.
- S65: Accuracy test: record each sentence in a quiet room, then with noise (radio or TV). The two averages appear below.
- S66: Turn on aeroplane mode and repeat S63: it still works.
- S67: Home > Tools, run `{"tool": "listen"}` and speak. In Developer > History the entry says "Heard N word(s)", not your words.
- S68: Developer > Console > Brain > Fake. On Home type `battery status please now`: it says FakeBrain has no script. Set Brain back to Rules.


## Step 5.2b Speech accuracy (Menu > Plan > Dictionary)
- S69: Add "jon" means "John". It shows under Yours. Try "to" means "two": refused.
- S70: Voice > Speak "call jon": the text shows John, with "Fixed" and Undo fixes.
- S71: Speak, tap a wrong word, type the right one, Remember. Speak again: it is fixed.
- S72: Speak "open chrome remind me to call my mom at five pm": Would do shows two steps.
- S73: Tools: `{"tool": "correct_text", "args": {"text": "opun crome"}}` gives `open chrome`.
- S74: Tools: `{"tool": "find_words", "args": {"query": "s?v?h"}}` and `{"tool": "spell_check", "args": {"word": "recieve"}}`.
- S75: Accuracy test: record, note both percentages, tap any Teach button, record again.

## Step 5.2c Learning and recording
- S76: Speak, then Pause, say something, Resume: the paused words are missing. Send ends it. Cancel gives "Cancelled.".
- S77: Menu > Learning > turn on "I tap Send". Speak with a long gap in the middle: both halves arrive.
- S78: On Home type "call my mom", Go (twice). Then type "call": a chip offers "call my mom".
- S79: Speak, edit one wrong word by hand, Go. Do the same again. Learning shows it "in use".
- S80: Speak "open chrome scratch that open settings": only "open settings".
- S81: Whisper a command with Boost on, then off; note which is heard better.
- S82: Learning > Export, Forget everything, Import: the list returns.

## Step 5.3 + 5.4 Voice in and out (Home > Tools)
- S83: `{"tool": "voice_out_status"}` names a voice. `{"tool": "speak", "args": {"text": "Hello Boniface"}}`: you hear it.
- S84: `{"tool": "voice_turn", "args": {"text": "20% off 500"}}`: you hear the answer.
- S85: `{"tool": "voice_turn"}`, say "open chrome": Chrome opens. It never records its own voice.
- S86: `{"tool": "voice_turn"}`, say "add task buy milk". It asks; say "yes": the task appears in Tasks.
- S87: `{"tool": "ask_aloud", "args": {"question": "Shall I continue?", "expect": "yes_no"}}`: say "ndio" or "no": the result shows it.
- S88: `{"tool": "set_voice_replies", "args": {"headphones_only": true}}`, then speak without headphones: silent, with the reason. Set it back to false.
- S89: In aeroplane mode repeat S83: it still speaks.
- S90: Home box: `say good night` is offered and spoken after Do it; `be quiet` stops it.

## Voice Control Center (Home > Talk to Savah)
- S91: Status tab says "Ready to talk". Talk tab: tap the circle, say "good morning": you hear your day.
- S92: Say "add task buy milk". A "Waiting for you" card appears. Tap Do it: the task is in Tasks.
- S93: Say tab: search "timer", tap a line: it runs and shows in the conversation.
- S94: Shortcuts tab: "When I say" = good night, "Do this" = torch off then set volume to 0 percent. Save. Say "good night".
- S95: Settings: pick Hands free on the Talk tab, say "battery", then "what next" without tapping. Say "stop".
- S96: Type "speak slower", then tap Test voice in Settings: slower.
- S97: Settings > Speak reminders on. Type "remind me in 2 minutes to stretch", tap Do it, wait: you hear it. On silent you do not.
- S98: Status tab > add the Talk tile. Pull the shade and tap it: Savah opens and listens.
- S99: Hold the Savah icon > Talk: same. While listening, press Back: the recording stops.

## 0.0.22-beta.1 (Home box, type then Go; or Talk to Savah)
- S100: "it is too dark": torch on (tap Do it on Home).
- S101: "don't let me forget to call mum tomorrow at 5pm": reminder "Call mum", tomorrow 17:00.
- S102: "when i say movie time i mean volume 80", Do it. Then "movie time": volume 80.
- S103: In Talk: "set a timer for 5 minutes", then "make it 10": asks or starts a 10 minute timer.
- S104: "washa tochi", then "zima tochi".
- S105: "blorp", then "torch off", then tap Remember (Home). Then "blorp" offers torch off. Then "forget the phrase blorp".
- S106: "torch onn": previews torch on.
- S107: Tools: {"tool":"fix_grammar","args":{"text":"i dont have a apple on monday"}} gives "I don't have an apple on Monday".

## 0.0.22-beta.2: lists, dates, questions, phrases

| # | Do this | You should see |
|---|---|---|
| S108 | Home box: `add milk, eggs and bread to my shopping list`, Go, Do it | Added to shopping: milk, eggs, bread. |
| S109 | `got the milk`, Go, Do it | Ticked milk. |
| S110 | Menu > Plan > Lists. Tick, untick, Clear done | The list changes each time |
| S111 | `remind me to pay rent on 5 january`, Go, Do it | A reminder for 5 January 09:00 |
| S112 | `what's due tomorrow` and `when is my next reminder` | An answer straight away |
| S113 | Menu > Plan > Phrases: teach `movie time` = `volume 80`, then try `movie time` | set volume: 80, nothing runs |
| S114 | Search Home for `milk`, then `movie` | A Lists hit, then a Phrases hit |
| S115 | Back up, then restore | Lists and phrases are still there |

## 0.0.23-beta.1: UI/UX pass

| # | Do this | You should see |
|---|---|---|
| S116 | Open Home and scroll | Tiles two to a row under Plan, Voice, Automate, More. Nothing cut off. Check light and dark |
| S117 | Reminders > New reminder: `drink water`, when `in 20 minutes`, Save | "Reminder #N set for ...", and the row says "Today, HH:mm" |
| S118 | New reminder again, when `banana`, Save | A red message, the box stays open |
| S119 | Tasks: add `test`, tap its bin, Cancel. Tap the bin again, Delete | Cancel keeps it, Delete removes it |
| S120 | Notes: tap a bin. Phrases: tap a bin | Both ask first |
| S121 | Developer > History | The reminder from S117 is listed as set_reminder |
| S122 | Open the side menu | Groups Plan, Voice, Automate and more. Phrases is under Voice |
| S123 | Tasks: `call mum`, When `tomorrow at 5pm`, Add task | The row says "Due tomorrow, 17:00" |
| S124 | Search Home for `drink` (after S117) | A Reminders hit that opens Reminders |
| S125 | Today: tap Tasks, go back, tap Reminders | Each opens its page |
| S126 | Activity > Clear, then Cancel. Dictionary: tap a bin on a word of yours | Both ask first, Cancel keeps everything |
| S127 | Install over the old build, open Savah | It opens; tasks, notes and reminders are all still there |
| S128 | Tasks: add `upgrade test`, close Savah fully, open again | The task is still there |
| S129 | Talk to Savah: say or type `what's due tomorrow` | It answers as before |
| S130 | Home > Model test > Add model file, pick a small `.litertlm` | It copies, then the file is listed |
| S131 | Processor selected, tap the model | A result with load time, first word, speed and memory |
| S132 | Developer > History | benchmark_model is listed |
| S133 | Graphics chip selected, tap the model | A result, or a plain error. Note if the app closes |
| S134 | Tap the model's bin, Cancel | The model stays |
| S135 | Add all three models, tap Test all | Three results, then `Fastest so far` |
| S136 | Model test > Graphics chip, tap a model and wait | Within 2 minutes a result or a plain error, never an endless bar |
| S137 | Tap the bell | Each notification shows `just now`, `10 min ago` and so on |
| S138 | Tap the bell | Cards with app icons. Tap one: Open, Snooze 1h, Make task appear |
| S139 | Swipe one card away, then Clear all > Clear | Both leave the list and the phone's shade. Ongoing ones stay |
| S140 | Model test > Accuracy exam > Quick (8) | Scores for Rules, each model and Rules then model |
| S141 | Tap a score | Its mistakes show |
| S142 | Try your own: `it is dark in here` > See what each would do | Both answers; the torch stays off |
| S143 | Full (22), then Stop after this question | It stops |
