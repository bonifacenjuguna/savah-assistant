<p align="center">
  <img src="branding/savah-banner.png" alt="Savah AI. The AI that lives in your phone." width="100%">
</p>

<p align="center"><b>A private Android assistant that listens, understands and acts, without an internet permission.</b></p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0 or newer">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF" alt="Kotlin and Jetpack Compose">
  <img src="https://img.shields.io/badge/internet%20permission-none-blue" alt="No internet permission">
  <img src="https://img.shields.io/badge/tools-166-orange" alt="166 tools">
  <img src="https://img.shields.io/badge/license-private-lightgrey" alt="Private licence">
</p>

<p align="center">
  <a href="#just-say-it">Just say it</a> ·
  <a href="#features">Features</a> ·
  <a href="#safety-first">Safety</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#quick-start">Quick start</a> ·
  <a href="#where-it-is-going">Roadmap</a>
</p>

<p align="center">Version 0.0.24-beta.1</p>

| **166** | **12** | **3** | **0** |
|:---:|:---:|:---:|:---:|
| tools | flow triggers | ways to build a flow | internet permissions |

---

## Just say it

| You say | Savah does |
|---|---|
| "It's too dark in here" | Turns on the torch |
| "Don't let me forget to call mum tomorrow at 5pm" | Sets a reminder |
| "Remind me to pay rent on 5 January" | Picks the date, 9:00 |
| "Add milk, eggs and bread to my shopping list" | Updates the list |
| "Got the milk" | Ticks it off |
| "What's due tomorrow?" | Answers from your own data |
| "When is my next reminder?" | Tells you |
| "Timer 10 minutes and torch off" | Does both |
| "When I say movie time, I mean volume 80" | Learns your wording |
| "Good morning" | Reads you your day |

Follow up naturally with "make it 10", "louder", "off" or "again". If Savah is unsure, it asks "Did you mean...?" before doing anything.

## Features

<details open>
<summary><b>🎙️ Voice</b></summary>

- Offline speech-to-text, using a speech model you import once.
- Spoken replies, with voice, speed and pitch settings.
- One-tap modes: Everyday, Careful, Hands free and Silent. Quiet hours too.
- Your own dictionary and phrases, and optional learning from your corrections.
- A Talk tile in Quick Settings and an icon shortcut.
- English first, with some Swahili.

</details>

<details>
<summary><b>🗓️ Planner</b></summary>

- A Today page that merges calendar events, tasks and reminders, and marks overlaps.
- Tasks with due times, searchable notes, and shopping or custom lists.
- Reminders that survive a restart, and can be spoken aloud if you turn that on.
- Questions about your own data, such as "am I free on Friday?"

</details>

<details>
<summary><b>📱 Phone control</b></summary>

- Open apps, read the screen, find, tap, type, scroll and wait.
- On-device text recognition for screens that hide their text.
- Torch, volume, media, timers, alarms, maps, messages and settings pages.
- Optional Shizuku support, limited to a fixed list of commands.

</details>

<details>
<summary><b>⚙️ Automation</b></summary>

- Build a flow as **Steps**, on a **Canvas** or in **JavaScript**.
- Start it by hand, from an app or on-screen text, charger, Wi-Fi, Bluetooth, arriving or leaving, a schedule or a notification.
- A debugger with breakpoints, step-by-step runs, watches and a variable inspector.
- **Smart Analysis** spots conflicts, dead branches and missing permissions before they bite.
- Templates, version history, signed sharing, a home-screen widget and shortcuts.

</details>

<details>
<summary><b>🧰 Toolbox</b></summary>

- Calculator, unit conversion, bill splitting, discounts, loans and savings goals.
- Dates, ages and working days.
- Text clean-up, encoding, hashing, IDs and passwords.
- Every one of the 166 tools has a risk level and a checked input. See [TOOLS](docs/TOOLS.md).

</details>

<details>
<summary><b>💾 Your data</b></summary>

- One backup file for your data and settings, optionally password-protected.
- Automatic backups: daily, weekly or every 30 days.
- A History of what tools did, with replay.
- Search across pages, flows, tasks, notes, reminders and lists from Home.

</details>

## Safety first

| Risk | Example | What happens |
|---|---|---|
| **Low** | Tell the time, search notes | Runs |
| **Medium** | Add a task, set a reminder | Runs and is recorded. Voice may ask first |
| **High** | Delete something through a tool | Waits for your tap. Never run by voice |

- **No internet permission.** Links, maps and web searches open in other apps.
- **App lock** with fingerprint, face or screen lock, and protected flows.
- **Encryption:** AES-256-GCM for stored flow data and password backups. Android's backup of the app is off.
- **Notifications** are read to match your rules, and their text is not kept in history.
- **You stay in control:** one master switch pauses everything, and an emergency stop ends a running flow.

More in [Security and lock](docs/SECURITY_AND_LOCK.md).

## How it works

```mermaid
flowchart TD
    V[Voice] --> U[Understand]
    T[Typing] --> U
    U --> B[Brain]
    R[Triggers and schedules] --> A[Flow engine]
    B --> G{Validate and risk gate}
    A --> G
    G -->|allowed| X[Tool]
    G -->|high risk| C[Your confirmation]
    C -->|yes| X
    X --> Y[Verify]
    Y --> H[History]
```

The app owns every ability. The brain is replaceable and can only ask for tools the app offers. Today it is rule-based; a local AI model is on the roadmap.

## Quick start

**You need:** Android Studio (JDK 17), Python 3, and a phone on Android 8.0 or newer with USB debugging on.

```powershell
git clone https://github.com/YOUR-USERNAME/savah-assistant.git
cd savah-assistant
.\gradlew.bat installDebug
.\scripts\setup_adb.ps1
```

This builds and installs the app, then grants the permissions it can over USB. Then, on the phone:

1. Open **Permission Centre** and finish anything still off.
2. For voice, open **Menu > Voice > Voice** and import an offline speech model.
3. Tap **Talk to Savah** and say "what can you do?" or "help".

On macOS or Linux, use `./gradlew installDebug` and `./scripts/setup_adb.sh`.

## Quality

Over 1,200 unit tests, plus project checks that guard versions, privacy rules, database changes and safety behaviour.

| Command | What it does |
|---|---|
| `.\scripts\quality.ps1 -Fast` | Unit tests and project checks |
| `.\scripts\quality.ps1` | Adds Android Lint |
| `.\scripts\quality.ps1 -Device` | Adds install and permission checks on the phone |

GitHub Actions runs the gate on every push and publishes a pre-release for every version tag.

## Project layout

```text
app/       the Android app and its unit tests
docs/      specification, roadmap and guides
scripts/   quality gate and phone setup
tools/     project checks
branding/  logo and banner
```

## Where it is going

| Next | What it brings |
|---|---|
| Model benchmark | Choosing a local model that suits the phone |
| Local AI brain | Freer wording and multi-step requests, still on the device |
| Safe mode and watchdog | Recovery when something keeps failing |
| Undo and dry-run | Preview an action, or take it back |
| Speed and hardening | Faster paths, lower battery use |

These are plans, not shipped features. See the [Roadmap](docs/ROADMAP.md).

**Current limits:** no wake word, listening only while Savah is on screen, questions and lists in English, and no community template library yet.

## Documentation

[Specification](docs/PROJECT_SPEC.md) · [Roadmap](docs/ROADMAP.md) · [Tools](docs/TOOLS.md) · [Scripting](docs/SCRIPTING.md) · [Templates](docs/TEMPLATES.md) · [Security](docs/SECURITY_AND_LOCK.md) · [Changelog](CHANGELOG.md)

---

<p align="center">All rights reserved. See <a href="LICENSE">LICENSE</a> and <a href="NOTICES.md">NOTICES</a>.</p>
