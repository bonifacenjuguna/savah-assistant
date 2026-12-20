# Smoke test: 3 minutes on the phone after every build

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

When a build adds a screen or a permission, add its taps here in the same commit.
