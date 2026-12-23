<p align="center">
  <img src="branding/savah-icon-preview-512.png" alt="Savah logo" width="140">
</p>

<h1 align="center">Savah</h1>

<p align="center"><b>Your phone, on your terms.</b><br>
An offline-first AI assistant for Android that listens, understands and acts.</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0 or newer">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF" alt="Kotlin and Jetpack Compose">
  <img src="https://img.shields.io/badge/network-offline--first-blue" alt="Offline first">
  <img src="https://img.shields.io/badge/license-private-lightgrey" alt="Private licence">
</p>

Version 0.0.22-beta.2

---

## Just say it

| You say | Savah does |
|---|---|
| "It's too dark in here" | Turns on the torch |
| "Don't let me forget to call mum tomorrow at 5pm" | Sets a reminder |
| "Add milk and eggs to my shopping list" | Updates the list |
| "What's due tomorrow?" | Answers from your own data |
| "When I say movie time, I mean volume 80" | Learns your wording |
| "Timer 10 minutes and torch off" | Does both |

## What's inside

| | |
|---|---|
| 🎙️ **Voice** | Offline speech-to-text, spoken replies, your own dictionary |
| 🗓️ **Planner** | Tasks, notes, lists, reminders, calendar and a Today page |
| 📱 **Phone control** | Open apps, read the screen, tap, type and scroll |
| ⚙️ **Automation** | Flows triggered by apps, screen text, power, networks, places and schedules |
| 🧰 **166 tools** | One safe, checked way to do everything |
| 🔒 **Privacy** | No internet permission, app lock, encrypted backups |

## How it works

```mermaid
flowchart LR
    A[Voice, text or trigger] --> B[Brain]
    B --> C{Check and risk gate}
    C -->|safe or confirmed| D[Tool]
    D --> E[Verify]
    E --> F[History]
```

The app owns every ability. The brain is replaceable and can only ask for tools the app offers. Risky actions wait for your confirmation.

## Quick start

You need Android Studio (JDK 17), Python 3 and a phone with USB debugging on.

```powershell
git clone https://github.com/YOUR-USERNAME/savah-assistant.git
cd savah-assistant
.\gradlew.bat installDebug
.\scripts\setup_adb.ps1
```

This builds and installs the app, then grants the permissions Savah needs.

## Quality

| Command | What it does |
|---|---|
| `.\scripts\quality.ps1 -Fast` | Unit tests and project checks |
| `.\scripts\quality.ps1` | Adds Android Lint |
| `.\scripts\quality.ps1 -Device` | Adds install and permission checks on the phone |

GitHub Actions runs the gate on every push and publishes a pre-release for every version tag.

## Documentation

[Specification](docs/PROJECT_SPEC.md) · [Roadmap](docs/ROADMAP.md) · [Tools](docs/TOOLS.md) · [Security](docs/SECURITY_AND_LOCK.md) · [Changelog](CHANGELOG.md)

---

<p align="center">All rights reserved. See <a href="LICENSE">LICENSE</a> and <a href="NOTICES.md">NOTICES</a>.</p>
