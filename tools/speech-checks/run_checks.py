#!/usr/bin/env python3
"""Step 5.2: voice stays offline and private, and the number rules match their shared test lines."""
import pathlib, re, sys
from speech_reference import tidy

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "app/src/main/java/savah/assistant"
read = lambda p: p.read_text(encoding="utf-8")


def vectors():
    rows = [l.split("\t") for l in read(ROOT / "app/src/test/resources/speech/tidy_vectors.tsv").splitlines() if l]
    bad = [f"'{a}' gave '{tidy(a)}', expected '{b}'" for a, b in rows if tidy(a) != b]
    return "; ".join(bad) if bad else None


def private():
    if "historyMessage = \"Heard" not in read(SRC / "tools/ListenTool.kt"): return "listen must keep the words out of the action history"
    if "risk = RiskLevel.MEDIUM" not in read(SRC / "tools/ListenTool.kt"): return "listen opens the microphone: medium risk"
    for f in (SRC / "speech").glob("*.kt"):
        if re.search(r"AppLog\.\w\([^\n]*\b(text|partial|heard)\b", read(f)): return f"{f.name} writes spoken words to the log"


def released():
    a = read(SRC / "speech/AndroidSpeech.kt")
    if "source.use" not in a or "record.release()" not in a: return "the microphone must be released after every listen"
    if "catch (e: CancellationException)" not in a: return "a cancelled listen must stay cancelled"


def offline():
    gradle = read(ROOT / "app/build.gradle.kts")
    if not re.search(r'vosk-android:\d+\.\d+\.\d+@aar', gradle): return "pin the Vosk version exactly"
    if list(ROOT.glob("app/src/main/**/*.mdl")): return "a speech model was put inside the app; it is imported on the phone"
    if "startsWith(rootPath)" not in read(SRC / "speech/SpeechModel.kt"): return "the model zip must be checked for paths that leave its folder"
    if "Vosk" not in read(ROOT / "NOTICES.md"): return "NOTICES.md must name Vosk"


failed = 0
checks = [("number and time rules match the shared test lines", vectors), ("spoken words stay out of history and log", private),
          ("the microphone is always released", released), ("offline: pinned engine, no model in the app, safe unzip, notice", offline)]
for name, fn in checks:
    why = fn()
    print(f"PASS  speech: {name}" if why is None else f"FAIL  speech: {name}\n      -> {why}")
    failed += why is not None
print(f"{len(checks) - failed}/{len(checks)} passed")
sys.exit(1 if failed else 0)
