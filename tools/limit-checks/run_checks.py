#!/usr/bin/env python3
"""Every tool timeout must be inside the limits ToolSpec enforces, or the app crashes when tools load."""
import pathlib, re, sys

src = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/java/savah/assistant/tools"
bad = [f"{p.name}: {v}" for p in src.glob("*.kt")
       for v in re.findall(r"timeoutMs = ([0-9][0-9_]*)", p.read_text(encoding="utf-8"))
       if not 100 <= int(v.replace("_", "")) <= 120000]
test = (src.parents[4] / "test/java/savah/assistant/tools/BuiltInToolsTest.kt").read_text(encoding="utf-8")
listed = set(re.findall(r'"(\w+)"', re.search(r'listOf\(("add_days".*?)\),\n', test)[1]))
code = {n for p in src.glob("*.kt") for n in re.findall(r'(?:ToolSpec\(\s*(?:name = )?|QuickTool\(\s*|^\s+name = )"([a-z0-9_]+)"', p.read_text(encoding="utf-8"), re.M)}
names = re.findall(r'"(\w+)"', re.search(r'listOf\(("add_days".*?)\),\n', test)[1])
if names != sorted(names):
    bad.append("BuiltInToolsTest list is not in alphabetical order")
if listed != code:
    bad.append("BuiltInToolsTest list differs: " + ", ".join(sorted(listed ^ code)))
print("FAIL  tool timeouts: " + ", ".join(bad) if bad else "PASS  tool timeouts in range and the test lists every tool")
print(f"{0 if bad else 1}/1 passed")
sys.exit(1 if bad else 0)
