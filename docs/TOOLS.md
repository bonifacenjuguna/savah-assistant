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
| `echo` | low | Repeats a text (1 to 5 times, optionally in capitals). Changes nothing. A weak tree, or `use_ocr: true`, adds the words read by OCR (Android 11+, 500 characters). |
| `add_to_list` | medium | Adds items to a list. Try `{"tool":"add_to_list","args":{"items":"milk, eggs and bread"}}`. |
| `show_list` | low | Shows one list, or `all`. |
| `tick_item` | medium | Ticks or unticks an item. |
| `remove_list_item` | medium | Removes one item. |
| `clear_list` | medium | Empties a list, or only ticked items (`done_only`). |
| `benchmark_model` | medium | Tests how fast an imported model runs (`model`, `gpu`). |
| `benchmark_results` | low | Shows saved model tests. |
| `ask_data` | low | Answers questions about tasks, notes, reminders, events and lists. Try `{"tool":"ask_data","args":{"question":"what's due tomorrow"}}`. |
| `teach_phrase` | medium | Teaches a phrase and what it means. Try `{"tool":"teach_phrase","args":{"phrase":"movie time","means":"volume 80"}}`. |
| `forget_phrase` | medium | Forgets a taught phrase. |
| `list_phrases` | low | Lists taught phrases. |
| `fix_grammar` | low | Fixes capitals, apostrophes, doubled words and a/an. |
| `predict_text` | low | Finishes a sentence from what you usually say. |
| `learning_stats` | low | What has been learned. |
| `learning_forget` | medium | Forgets one sentence or correction. |
| `correct_text` | low | Corrects a text with your dictionary and app names (usable on OCR or typed text in flows). |
| `dictionary_add` | medium | Remembers "when you hear X, I mean Y". |
| `dictionary_remove` | medium | Removes one entry. |
| `dictionary_list` | low | Lists your entries. |
| `spell_check` | low | Is a word known, and what sounds like it. |
| `find_words` | low | Words by pattern (`c?t*`) or from letters (`mode: letters`). |
| `listen` | medium | Listens to one spoken sentence, offline, and gives the words (`seconds` 3 to 20, `tidy` writes digits). The history keeps only the word count. |
| `speech_status` | low | Is voice ready: model and microphone. |
| `speech_accuracy` | medium | Scores `heard` against `expected`; with `condition` (quiet or noisy) the result is saved in a note. |
| `speech_report` | low | Average accuracy and delay of the saved speech tests. |
| `speak` | medium | Says a text aloud with an offline voice. The history keeps only the letter count. |
| `stop_speaking` | low | Stops Savah talking. |
| `voice_out_status` | low | Is there a voice to speak with, and why it would stay quiet. |
| `set_voice_replies` | medium | Replies `off`, `short` or `full`, `speed` 0.5 to 2, `headphones_only`, `follow_up`, `speak_reminders`. |
| `voice_stats` | low | How many spoken commands ran, failed or needed a tap, and how long they took. |
| `ask_aloud` | medium | Asks a question aloud and listens (`expect` words or yes_no, `seconds` 3 to 20). |
| `voice_turn` | medium | One whole spoken command: listen, check, do, answer. `text` tries it without the microphone. |
| `get_time` | low | Tells the date and time (`iso`, `time` or `date`). Changes nothing. |
| `log_note` | medium | Writes a note into Savah's own log. The only side effect. |
| `create_task` | medium | Adds a task to Menu > Plan > Tasks (Step 2.2). Refuses an empty title, a due time in the past and a second open task with the same title (unless `allow_duplicate` is true). |
| `update_task` | medium | Changes a task by its number: `title`, `notes`, `done`, `due` (`none` removes it). Only what is given changes (Step 2.2). |
| `create_note` | medium | Saves a note (`title`, optional `body`) to Menu > Plan > Notes (Step 2.2). |
| `search_notes` | low | Finds notes that contain every word of `query` (capitals and accents ignored). Changes nothing (Step 2.2). |
| `set_reminder` | medium | Shows a notification at `at` (`2026-12-31 18:30`) (Step 2.3). |
| `create_event` | medium | Adds an event to the phone's calendar (Step 2.4). `start` `2026-12-31` is all-day, `2026-12-31 18:30` is timed. Refuses a past start, an end before the start and the same event twice (unless `allow_duplicate`). |
| `list_events` | low | Lists calendar events from a date (default today) for 1 to 14 days. Changes nothing (Step 2.4). |
| `notification_center` | low | Counts notifications. |
| `clear_notifications` | medium | Clears low-priority notifications. |
| `clear_shown_reminders` | medium | Removes reminders already shown. |
| `split_bill` | low | Splits a bill between people, with an optional tip. |
| `discount_price` | low | Price after a percentage discount. |
| `loan_payment` | low | Monthly payment of a loan. |
| `fuel_cost` | low | Fuel cost of a trip. |
| `add_days` | low | The date some days after (or before) a date. |
| `age_from_date` | low | Age in full years from a birth date. |
| `time_between` | low | Hours and minutes from one clock time to another. |
| `number_stats` | low | Count, sum, average, lowest and highest of a list of numbers. |
| `overdue_tasks` | low | Open tasks whose due time has passed. |
| `tasks_due_soon` | low | Open tasks due within some days. |
| `next_reminder` | low | The next reminder that is waiting. |
| `run_scenarios` | medium | Runs the 10 golden scenarios (Step 4.4). Also a button on the Tools page. |
| `suggest_next_task` | low | Picks the open task to do next. |
| `focus_plan` | low | Plans 25 minute focus blocks for open tasks. |
| `read_screen` | low | Lists the elements on a supported app's screen as a tree (Step 3.2). Changes nothing. |
| `shizuku_command` | medium | Runs one fixed command with adb rights through Shizuku (Step 3.3). Keys fall back to Accessibility. |
| `open_app` | low | Opens an installed app by name or package (Step 1.2). Unknown or ambiguous names fail with a clear message and open nothing. |
| `battery_status` | low | Battery level and charging. |
| `storage_status` | low | Free and total storage. |
| `network_status` | low | Wi-Fi, mobile data or offline. |
| `flashlight` | medium | Torch on or off. |
| `set_volume` | medium | Media volume in percent. |
| `media_control` | medium | Play or pause, next, previous. |
| `vibrate` | low | A short buzz, handy as a flow signal. |
| `copy_text` | medium | Copies text to the clipboard. |
| `open_settings_page` | medium | Opens a settings page. |
| `open_link` | medium | Opens a web link. |
| `list_tasks` | low | Open tasks with numbers. |
| `list_reminders` | low | Waiting reminders. |
| `cancel_reminder` | medium | Removes a reminder. |
| `delete_task` | high | Deletes a task, after your yes. |
| `delete_note` | high | Deletes a note, after your yes. |
| `daily_briefing` | low | Today in one message. |
| `calculate` | low | Calculator. |
| `convert_units` | low | Unit converter. |
| `days_between` | low | Days between two dates. |
| `random_pick` | low | Random choice. |
| `generate_password` | low | Strong password, kept out of history. |
| `hash_text` | low | SHA-256 of a text. |
| `text_transform` | low | Upper, lower, title, reverse, trim, word count. |
| `search_everything` | low | Search tasks, notes and reminders at once. |
| `complete_task` | medium | Tick a task. |
| `snooze_reminder` | medium | Snooze a reminder. |
| `week_agenda` | low | Seven-day overview. |
| `find_free_time` | low | Free time finder. |
| `productivity_stats` | low | Task and note statistics. |
| `clear_done_tasks` | high | Delete finished tasks, after your yes. |
| `show_notification` | medium | Notification, good for flows. |
| `share_text` | medium | Share sheet. |
| `dial_number` | medium | Dialler, you press call. |
| `compose_sms` | medium | Text draft, you press send. |
| `compose_email` | medium | Email draft, you press send. |
| `open_map` | medium | Open a place on the map. |
| `web_search` | medium | Browser search. |
| `set_alarm` | medium | Clock alarm. |
| `set_timer` | medium | Countdown timer. |
| `list_apps` | low | Installed apps. |
| `memory_status` | low | Free memory. |
| `screen_state` | low | Screen on or locked, for conditions. |
| `device_info` | low | Phone model and uptime. |
| `ringer_status` | low | Silent, vibrate or normal. |
| `find_element` | low | Says whether something is on the screen, and its switch state. |
| `tap` | medium | Taps an element; `switch` on or off; refuses Send, Pay, Delete and the like. |
| `tap_confirmed` | high | The same tap for risky buttons. Asks first; refused in flows. |
| `type_text` | medium | Types into a field. Never into passwords. |
| `scroll` | low | Scrolls forward or back. |
| `press_key` | medium | back, home, recents, notifications, quick_settings. |
| `wait_for` | low | Waits until words appear or go away. |
| `screen_tool_stats` | low | Success rate of each screen tool. |
| `test_dangerous` | high | Pretends to be dangerous and does nothing. It exists so Step 1.3 has something to guard. |
| `test_flaky` | low | Fails its first tries on purpose (`fail_first`, 0 to 5), then works. Changes nothing. It exists so the retries in Step 1.4 can be seen. |

Real phone tools (`open_app` first, Step 1.2) are added the same way: write the tool, add it to `BuiltInTools.all()`, add a row here.

## Task and note tools (Step 2.2)
Code: `tools/CreateTaskTool.kt`, `UpdateTaskTool.kt`, `CreateNoteTool.kt`, `SearchNotesTool.kt` (one tool per file: `tools/tool-checks` reads them that way), `tools/DataAccess.kt`
(where the tools get the database, the clock and the time zone; tests use pretend ones). Rules and finding notes: `data/TaskRepository.kt`, `data/NoteRepository.kt`, `data/DueDate.kt`.
All four work inside `withContext(Dispatchers.IO)` and the create and update tools check the database again afterwards (`verified` in the trace).

- **Task numbers.** Every result says `#N`. `update_task` needs that number (the Tasks screen shows no numbers yet; use the number from the result, or Developer > History).
- **Due time** (`due`): `2026-12-31` (due at 23:59 that day, so today is allowed), `2026-12-31 18:30` or `2026-12-31T18:30`, or `none` (update only: removes it). A time in the past, a date that does not exist,
  anything else (`tomorrow`) and a date more than 10 years away are refused with a message. The phone's own clock and time zone decide what "past" means.
- **Duplicates.** `create_task` refuses a title that an **open** task already has (capitals, extra spaces and line breaks do not matter) and says which task. A finished task does not count. `allow_duplicate: true` adds it anyway.
  The Tasks screen itself still lets a person add the same text twice.
- **Empty title / too long.** Refused before anything is saved (title 200, notes 2000, note text 5000 characters).
- **update_task** needs at least one of `title`, `notes` (an empty text clears them), `done`, `due`. An unknown number is `There is no task #N.` Nothing is saved when any part of the change is invalid.
- **search_notes**: every word of the query must be in the title or the text; notes with a word in the title come first, then the newest; `limit` 1 to 20 (default 5). No match is a normal answer, not a failure.

Try them: Developer > Tools > Check a call, for example `{"tool": "create_task", "args": {"title": "Buy milk", "due": "2027-01-05"}}`, then look at Menu > Plan > Tasks.

## Calendar tools (Step 2.4) and the Today page (Step 2.5)
Code: `tools/CreateEventTool.kt`, `tools/ListEventsTool.kt` (one tool per file), `calendar/EventRules.kt` (how events are written and which day they belong to),
`calendar/AndroidCalendarAccess.kt` (the phone's real calendar through Android's calendar provider; the same calendar the Calendar app shows), `calendar/DayPlanner.kt` (the Today page rules).
Tests use a pretend calendar. Both tools work inside `withContext(Dispatchers.IO)`; `create_event` reads the event back afterwards (`verified` in the trace).

- **Permission.** Needs Calendar permission (READ and WRITE). Without it the tools fail with a sentence that says what to do: open **Menu > Plan > Today** and tap **Allow calendar** (or run `scripts\setup_adb.ps1`, which grants it). Nothing is saved and nothing crashes.
- **No calendar on the phone.** If there is no calendar that accepts events, `create_event` says so and saves nothing (open the Calendar app once and add an account or a local calendar). The event goes into the visible primary calendar first.
- **Start and end.** `start` is `2026-12-31` (an **all-day** event) or `2026-12-31 18:30` (timed). `end`: for a timed event a later date and time (default: 60 minutes after the start, at most 7 days); for an all-day event the **last day** as a date (default: one day, at most 30 days). Past starts, impossible dates, `none`, and mixing a date with a time are refused with a message.
- **Duplicates and overlaps.** The same title (capitals and spaces ignored) at the same start is refused unless `allow_duplicate` is true. An event that overlaps another timed event is still added, and the message ends with `Overlaps: 'Name'.`. All-day events never overlap anything.
- **list_events**: `date` (default today) and `days` 1 to 14 (default 1); at most 30 lines, then `... and N more.` No events is a normal answer.
- **Today page** (Menu > Plan > Today, `--es screen today`): one scrolling page for a day with Previous / Today / Next. Sections: Overdue (open tasks due before today, today only), All day, Schedule (timed events, reminders and tasks with a time, in time order), Due today (tasks saved with a date only; finished ones last and crossed out). Overlapping events are marked in red with the names they overlap; a day with 8 hours or more of event time (overlaps counted once) says `busy day`. An empty day says `Nothing planned for this day.` Without the calendar permission the page still shows tasks and reminders and offers **Allow calendar**.

Try them: Developer > Tools > Check a call, for example `{"tool": "create_event", "args": {"title": "Dentist", "start": "2026-12-28 09:30", "location": "Main street"}}`, then open the phone's Calendar app, and `{"tool": "list_events", "args": {"date": "2026-12-28"}}`.

## Screen reading (Step 3.2)
`{"tool": "read_screen", "args": {"delay_seconds": 5}}`, then switch to the app within 5 seconds (or Developer > Console > **Read screen in 5 s**).
The app must be in Supported Apps, with Accessibility and the Accessibility engine on. Password fields are hidden. At most 120 lines. Fewer than 3 useful elements is reported as a **weak tree**.
The history keeps only the summary line; the full tree goes to the app log (so Console > Share includes it).

## Screen actions (Steps 4.1 and 4.2)
They work only in Supported Apps. `delay_seconds` gives you time to switch apps. Each action looks, acts once, then looks again
for up to about 3 seconds. Give `expect`, `expect_gone` or `switch` to say what must happen; without them any change counts
(a ticking clock also counts, so prefer saying what you expect). Not seen = `not verified`, and a flow stops there.
Developer > Console shows what was gone and new. The action history keeps only counts, but it does keep the call itself,
including text given to `type_text`.

## Shizuku (Step 3.3)
Optional. Install the Shizuku app, start it (its own screen explains wireless debugging or gives the adb command), then Privilege Status > Shizuku > tap to allow. It must be started again after every phone restart.
Calls: `{"tool": "shizuku_command", "args": {"command": "whoami"}}`, `{"command": "get_setting", "setting": "screen_off_timeout"}`, `{"command": "key", "key": "home"}`, `{"command": "open_settings"}`.
The list lives in `shizuku/ShellCommands.kt`. No typed text reaches the shell.

## Tools inside flows (Step 4.0b)
Flow step **Run tool**: `{"tool": "create_task", "args": {"title": "Buy milk"}}`. `answer={...}` keeps the reply in {answer}. `{variables}` work inside text values. High-risk tools are refused.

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

## The executor and the verifier (Step 1.4)
`ToolRunner.run` is the executor. Every run writes a **trace**, shown under the result on the Tools screen and in the Dev Console:

`proposed -> approved -> executed -> verified -> reported`

The stages are: `proposed` (the call arrived), `rejected` (invalid), `declined` (a high-risk tool was not confirmed), `approved` (confirmed, or low/medium risk),
`executed` (a try worked), `failed` (a try failed), `retried` (another try starts), `verified` / `not verified` / `not checked` (the tool's own check) and `reported`.

**Retries** (`ToolSpec.retries`, at most 3, with a growing pause between tries):
- Only a failure marked retryable, or a timeout, is retried. A crash or a plain failure (for example "no such app") is not.
- **A high-risk tool is never retried:** your one yes covers one try.
- A failed check is reported, never retried, because repeating an action that did work could do it twice.
- Example of a failing run: `proposed -> approved -> failed -> retried -> failed -> retried -> failed -> reported`.

**Verification** (`Tool.verify`, run only after a success, with its own 4 s limit): the tool looks at the phone and says whether its `expect` sentence came true.
- `verified`: seen. `not verified`: looked for and not seen, so the report is a failure ("NOT verified: ..."). `not checked`: the tool has no check, or the phone
  cannot be looked at right now (never a failure).
- `open_app` checks that the app really is in front, for up to 2.5 s. It needs **Accessibility** on; without it the result is "not checked".

Try it: Developer > Tools > Check a call, paste `{"tool": "test_flaky", "args": {"fail_first": 2}}` and tap Run.

## The action log and replay (Step 1.5)
Code: `tools/ActionLog.kt` (the saved list, the comparison and the replay), `ui/ActionHistoryPanel.kt` (the tab), `ui/ToolApproval.kt` (the one confirmation box,
shared by the Tools screen and Replay).

**What is saved.** `ToolRunner.run` tells a *recorder* about every run, whatever way it ended, so nothing goes unwritten. Each entry holds the call (as JSON, so it
can be run again), the outcome, the message, the check, the number of tries, the time it took and the full trace. A replay is saved too, with "replay of #N".

| Outcome | Meaning |
|---|---|
| `ok` | It ran and, if the tool could check, the result was seen. |
| `failed` | It ran (maybe after retries) and failed. |
| `not verified` | It ran, but the check looked for the result and did not see it. |
| `rejected` | The call was invalid (unknown tool, wrong or missing argument). Nothing ran. |
| `declined` | A high-risk tool was not confirmed. Nothing ran. |

**Where it lives.** Since 0.0.7-beta.1 (Step 2.1) in the database `savah.db` (table `action_log`, see `docs/DATABASE.md`), in the app's private folder, the newest 200 kept.
It never leaves the phone and is not in any backup. If it cannot be written, the run still works and the Console says so. Before 0.0.7-beta.1 it was a text file
(`action_log.jsonl`); that file is read once at the first start and moved into the database with its old entry numbers, then deleted.

**Developer > History** shows the list, newest first. Tap an entry for its trace. **Replay** runs the saved call again; **Copy call** copies its JSON; **Copy all**
copies the whole list as text; **Clear** asks first and then empties it.

**Replay.** It goes through `ToolRunner` like any other call: the call is validated again (against the tool as it is today), and a high-risk action asks you
for confirmation again (no yes is remembered; no answer means it does not run). Then it compares with the saved entry and says `SAME`, or `DIFFERENT` with the lines that
changed: the result, the message, the check and the steps. The time of the run and how long it took are never compared.
Some differences are expected: `get_time` always says a new time.

Try it: run `{"tool": "echo", "args": {"text": "hello", "times": 2}}` in Developer > Tools, open Developer > History and tap Replay.

## Voice (Step 5.2)
`listen` works while Savah is on screen; Android gives a background app silence, and the tool says so. In a flow: `words={"tool": "listen"}` keeps the sentence in `words` (treated as private).

## Voice in and out (Step 5.3 + 5.4)
`voice_turn` takes what was heard through the same rules as the Home box, then `VoicePolicy` decides:

- **Runs at once:** reading things, and easy-to-undo changes (torch, volume, timer, alarm, opening a draft or a page).
- **Asks "yes or no":** other changes, anything that removes, screen taps and typing, and whatever was not heard clearly.
- **Never by voice:** high-risk tools. They need the confirmation dialog (from a tool run there is none, so they are refused).

A question waits two minutes. Say "stop" to end, "repeat" to hear the last reply, "help" for examples. Yes and no also work in Swahili.
Speaking uses offline English voices only, one sentence at a time, and never while the microphone is open.
Limits: it works while Savah is on screen, and there is no wake word. Everything is on screen in Menu > Voice > Voice Control; trust level is set only there.

## Not built yet
Moving the action log into the database (Step 2.1). The Brain that proposes calls (Phase 5).

## Quick tools (offline, low risk)

- `percent_of`: What percent one number is of another.
- `percent_change`: Percent rise or fall between two numbers.
- `compound_interest`: Value of savings with monthly compounding.
- `savings_goal`: Months needed to reach a savings goal.
- `prime_factors`: Prime factors of a whole number.
- `number_base`: Shows a whole number in binary, octal and hex.
- `roman_numeral`: Writes 1 to 3999 as a Roman numeral.
- `text_stats`: Counts words, characters, lines and reading time.
- `extract_links`: Pulls web links out of a text.
- `extract_emails`: Pulls email addresses out of a text.
- `sort_lines`: Sorts lines A to Z.
- `unique_lines`: Removes repeated lines.
- `find_replace`: Replaces every match of some text.
- `base64_encode`: Turns text into Base64.
- `base64_decode`: Reads Base64 back into text.
- `url_encode`: Makes text safe to put in a web address.
- `make_id`: Makes a random unique ID.
- `password_strength`: Rates a made-up example password. Do not enter real ones.
- `weekday_of`: Which day of the week a date is.
- `workdays_between`: Monday to Friday days from start to end, both counted.

In a Run tool step, "#{name}" turns the saved answer into a number (the first number in it).

- `notification_center`: counts notifications. `clear_notifications` (medium): clears low-priority ones.
- `brain_plan`: previews the calls for a sentence (brain: rule or fake). Runs nothing.
- `quick_command` (medium): runs low and medium tools from a plain sentence (offline rules).

- `tax_add`: Price with tax added.
- `tax_remove`: Price before tax was added.
- `tip_amount`: Tip and total for a bill.
- `profit_margin`: Profit and margin from cost and price.
- `unit_price`: Price for each unit.
- `simple_interest`: Simple interest over some years.
- `hourly_to_salary`: Yearly pay from an hourly rate (52 weeks).
- `rectangle`: Area and edge of a rectangle.
- `circle`: Area and circumference of a circle.
- `triangle_side`: Longest side of a right triangle.
- `speed`: Speed from distance and time.
- `travel_time`: Time a trip takes at a speed.
- `download_time`: Time to download a file.
- `electricity_cost`: Cost of running a device.
- `days_until`: Days from today to a date.
- `leap_year`: Whether a year is a leap year.
- `week_number`: ISO week number of a date.
- `month_end`: Last day of the month of a date.
- `reverse_text`: Writes text backwards.
- `title_case`: Capitalises Each Word.
- `slugify`: Makes a web-friendly name.
- `initials`: First letter of each word.
- `word_frequency`: The most used words.
- `number_lines`: Numbers each line.
- `remove_blank_lines`: Drops empty lines.
- `extract_phones`: Pulls phone numbers out of a text.
- `extract_numbers`: Pulls numbers out of a text.
- `palindrome`: Whether text reads the same backwards.
- `dice_roll`: Rolls a die with any number of sides.
- `coin_flip`: Heads or tails.
