#!/usr/bin/env python3
"""Step 5.2b: the fixed dictionary ships, the correction layer stays engine independent, entries are backed up."""
import pathlib, sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
MAIN = ROOT / "app/src/main"
read = lambda p: p.read_text(encoding="utf-8")


def lists():
    en = read(MAIN / "assets/words_en.txt").split()
    if len(en) < 100000 or not {"open", "remind", "receive"} <= set(en): return "words_en.txt is missing words"
    if "habari" not in read(MAIN / "assets/words_sw.txt").split(): return "words_sw.txt is missing words"
    if not (ROOT / "licenses/SCOWL-WORDS.txt").is_file(): return "the word list licence is missing"


def independent():
    for name in ("Corrector.kt", "Words.kt", "Sounds.kt"):
        text = read(MAIN / "java/savah/assistant/speech" / name)
        if "org.vosk" in text or "import android" in text: return f"{name} must not depend on the engine or Android"


def backed_up():
    if '.put("words"' not in read(MAIN / "java/savah/assistant/backup/PlanBackup.kt"): return "the dictionary is not in backups"


failed = 0
checks = [("fixed word lists and licence are present", lists), ("correction layer is engine independent", independent), ("dictionary is backed up", backed_up)]
for name, fn in checks:
    why = fn()
    print(f"PASS  words: {name}" if why is None else f"FAIL  words: {name}\n      -> {why}")
    failed += why is not None
print(f"{len(checks) - failed}/{len(checks)} passed")
sys.exit(1 if failed else 0)
