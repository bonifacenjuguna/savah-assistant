"""Tool contract checks (Step 1.1). Fast, no Android needed. Run by scripts/quality.* (and by hand: python tools/tool-checks/run_checks.py).

They keep three things in step: the tools written in Kotlin (BuiltInTools.kt), the list that registers them, and docs/TOOLS.md.
Each check returns None when fine or a short reason when not. Add a check when a real mistake gets past these.
"""
import re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TOOLS_DIR = "app/src/main/java/savah/assistant/tools"
KT = TOOLS_DIR + "/BuiltInTools.kt"
NAME_RULE = re.compile(r"^[a-z][a-z0-9_]{1,39}$")


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


def kotlin_tools():
    """Returns [(class_name, tool_name, RISK)] for every `object X : Tool` or `class X(...) : Tool` in the tools folder."""
    out = []
    for f in sorted((ROOT / TOOLS_DIR).glob("*.kt")):
        text = f.read_text(encoding="utf-8")
        for m in re.finditer(r"(?:object|class)\s+(\w+)\s*(?:\([^)]*\))?\s*:\s*Tool\s*\{(.*?)(?=\n    /\*\*|\n    object |\Z)", text, re.S):
            body = m.group(2)
            name = re.search(r'name\s*=\s*"([^"]*)"', body)
            risk = re.search(r"risk\s*=\s*RiskLevel\.(\w+)", body)
            out.append((m.group(1), name.group(1) if name else None, risk.group(1) if risk else None))
    return out


def doc_rows():
    """Returns {tool_name: risk} from the table in docs/TOOLS.md (rows that start with | `name` |)."""
    rows = {}
    for m in re.finditer(r"^\|\s*`([a-z0-9_]+)`\s*\|\s*(low|medium|high)\s*\|", read("docs/TOOLS.md"), re.M):
        rows[m.group(1)] = m.group(2).upper()
    return rows


def check_some_tools_found():
    if not kotlin_tools(): return "found no 'object X : Tool' or 'class X : Tool' in the tools folder: has a file moved or the format changed?"


def check_names_are_valid_and_unique():
    names = [n for _, n, _ in kotlin_tools()]
    bad = [n for n in names if n is None or not NAME_RULE.match(n)]
    if bad: return f"tool names must be lower case letters, digits and _ (2 to 40 characters): {bad}"
    dup = sorted({n for n in names if names.count(n) > 1})
    if dup: return f"two tools share a name: {dup}"


def check_every_tool_is_registered():
    text = read(KT)
    m = re.search(r"fun all\([^)]*\)\s*:\s*List<Tool>\s*=\s*listOf\((.*)", text)
    if not m: return "could not find 'fun all(...): List<Tool> = listOf(...)' in BuiltInTools.kt"
    listed = set(re.findall(r"\b([A-Z]\w*)\b", m.group(1)))
    missing = [o for o, _, _ in kotlin_tools() if o not in listed]
    if missing: return f"tool object(s) never registered in all(): {missing}"


def check_every_tool_has_a_risk():
    missing = [n for _, n, r in kotlin_tools() if r is None]
    if missing: return f"no risk level on: {missing}"


def check_docs_list_every_tool_with_the_same_risk():
    rows = doc_rows()
    problems = []
    for _, name, risk in kotlin_tools():
        if name not in rows: problems.append(f"{name} is not in the table in docs/TOOLS.md")
        elif rows[name] != risk: problems.append(f"{name}: code says {risk}, docs/TOOLS.md says {rows[name]}")
    extra = sorted(set(rows) - {n for _, n, _ in kotlin_tools()})
    if extra: problems.append(f"docs/TOOLS.md lists tools that do not exist in code: {extra}")
    if problems: return "; ".join(problems)


def check_a_high_risk_tool_cannot_do_harm_yet():
    # Until the confirmation gate exists (Step 1.3), a HIGH tool may only be the do-nothing test tool.
    gate = (ROOT / "app/src/main/java/savah/assistant/tools/RiskGate.kt").exists()
    if gate: return None
    bad = [n for _, n, r in kotlin_tools() if r == "HIGH" and not (n or "").startswith("test_")]
    if bad: return f"HIGH-risk tool(s) {bad} exist before the confirmation gate (Step 1.3). Name them test_* and make them do nothing."


CHECKS = [
    ("tools: the tool classes are found", check_some_tools_found),
    ("tools: names are valid and unique", check_names_are_valid_and_unique),
    ("tools: every tool object is registered in all()", check_every_tool_is_registered),
    ("tools: every tool has a risk level", check_every_tool_has_a_risk),
    ("tools: docs/TOOLS.md matches the code (names and risk)", check_docs_list_every_tool_with_the_same_risk),
    ("tools: no real high-risk tool before the confirmation gate", check_a_high_risk_tool_cannot_do_harm_yet),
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
