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


def check_the_risk_gate_exists():
    # Step 1.3 built the gate. If the file goes missing, a HIGH tool may only be the do-nothing test tool again.
    if (ROOT / TOOLS_DIR / "RiskGate.kt").exists(): return None
    bad = [n for _, n, r in kotlin_tools() if r == "HIGH" and not (n or "").startswith("test_")]
    if bad: return f"RiskGate.kt is missing and HIGH-risk tool(s) {bad} exist. Restore the gate, or name them test_* and make them do nothing."
    return "RiskGate.kt is missing (Step 1.3). Restore it."


def check_only_the_runner_executes_tools():
    # The gate only works if there is no other door: no other file that works with tools may call `.execute(` on one.
    # (Files that never touch the tools package, such as the flow engine's own executors, are not looked at.)
    allowed = {TOOLS_DIR + "/ToolRunner.kt"}
    hits = []
    for f in sorted((ROOT / "app/src/main").rglob("*.kt")):
        rel = f.relative_to(ROOT).as_posix()
        if rel in allowed: continue
        text = f.read_text(encoding="utf-8")
        if "savah.assistant.tools" not in text: continue
        for i, line in enumerate(text.splitlines(), 1):
            code = line.split("//")[0]
            if re.search(r"\.execute\(", code): hits.append(f"{rel}:{i}")
    if hits: return "a tool is executed outside ToolRunner (this skips the risk gate): " + ", ".join(hits)


def check_the_runner_asks_the_gate_and_defaults_to_no():
    text = read(TOOLS_DIR + "/ToolRunner.kt")
    gate = text.find("RiskGate.decide(")
    run = text.find(".execute(")
    if gate < 0: return "ToolRunner.kt no longer calls RiskGate.decide(...)"
    if run < 0: return "ToolRunner.kt no longer executes tools: has the file changed shape?"
    if gate > run: return "ToolRunner.kt executes a tool before it asks the RiskGate"
    if not re.search(r"approver:\s*Approver\s*=\s*Approver\.DenyAll", text): return "ToolRunner.run must default 'approver' to Approver.DenyAll (no approver = no high-risk tool)"
    if "needsConfirmation" not in read(TOOLS_DIR + "/RiskGate.kt"): return "RiskGate.kt no longer looks at RiskLevel.needsConfirmation"


def check_only_high_risk_needs_confirmation():
    text = read(TOOLS_DIR + "/ToolModel.kt")
    m = re.search(r"needsConfirmation:\s*Boolean\s*get\(\)\s*=\s*(.+)", text)
    if not m: return "could not find RiskLevel.needsConfirmation in ToolModel.kt"
    if m.group(1).strip() != "this == HIGH": return f"RiskLevel.needsConfirmation is '{m.group(1).strip()}', expected 'this == HIGH'"


def check_the_gate_tests_exist():
    p = ROOT / "app/src/test/java/savah/assistant/tools/RiskGateTest.kt"
    if not p.exists(): return "app/src/test/.../tools/RiskGateTest.kt is missing: the proof that high-risk tools never run unconfirmed"
    n = len(re.findall(r"@Test", p.read_text(encoding="utf-8")))
    if n < 10: return f"RiskGateTest.kt has only {n} tests (expected at least 10): were some deleted?"


def check_high_risk_is_never_retried():
    text = read(TOOLS_DIR + "/ToolRunner.kt")
    if not re.search(r"maxAttempts\s*=\s*if\s*\(\s*valid\.spec\.risk\.needsConfirmation\s*\)\s*1\b", text):
        return "ToolRunner must give a high-risk tool exactly one try: 'maxAttempts = if (valid.spec.risk.needsConfirmation) 1 else ...'"


def check_retries_are_bounded():
    text = read(TOOLS_DIR + "/ToolModel.kt")
    m = re.search(r"MAX_RETRIES\s*=\s*(\d+)", text)
    if not m or int(m.group(1)) > 3: return "ToolSpec.MAX_RETRIES must exist and be at most 3"
    if "retries in 0..MAX_RETRIES" not in text: return "ToolSpec no longer checks retries against MAX_RETRIES"


def check_the_trace_is_documented():
    docs = read("docs/TOOLS.md")
    stages = re.findall(r'\("([a-z ]+)"\)', read(TOOLS_DIR + "/Execution.kt").split("enum class Stage")[1].split("}")[0])
    missing = [s for s in stages if s not in docs]
    if not stages: return "could not read the stage names in Execution.kt"
    if missing: return f"docs/TOOLS.md does not mention these trace stages: {missing}"


def check_the_executor_tests_exist():
    p = ROOT / "app/src/test/java/savah/assistant/tools/ExecutorTest.kt"
    if not p.exists(): return "app/src/test/.../tools/ExecutorTest.kt is missing: the proof for retries, checks and the trace"
    n = len(re.findall(r"@Test", p.read_text(encoding="utf-8")))
    if n < 20: return f"ExecutorTest.kt has only {n} tests (expected at least 20): were some deleted?"


CHECKS = [
    ("tools: the tool classes are found", check_some_tools_found),
    ("tools: names are valid and unique", check_names_are_valid_and_unique),
    ("tools: every tool object is registered in all()", check_every_tool_is_registered),
    ("tools: every tool has a risk level", check_every_tool_has_a_risk),
    ("tools: docs/TOOLS.md matches the code (names and risk)", check_docs_list_every_tool_with_the_same_risk),
    ("tools: the risk gate exists", check_the_risk_gate_exists),
    ("tools: only ToolRunner executes tools (no side door)", check_only_the_runner_executes_tools),
    ("tools: the runner asks the gate first and defaults to no", check_the_runner_asks_the_gate_and_defaults_to_no),
    ("tools: only high risk needs confirmation", check_only_high_risk_needs_confirmation),
    ("tools: the gate tests exist", check_the_gate_tests_exist),
    ("tools: a high-risk tool is never retried", check_high_risk_is_never_retried),
    ("tools: retries are bounded (at most 3)", check_retries_are_bounded),
    ("tools: every trace stage is documented in TOOLS.md", check_the_trace_is_documented),
    ("tools: the executor tests exist", check_the_executor_tests_exist),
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
