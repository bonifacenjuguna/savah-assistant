# Savah

An advanced on-device phone-control assistant for Android. Personal use, sideloaded, works offline.

**Version 0.0.1-beta.1** (started from 0.0.0-base). The base the assistant is built on: a working automation engine (flows, triggers,
scheduler, notification rules, scripts, overlay, capture, backups, app lock) with its website, accounts and updater removed.

- Package and application ID: `savah.assistant`
- Android 8.0+ (minSdk 26), Kotlin, Jetpack Compose, Gradle (Kotlin DSL)

## Build

1. Open the folder in Android Studio (or create `local.properties` with `sdk.dir=...`).
2. Run `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`). The APK is in `app/build/outputs/apk/debug/`.
3. Tests: `./gradlew test`. Reference checks (Python 3, plus `cryptography` for the backup one):
   `python tools/backup-checks/run_checks.py`, `python tools/schedule-checks/run_checks.py`, `python tools/notif-checks/run_checks.py`.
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

Debug builds also run StrictMode (problems are written once to the log) and LeakCanary. Open **Menu > More > Dev Console** to watch the log live.

## Layout

| Folder | What is in it |
|---|---|
| `app/src/main/java/savah/assistant/` | The app: `accessibility`, `automation`, `overlay`, `capture`, `schedule`, `notifrules`, `script`, `vars`, `logic`, `debug`, `aai` (Smart Analysis), `backup`, `security`, `ui` and more |
| `docs/` | How each part works |
| `tools/` | Reference implementations that cross-check the backup, schedule and notification-rule logic |
| `scripts/` | ADB setup (`setup_adb.*`) and the quality gate (`quality.*`) |
| `branding/` | Logo files |

See [CHANGELOG.md](CHANGELOG.md), [NOTICES.md](NOTICES.md) and [docs/README.md](docs/README.md).
