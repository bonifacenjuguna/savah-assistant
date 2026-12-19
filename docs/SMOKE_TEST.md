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
| 15 | Developer > Tools > Registered tools | 5 tools: echo, get_time and open_app green "low", log_note amber "medium", test_dangerous red "high". Tap echo: the schema opens |
| 16 | Tools > Check, with the example call; then change `echo` to `ecco`; then change `"times": 2` to `"times": 9` | OK in green. Then red "Unknown tool 'ecco'. Did you mean 'echo'?". Then red "'times' must be at most 5". Also try `test_dangerous` with a `label`: OK, and it says it would need confirmation |
| 17 | Developer > Tools > Registered tools > "Open an app": type `Chrome`, tap Run open_app | Chrome opens. Come back to Savah: a green line "Opened Chrome (com.android.chrome) (NN ms)" |
| 18 | Same box: type `chrmoe`, Run | Red "No installed app matches 'chrmoe'. Did you mean: Chrome?" and nothing opens |
| 19 | Check a call: `{"tool": "test_dangerous", "args": {"label": "x"}}`, tap Run | Red "Not run. 'test_dangerous' is high risk and needs your confirmation first" |
| 20 | Developer > Console | The run lines are there: normal for the success, amber for the failures |
| 21 | Close Savah completely, open it again. Do this once with the phone in dark mode and once in light mode | The splash shows the Savah mark (hexagon with three gears), never the old "A V" mark. Same for the Leaks icon |
| 22 | Menu > More > Developer | Four tabs: Console, Events, Status, Tools. In Console the buttons are one row you can swipe sideways, every word readable, and the log fills the rest of the page |
| 23 | Developer > Events, then scroll | The list scrolls inside its own box (at most 200 events). Clear empties it. The other tabs do not get longer |
| 24 | Open the side menu and scroll it | The Savah title, the master switch, the pages and About all move together. Nothing stays pinned |
| 25 | PC: `adb shell am start -n savah.assistant/.ui.MainActivity --es screen console` | Savah opens the Developer page on the Console tab |

When a build adds a screen or a permission, add its taps here in the same commit.
