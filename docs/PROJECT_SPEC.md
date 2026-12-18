# Savah: Project Spec

**Advanced On-Device Phone-Control Assistant** | App name: **Savah** | Package: `savah.assistant`

> Working document. Android only. Personal use, never published to the Play Store.
> Offline-first. The AI is a replaceable brain; the app is the body.

---

## 1. Vision

An advanced assistant that **controls the phone itself**: it launches apps, reads and operates the screen, manages tasks, notes, calendar and reminders, takes voice commands, and runs a **local AI** that decides what to do.

Core model:

- **The app controls the phone.** It owns every capability and every permission.
- **The AI controls the app.** It can only call actions the app exposes.
- **The AI is replaceable.** Any model (or no model) plugs into the same interface.

Because the app is personal and sideloaded, Play Store policy is **not** a constraint. The only limit is what Android will grant, including via ADB.

---

## 1b. Identity and Component Names

| Item | Value |
|---|---|
| App name | Savah |
| Package / applicationId | `savah.assistant` |
| Accessibility Service | `savah.assistant.accessibility.SavahAccessibilityService` |
| Notification Listener | `savah.assistant.notifrules.SavahNotificationListener` |
| Device Admin Receiver | `savah.assistant.admin.SavahAdminReceiver (planned, Roadmap step 3.4)` |
| Setup scripts | `scripts/setup_adb.ps1` (PowerShell) and `scripts/setup_adb.sh` (bash). Both grant, then verify by reading every grant back. |
| Quality gate | `scripts/quality.ps1` and `scripts/quality.sh` |

Keep these class names exactly, because the ADB scripts and Device Owner setup depend on them. If you rename a class, update the scripts in the same commit.

Savah is a separate product from any other app you own. It shares no code dependency with them.

**Starting point:** Savah v0.0.0-base (now continued as 0.0.1-beta.1) is a renamed and trimmed copy of an earlier automation app. It already provides the accessibility engine, overlay, screen capture with OCR, triggers, scheduler, notification rules, scripting, the flow debugger with replay, backups (`.svx`) and an app lock. The roadmap adds the tool contract, the validator and the replaceable brain around that engine.

---

## 2. Design Principles

| Principle | What it means in practice |
|---|---|
| **Speed** | Common commands never wait for the LLM. Rule-based fast path first, LLM only when needed. Model loaded once and kept warm. |
| **Accuracy** | The AI never executes anything directly. Every action is schema-validated, then verified against the screen/state afterward. |
| **Reliability** | Every action is logged, idempotent where possible, and recoverable. A watchdog restarts failed components. Works fully offline. |
| **Strength** | Layered privileges (normal, ADB, Accessibility, Shizuku, Device Owner), so if one mechanism fails, another can take over. |

---

## 3. Architecture

```
 Voice / Text / Triggers
          |
          v
 +---------------------+
 |   Input Router      |  fast path: rule-based commands (<100 ms)
 +----------+----------+
            | (unmatched)
            v
 +---------------------+
 |   Brain Interface   |  replaceable: LLM adapters, rule engine, fake brain (tests)
 +----------+----------+
            | proposed action (JSON)
            v
 +---------------------+
 |  Validator + Policy |  schema check, risk level, confirmation gate
 +----------+----------+
            | approved action
            v
 +---------------------+
 |  Action Executor    |  runs tool, captures result
 +----------+----------+
            v
 +---------------------+      +----------------+
 |  Capability Layer   |<---->| Privilege Layer|
 | (apps, screen, data)|      | (ADB/Shizuku/  |
 +----------+----------+      |  Admin/Access.)|
            v                 +----------------+
 +---------------------+
 | Observer / Verifier |  re-reads state, confirms the action worked
 +----------+----------+
            v
   Action Log + Metrics (feeds back to Brain as context)
```

### Layers

1. **Input Router**: receives voice/text/events, tries deterministic patterns first.
2. **Brain Interface**: one contract: `decide(context, tools) -> Action`. Implementations are adapters.
3. **Validator + Policy**: rejects malformed or unsafe actions, assigns a risk level, asks for confirmation when needed.
4. **Action Executor**: runs approved actions with timeouts and retries.
5. **Capability Layer**: all real phone abilities (see section 5).
6. **Privilege Layer**: chooses the strongest available mechanism for each capability and falls back gracefully.
7. **Observer/Verifier**: after each action, checks that the expected state change happened.
8. **Storage + Logging**: local database, action log, metrics.

---

## 4. Privilege Model ("Admin level")

Privileges are layered. The app detects what is available at startup and picks the best mechanism per capability.

| Tier | Mechanism | Unlocks | How it is granted |
|---|---|---|---|
| 0 | Standard runtime permissions | Calendar, contacts, mic, notifications | In-app permission dialogs |
| 1 | **ADB-granted permissions** | Secure settings, usage stats, logs, overlay, notification access | One-time ADB commands from the PC |
| 2 | **Accessibility Service** | Read any screen, tap, type, scroll, global actions | Enabled automatically using `WRITE_SECURE_SETTINGS` |
| 3 | **Shizuku** | Shell-level commands (`input`, `am`, `pm`, `settings`, `cmd`) without root | Started via ADB, app requests access |
| 4 | **Device Owner (admin)** | Strongest policy control: suspend/hide apps, lock-task mode, silent installs, runtime-permission grants, restrictions | `dpm set-device-owner` via ADB (see constraints below) |

### Typical ADB grants (package: `savah.assistant`)

```bash
# Secure settings: lets the app enable its own Accessibility Service
adb shell pm grant savah.assistant android.permission.WRITE_SECURE_SETTINGS

# Usage stats, overlay, restricted settings
adb shell appops set savah.assistant GET_USAGE_STATS allow
adb shell appops set savah.assistant SYSTEM_ALERT_WINDOW allow
adb shell appops set savah.assistant ACCESS_RESTRICTED_SETTINGS allow

# Logs and diagnostics
adb shell pm grant savah.assistant android.permission.READ_LOGS
adb shell pm grant savah.assistant android.permission.DUMP

# Notification access (read/act on notifications)
adb shell cmd notification allow_listener savah.assistant/savah.assistant.notifrules.SavahNotificationListener

# Keep alive in background
adb shell dumpsys deviceidle whitelist +savah.assistant

# Device Owner (strongest tier)
adb shell dpm set-device-owner savah.assistant/.admin.SavahAdminReceiver
```

### Constraints to know in advance

- **Device Owner** can usually only be set on a device with **no accounts** (no Google account signed in) or on a freshly reset device. Decide early whether you want this tier, because adding it later may require a factory reset.
- Android versions and manufacturer skins differ: some commands or permissions behave differently. **Treat every command above as "verify on your device"**, and build the setup script so it reports which grants succeeded.
- Sideloaded apps on newer Android versions may show **restricted settings** for Accessibility and Notification access. The `ACCESS_RESTRICTED_SETTINGS` grant and `WRITE_SECURE_SETTINGS` address this.
- Wireless debugging (Android 11+) lets you run ADB without a cable after pairing.

### Privilege manager (in-app component)

- Detects tiers 0-4 at startup and displays a **Privilege Status** screen (green/red per capability).
- Each capability declares a preference order, e.g. `tap` -> Shizuku `input tap`, else Accessibility gesture.
- Re-checks privileges periodically and after reboots; raises an alert if one is lost.

---

## 5. Capability Layer (what the phone can be told to do)

**Apps and system**
- Launch app by name/package, deep links, intents
- Force stop / suspend / hide an app (Shizuku or Device Owner)
- Toggle Wi-Fi, Bluetooth, brightness, volume, DND, airplane mode (where allowed)
- Install/uninstall apps (Device Owner or Shizuku)

**Screen control**
- Read the screen as a structured tree (Accessibility)
- Find element by text/id/description, tap, long-press, type, scroll, swipe, back/home/recents
- Screenshot + optional on-device OCR as a fallback when the tree is empty
- Wait-for-element with timeout

**Productivity data (all local)**
- Tasks (priority, due date, recurrence, status)
- Notes (searchable, tagged)
- Calendar (read/write the system calendar)
- Reminders and alarms (exact alarms)
- Daily plan (generated from tasks, calendar, usage patterns)

**Notifications and context**
- Read, filter and act on notifications
- App usage stats for planning and habit insight
- Clipboard read/write

**Communication (high-risk, confirmation-gated)**
- Compose/send SMS or messages through apps, make calls

**Voice**
- Offline speech-to-text, text-to-speech, wake/push-to-talk trigger

---

## 6. Tool Contract (the only thing the AI can touch)

Every action follows a strict schema. Example:

```json
{
  "tool": "open_app",
  "args": { "name": "Chrome" },
  "risk": "low",
  "expect": { "foreground_package": "com.android.chrome" }
}
```

Rules:

1. Tools are **registered with a JSON schema**; unknown tools or bad arguments are rejected.
2. Each tool has a **risk level**: `low` (auto-run), `medium` (run + log prominently), `high` (requires confirmation).
3. Each tool defines an **expected outcome** the Verifier checks.
4. Each tool has a **timeout**, **retry policy**, and an **undo** where one exists.
5. Results (success / failure / reason) are returned to the Brain as context for the next step.

### Initial tool set

`open_app`, `read_screen`, `find_element`, `tap`, `type_text`, `scroll`, `press_key`, `wait_for`, `create_task`, `update_task`, `create_note`, `search_notes`, `create_event`, `set_reminder`, `read_notifications`, `set_setting`, `get_usage_stats`, `speak`, `ask_user`.

---

## 7. AI Brain

### Interface

```kotlin
interface Brain {
    suspend fun decide(context: Context, tools: List<ToolSpec>): Action
}
```

### Adapters (all swappable)

| Adapter | Purpose |
|---|---|
| `RuleBrain` | Deterministic commands, zero latency, always available |
| `LocalLlmBrain` | On-device LLM for open-ended requests |
| `FakeBrain` | Scripted responses for automated tests |
| `RemoteBrain` (optional later) | Cloud model if ever wanted; off by default |

### Local model choice (current recommendation)

- **Gemma 4 E2B** via **LiteRT-LM** (Kotlin API) as the default: fastest option on flagship phones, supports tool calling.
- **Gemma 4 E4B** as an optional "deep thinking" brain, slower but stronger.
- Reported decode speeds on a recent flagship are roughly 50 tokens/sec (E2B, GPU) and around 20 tokens/sec (E4B). Older phones will be slower. **Benchmark on your own device before committing** (Roadmap Phase 6).

### Keeping it fast and accurate

- Router sends known commands to `RuleBrain` first.
- Short prompts: tool list + current state + last few results only.
- Force compact JSON output; reject and retry once on invalid output, then fall back to asking the user.
- Keep the model loaded in a foreground service.
- Observe -> act -> verify loop with a **maximum step count** to prevent runaway agents.

---

## 8. Reliability and Safety

- **Action log**: every proposed, approved, rejected, and executed action with timestamps and results (searchable in-app).
- **Confirmation gates** for high-risk actions (messages, calls, deletes, installs, settings that could lock you out).
- **Kill switch**: a persistent notification button and hardware-key shortcut that instantly stops the agent.
- **Step budget** and **time budget** per task.
- **Watchdog**: foreground service health checks; restarts brain, accessibility connection and listeners if they die.
- **Crash-loop protection**: if a component crashes repeatedly, the app drops to safe mode (RuleBrain only) and reports it.
- **Undo** where possible (e.g., restore previous setting value, re-open previous app).
- **Dry-run mode**: show what the agent *would* do without doing it. Essential for debugging.
- **Lockout protection**: never allow actions that disable the app's own privileges or the kill switch without explicit confirmation.
- **Data safety**: automatic local backups of the database, export to file.

---

## 9. Performance Targets (to be validated)

These are targets, not guarantees. They are measured from Roadmap Phase 1 onward.

| Metric | Target |
|---|---|
| Rule-based command to action start | under 100 ms |
| Open an app | under 500 ms |
| LLM request to first valid action (warm model) | under 2 s on the target phone |
| Screen read (tree extraction) | under 300 ms |
| App cold start to ready | under 2 s (model loads in background) |
| Action success rate on the test suite | above 95%, tracked per release |
| Background battery impact | tracked, with a budget set after the first measurement |

---

## 10. Tech Stack

- **Language/UI**: Kotlin, Jetpack Compose
- **Async**: Coroutines + Flow
- **DI**: Hilt (or manual DI to start)
- **Database**: Room (SQLite), with schema migrations tested
- **Background**: Foreground service, WorkManager, AlarmManager (exact alarms)
- **Phone control**: AccessibilityService, Shizuku API, DevicePolicyManager
- **AI runtime**: LiteRT-LM (Kotlin)
- **Speech**: Vosk (light) or Whisper.cpp (more accurate); Android TextToSpeech
- **Quality tooling**: JUnit, Turbine, Robolectric/instrumented tests, detekt, ktlint, Android Lint, LeakCanary, StrictMode, Macrobenchmark

---

## 11. Testing and Observability (summary)

- **Unit tests** for validator, router, tool schemas, data layer.
- **FakeBrain scenario tests**: scripted tasks run end-to-end without any AI.
- **Instrumented tests** on a real device for screen control.
- **Replay**: re-run a recorded action log to reproduce bugs.
- **Dev console** inside the app: live action log, privilege status, latency numbers, last errors.
- **Benchmarks** for speed and memory, run on every major change.

Details and schedule are in `ROADMAP.md`.

---

## 12. Open Decisions

| Decision | Why it matters |
|---|---|
| Target phone model and Android version | Decides model size, speed targets, and which ADB commands/permissions work |
| Use Device Owner tier or not | May require a clean device with no accounts |
| Speech engine (Vosk vs Whisper) | Speed vs accuracy trade-off |
| Which actions are "high-risk" | Defines your confirmation rules |
| Always-on listening vs push-to-talk | Battery and privacy |

---

## 13. Risks

| Risk | Mitigation |
|---|---|
| AI proposes a wrong or harmful action | Schema validation, risk gates, verification, dry-run, kill switch |
| Accessibility tree is empty/unreliable in some apps | Screenshot + OCR fallback, per-app profiles |
| Android updates break a permission or command | Privilege self-check, setup script reports failures, keep the device on a known Android version |
| Background process killed by the OS | Foreground service, battery whitelist, watchdog |
| Small local model is inaccurate | RuleBrain fast path, constrained JSON output, verification loop, optional larger model |
| Device Owner locks you out of something | Keep an ADB path to remove admin; test on a spare/reset device first |
| Battery drain | Measure early, event-driven design, keep the model unloaded when idle if needed |
