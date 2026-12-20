"""Leak Watch checks (Step 1.6). Fast, no Android needed. Run by scripts/quality.* (and by hand: python tools/leak-checks/run_checks.py).

They keep Leak Watch honest: it stays debug-only, it never holds a screen or service strongly, every service tells it when it is
destroyed, LeakCanary stays untouched, and the docs and tests exist. Each check returns None when fine or a short reason when not.
Add a check when a real mistake gets past these.
"""
import re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = "app/src/main/java/savah/assistant"
KT = SRC + "/core/LeakWatch.kt"


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


def watcher_text():
    """The pure part of LeakWatch.kt (everything before `object LeakWatch`)."""
    t = read(KT)
    i = t.find("\nobject LeakWatch")
    return t[:i] if i > 0 else t


def check_the_file_exists_and_has_both_parts():
    if not (ROOT / KT).exists(): return f"{KT} is missing"
    t = read(KT)
    for need in ("class LeakWatcher", "object LeakWatch", "interface LeakRef", "interface LeakSink"):
        if need not in t: return f"LeakWatch.kt no longer contains '{need}'"


def check_the_checker_is_plain_kotlin():
    # LeakWatcher is unit tested on the PC, so it must not touch Android classes
    t = watcher_text()
    body = t[t.find("interface LeakRef"):]
    for bad in ("android.", "AppLog", "Core."):
        if bad in body: return f"the pure LeakWatcher part uses '{bad}': it could no longer be unit tested without a phone"


def check_only_weak_references_are_kept():
    t = read(KT)
    if "WeakReference" not in t: return "LeakWatch.kt no longer uses WeakReference: the watcher would keep destroyed screens alive itself"
    # no field may hold an Activity, Service, Context or the watched object itself
    for m in re.finditer(r"^\s*(?:private |internal )?(?:val|var)\s+\w+\s*:\s*(Activity|Service|Context|Any)\??\b", t, re.M):
        return f"a field of type {m.group(1)} would hold on to what it should only watch: '{m.group(0).strip()}'"
    entry = re.search(r"private class Entry\((.*?)\)", t, re.S)
    if not entry: return "could not find the 'Entry' class that stores one watched object"
    if re.search(r":\s*(Any|Activity|Service|Context)\b", entry.group(1)): return "Entry stores the object itself instead of a weak reference"


def check_it_is_debug_only():
    core = read(SRC + "/core/Core.kt")
    m = re.search(r"if \(savah\.assistant\.BuildConfig\.DEBUG\)[^\n]*LeakWatch\.install", core)
    if not m: return "Core.init no longer installs Leak Watch behind 'BuildConfig.DEBUG': a release build would run it"
    t = read(KT)
    if not re.search(r"val w = watcher \?: return", t): return "LeakWatch.watch no longer does nothing when it was never installed"
    for f in (ROOT / SRC).rglob("*.kt"):
        if f.name == "LeakWatch.kt": continue
        if "LeakWatch.install" in f.read_text(encoding="utf-8") and f.name != "Core.kt":
            return f"{f.name} installs Leak Watch: only Core.init may do that (behind BuildConfig.DEBUG)"


def check_every_screen_is_watched():
    t = read(KT)
    if "registerActivityLifecycleCallbacks" not in t or "onActivityDestroyed" not in t:
        return "Leak Watch no longer hooks onActivityDestroyed: new screens would not be watched"
    if not re.search(r"onActivityDestroyed\(activity: Activity\)\s*=\s*watch\(activity", t): return "onActivityDestroyed no longer hands the screen to watch()"


def check_every_service_is_watched():
    """Every class that extends a Service (Service, AccessibilityService, NotificationListenerService, TileService ...) must hand itself to Leak Watch in onDestroy."""
    missing = []
    found = 0
    for f in sorted((ROOT / SRC).rglob("*.kt")):
        text = f.read_text(encoding="utf-8")
        for m in re.finditer(r"\bclass\s+(\w+)\s*(?:\([^)]*\))?\s*:\s*(\w*Service)\s*\(", text):
            if m.group(2) in ("Worker", "JobService") : continue
            found += 1
            if "onDestroy" not in text or not re.search(r"LeakWatch\.watch\(this,\s*\"service\"\)", text):
                missing.append(f"{m.group(1)} ({f.name})")
    if found < 4: return f"found only {found} service classes (expected at least 4): did the format change?"
    if missing: return f"these services never call LeakWatch.watch(this, \"service\") in onDestroy: {missing}"


def check_leakcanary_stays_untouched_and_removable():
    g = read("app/build.gradle.kts")
    if not re.search(r'^\s*debugImplementation\("com\.squareup\.leakcanary:leakcanary-android:[\d.]+"\)', g, re.M):
        return "the one LeakCanary line is gone from app/build.gradle.kts (the owner wants it kept for now)"
    for f in (ROOT / "app/src").rglob("*.kt"):
        t = f.read_text(encoding="utf-8")
        for line in t.splitlines():
            if re.match(r"\s*import\s+(leakcanary|com\.squareup\.leakcanary)", line):
                return f"{f.name} imports LeakCanary: it must stay removable by deleting one line"


def check_the_console_line_is_amber_and_the_status_is_wired():
    t = read(KT)
    if "AppLog.w(TAG" not in t: return "a leak is no longer written as a warning (the amber line in the Console)"
    if "AppLog.i(TAG" not in t: return "the 'nothing leaked' line is no longer written"
    menu = read(SRC + "/ui/MenuScreens.kt")
    for need in ('SectionHeader("Leak Watch")', "LeakWatch.counts()", "LeakWatch.checkNow()"):
        if need not in menu: return f"Developer > Status lost '{need}'"
    if "LeakWatch.counts()" not in read(SRC + "/ui/Diagnostics.kt"): return "Copy diagnostics no longer includes the Leak Watch line"


def check_the_tests_exist():
    p = ROOT / "app/src/test/java/savah/assistant/core/LeakWatcherTest.kt"
    if not p.exists(): return "LeakWatcherTest.kt is missing: the proof for Leak Watch"
    n = len(re.findall(r"@Test", p.read_text(encoding="utf-8")))
    if n < 15: return f"LeakWatcherTest has only {n} tests (expected at least 15): were some deleted?"
    t = p.read_text(encoding="utf-8")
    for need in ("aHeldObjectIsReportedAfterTheWait", "aReleasedObjectIsNotReported", "nothingIsReportedBeforeTheWaitIsOver"):
        if need not in t: return f"the key test '{need}' is gone"


def check_the_docs_explain_it():
    h = read("docs/HANDOFF.md")
    if "Leak Watch" not in h or "LeakWatch.kt" not in h: return "docs/HANDOFF.md does not describe Leak Watch (core/LeakWatch.kt)"
    if "debug" not in h.lower(): return "docs/HANDOFF.md no longer says Leak Watch is debug only"
    s = read("docs/SMOKE_TEST.md")
    if "Leak Watch" not in s: return "docs/SMOKE_TEST.md has no Leak Watch taps"
    if "Leak Watch" not in read("CHANGELOG.md"): return "CHANGELOG.md has no Leak Watch entry"


CHECKS = [
    ("leak: LeakWatch.kt has the checker and the Android wrapper", check_the_file_exists_and_has_both_parts),
    ("leak: the checker is plain Kotlin (testable on the PC)", check_the_checker_is_plain_kotlin),
    ("leak: only weak references are kept", check_only_weak_references_are_kept),
    ("leak: debug builds only", check_it_is_debug_only),
    ("leak: every screen is watched", check_every_screen_is_watched),
    ("leak: every service reports its onDestroy", check_every_service_is_watched),
    ("leak: LeakCanary stays untouched and removable", check_leakcanary_stays_untouched_and_removable),
    ("leak: amber console line and Status section are wired", check_the_console_line_is_amber_and_the_status_is_wired),
    ("leak: the unit tests exist", check_the_tests_exist),
    ("leak: the docs explain it", check_the_docs_explain_it),
]

if __name__ == "__main__":
    failed = 0
    for name, fn in CHECKS:
        try: why = fn()
        except Exception as e: why = f"the check itself crashed: {e}"
        if why is None: print(f"PASS  {name}")
        else: print(f"FAIL  {name}\n      -> {why}"); failed += 1
    print(f"\n{len(CHECKS) - failed}/{len(CHECKS)} passed")
    sys.exit(1 if failed else 0)
