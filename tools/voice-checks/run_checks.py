#!/usr/bin/env python3
"""Step 5.3 + 5.4 and the Control Center: Savah never hears itself, never does high-risk things by voice, stays offline and private."""
import pathlib, re, sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "app/src/main/java/savah/assistant"
read = lambda p: p.read_text(encoding="utf-8")


def no_echo():
    mic = read(SRC / "speech/AndroidSpeech.kt")
    if "speaker.stop()" not in mic or "SETTLE_MS" not in mic: return "listening must stop the speaker and let the sound die first"
    out = read(SRC / "speech/AndroidSpeaker.kt")
    if out.count("The microphone is open.") < 2: return "the speaker must check the microphone before and after starting the engine"
    if "turn.withLock" not in out: return "only one sentence may be spoken at a time"
    if "isEcho" not in read(SRC / "tools/VoiceAgent.kt"): return "the agent must ignore its own words coming back"


def bounded():
    a = read(SRC / "tools/VoiceAgent.kt")
    for name in ("MAX_TURNS", "MAX_DOUBTS", "STALE_MS"):
        if name not in a: return f"the conversation needs the limit {name}"


def high_risk():
    p = read(SRC / "tools/VoicePolicy.kt")
    if "level.needsConfirmation -> Decision.TAP" not in p: return "a high-risk tool must always need a tap, whatever was said"
    if '"voice_turn"' not in p: return "a voice command must not start another one without asking"
    if "Approver.DenyAll" not in read(SRC / "tools/VoiceAgent.kt"): return "with no dialog, high risk must be refused"
    if re.search(r'ArgSpec\("trust"', read(SRC / "tools/SetVoiceRepliesTool.kt")): return "a tool must not be able to make voice bolder"


def offline():
    if "android.intent.action.TTS_SERVICE" not in read(ROOT / "app/src/main/AndroidManifest.xml"):
        return "Android 11+ hides voice engines without the TTS_SERVICE query"
    if "isNetworkConnectionRequired" not in read(SRC / "speech/AndroidSpeaker.kt"): return "only offline voices may be used"


def private():
    for f in list((SRC / "speech").glob("*.kt")) + list((SRC / "tools").glob("*.kt")):
        if re.search(r"AppLog\.\w\([^\n]*\$\{?(words|heard|said|sentence|text|reply)\b", read(f)): return f"{f.name} writes spoken words to the log"
    for name in ("SpeakTool", "VoiceTurnTool", "AskAloudTool"):
        if "historyMessage" not in read(SRC / f"tools/{name}.kt"): return f"{name} must keep the words out of the history"


def backed_up():
    b = read(SRC / "backup/PlanBackup.kt")
    if "TalkStore" not in b or '"talk"' not in b: return "voice settings must travel with the backup"


def doorways():
    manifest = read(ROOT / "app/src/main/AndroidManifest.xml")
    if not re.search(r'\.tiles\.TileActionActivity"\s+android:exported="false"', manifest): return "the talk tile's screen must not be exported"
    if "TileActionActivity" not in read(ROOT / "app/src/main/res/xml/shortcuts.xml"): return "the shortcut must go through the private tile screen"
    if 'getStringExtra("talk")' in read(SRC / "ui/MainActivity.kt"): return "another app must not be able to start the microphone"
    page = read(SRC / "ui/VoiceControlScreen.kt")
    if "onDispose" not in page or "speech.cancel()" not in page: return "leaving the page must close the microphone"


def reminders():
    if "val speakReminders: Boolean = false" not in read(SRC / "speech/TalkSettings.kt"): return "spoken reminders must be off by default"
    if "RINGER_MODE_NORMAL" not in read(SRC / "reminders/Reminders.kt"): return "a silent phone must stay silent"


def memory_only():
    s = read(SRC / "ui/VoiceSession.kt")
    if re.search(r"File\(|writeText|SharedPreferences", s): return "the conversation must not be saved"


failed = 0
checks = [("Savah never records its own voice", no_echo), ("the conversation always ends", bounded),
          ("voice never runs high-risk tools", high_risk), ("offline voices, engine visible", offline),
          ("spoken words stay out of history and log", private), ("voice settings are in the backup", backed_up),
          ("tile and shortcut are safe doorways", doorways), ("spoken reminders are careful", reminders),
          ("the conversation is kept in memory only", memory_only)]
for name, fn in checks:
    why = fn()
    print(f"PASS  voice: {name}" if why is None else f"FAIL  voice: {name}\n      -> {why}")
    failed += why is not None
print(f"{len(checks) - failed}/{len(checks)} passed")
sys.exit(1 if failed else 0)
