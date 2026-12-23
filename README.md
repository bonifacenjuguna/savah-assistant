# Savah

> ## 🟢 0.0.21-beta.2 (5.3 + 5.4, batch 2: Voice Control Center) built, waiting for check (S91 to S99). 0.0.21-beta.1 ✅ gates passed. ➡️ Next: confirm, then Step 6.2.


An advanced on-device phone-control assistant for Android. Personal use, sideloaded, works offline.

**Version 0.0.21-beta.2** (started from 0.0.0-base). Steps 1.1 to 1.6, 2.1 to 2.5, 3.1 to 3.3, 4.0 to 4.2 are in: every app on by default in Supported Apps (system apps too, with filters and sorting), screen actions that check their own result (`tap`, `type_text`, `scroll`, `press_key`, `wait_for`, `find_element`), screen reading (`read_screen`), Shizuku commands (`shizuku_command`, optional), a per-job privilege list on Privilege Status, reminders (`set_reminder`, Menu > Plan > Reminders), the phone calendar (`create_event`, `list_events`) and a Today page that merges events, tasks and reminders (Menu > Plan > Today), and the task and note tools (`create_task`, `update_task`, `create_note`, `search_notes`) with a Notes screen (Menu > Plan > Notes), and a database (Room: tasks, notes, reminders and the action log) with a simple Tasks screen (Menu > Plan > Tasks), and a tool contract (registry, schemas, risk levels, argument checks), the first real tool, `open_app`, the risk gate (a high-risk tool only runs after you confirm it in a dialog), the executor (retries, outcome check, step-by-step trace), the action log with a Replay button (Developer > History), and Leak Watch (debug builds: a destroyed screen or service still in memory shows as an amber line in Developer > Console). The base the assistant is built on: a working automation engine (flows, triggers,
scheduler, notification rules, scripts, overlay, capture, backups, app lock) with its website, accounts and updater removed.

Dictionary (Menu > Plan > Dictionary): teach Savah your words; fixes are shown and can be undone.

Voice (Menu > Plan > Voice, offline): import a small Vosk model once, then tap Speak on Home. The words are put in the box; nothing runs until you tap Go.

- Package and application ID: `savah.assistant`
- Android 8.0+ (minSdk 26), Kotlin, Jetpack Compose, Gradle (Kotlin DSL)

## Build

1. Open the folder in Android Studio (or create `local.properties` with `sdk.dir=...`).
2. Run `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`). The APK is in `app/build/outputs/apk/debug/`.
3. Tests: `./gradlew test`. Reference checks (Python 3, plus `cryptography` for the backup one):
   `python tools/backup-checks/run_checks.py`, `python tools/schedule-checks/run_checks.py`, `python tools/notif-checks/run_checks.py`, `python tools/tool-checks/run_checks.py`.
4. Release signing is optional; see the comment at the top of `app/build.gradle.kts`.

## Give it the extra permissions (ADB)

Install the app, connect the phone with USB or wireless debugging, then run one of:

```
scripts/setup_adb.ps1 -EnableAccessibility     # Windows PowerShell
scripts/setup_adb.sh --enable-accessibility    # macOS / Linux / Git Bash
```

It grants the special permissions, then **reads each one back** from the phone and prints `[ OK ]` or `[FAIL]`. Run it again any time; it is
safe to repeat. `-VerifyOnly` / `--verify-only` changes nothing and only reports. The same result is shown in the app under
Menu > Your data and safety > **Privilege Status**. If PowerShell refuses to run the file: `Set-ExecutionPolicy -Scope Process Bypass`.

## Quality gate

```
scripts/quality.ps1              # Windows: unit tests, Android Lint, reference checks, script syntax, one pass/fail table
scripts/quality.sh               # macOS / Linux / Git Bash
scripts/quality.ps1 -SelfTest    # proves the gate fails when it should (adds a bad line, expects failure, removes it)
```

`quality.ps1` is the only command to remember: it finds and runs every check, including any new `tools/<name>-checks/run_checks.py` you add. Use `-Fast` after small changes, the plain command before a commit, and `-Device` before a tag (it also builds, installs and prints the phone smoke test, `docs/SMOKE_TEST.md`). `-List` shows what would run.

Debug builds also run StrictMode (problems are written once to the log) and LeakCanary. Open **Menu > More > Developer > Console** to watch the log live (coloured by level).

## Layout

| Folder | What is in it |
|---|---|
| `app/src/main/java/savah/assistant/` | The app: `accessibility`, `automation`, `overlay`, `capture`, `schedule`, `notifrules`, `script`, `vars`, `logic`, `debug`, `aai` (Smart Analysis), `backup`, `security`, `ui` and more |
| `docs/` | How each part works |
| `tools/` | Python checks, one folder per area (`*-checks`): reference implementations for backups, schedules and notification rules, plus repo hygiene. All run by `scripts/quality.*` |
| `scripts/` | ADB setup (`setup_adb.*`), the quality gate (`quality.*`) and Python setup (`setup_python_checks.*`) |
| `branding/` | Logo files |

See [CHANGELOG.md](CHANGELOG.md), [NOTICES.md](NOTICES.md) and [docs/README.md](docs/README.md).
