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


UI_DIR = "app/src/main/java/savah/assistant/ui"


def check_the_runner_tells_the_action_log_about_every_run():
    # Step 1.5: ToolRunner.run is the only door, so it is also the one place that makes sure no action goes unwritten.
    text = read(TOOLS_DIR + "/ToolRunner.kt")
    if not re.search(r"recorder:\s*ActionRecorder\s*=\s*ActionRecorder\.None", text): return "ToolRunner.run lost its 'recorder: ActionRecorder = ActionRecorder.None' parameter"
    if "recorder.record(" not in text: return "ToolRunner.run no longer calls recorder.record(...), so runs would not reach the action log"
    if not re.search(r"val report = runCore\(", text): return "ToolRunner.run should call runCore once and record its report (every way out of a run is recorded)"


def check_the_tools_screen_saves_its_runs():
    if "recorder = ActionLogs.get(" not in read(UI_DIR + "/ToolsScreen.kt"): return "ToolsScreen.kt runs tools without the action log (recorder = ActionLogs.get(ctx))"


def check_replay_goes_through_the_runner_and_the_gate():
    text = read(TOOLS_DIR + "/ActionLog.kt")
    m = re.search(r"object ActionReplay\s*\{(.*?)\n\}", text, re.S)
    if not m: return "could not find 'object ActionReplay' in ActionLog.kt"
    body = m.group(1)
    if "ToolRunner.run(" not in body: return "ActionReplay no longer runs the saved call through ToolRunner.run (that would skip validation and the risk gate)"
    if "replayOf = record.id" not in body: return "a replay is no longer saved with replayOf = record.id"
    if re.search(r"approver:\s*Approver\s*=\s*Approver\.DenyAll", body) is None: return "ActionReplay.replay must default 'approver' to Approver.DenyAll (no approver = no high-risk replay)"


def check_the_history_tab_is_wired_and_asks_again():
    menu = read(UI_DIR + "/MenuScreens.kt")
    if 'HISTORY("History")' not in menu or "DevHistoryPanel(" not in menu: return "Developer no longer has the History tab (MenuScreens.kt)"
    panel = read(UI_DIR + "/ActionHistoryPanel.kt")
    if "ActionReplay.replay(" not in panel: return "the History tab has no Replay"
    if "approval.approver" not in panel: return "the History tab must pass the confirmation dialog's approver to Replay, or a replayed high-risk action could never run (or run unasked)"
    if "ApprovalDialog(approval)" not in panel: return "the History tab does not show the confirmation dialog"


def check_the_confirmation_dialog_fails_closed():
    text = read(UI_DIR + "/ToolApproval.kt")
    if "onDismissRequest = { p.answer.complete(false) }" not in text: return "closing the confirmation box must answer no"
    if text.count("complete(true)") != 1: return f"only the 'Run it' button may answer yes; found {text.count('complete(true)')} places that do"
    if not re.search(r"confirmButton\s*=\s*\{\s*TextButton\(onClick\s*=\s*\{\s*p\.answer\.complete\(true\)", text): return "the one yes must be the 'Run it' confirm button"


def check_the_action_log_stays_small_and_private():
    text = read(TOOLS_DIR + "/ActionLog.kt")
    m = re.search(r"DEFAULT_MAX_ENTRIES\s*=\s*(\d+)", text)
    if not m or not (1 <= int(m.group(1)) <= 1000): return "ActionLog.DEFAULT_MAX_ENTRIES must exist and be between 1 and 1000 (the file must stay small)"
    if "Files.move(" not in text and "renameTo(" not in text: return "ActionLog no longer rewrites its file through a side file (a crash could lose the history)"
    if "filesDir" not in text: return "the action log must live in the app's private folder (filesDir)"
    for bad in ("getExternalFilesDir", "externalCacheDir", "Environment.getExternalStorage"):
        if bad in text: return f"the action log must not be written to shared storage ({bad})"


def check_the_docs_name_every_outcome():
    docs = read("docs/TOOLS.md")
    labels = re.findall(r'[A-Z_]+\("([a-z ]+)"\)', read(TOOLS_DIR + "/ActionLog.kt").split("enum class Outcome")[1].split("companion")[0])
    if not labels: return "could not read the outcome labels in ActionLog.kt"
    missing = [l for l in labels if f"`{l}`" not in docs]
    if missing: return f"docs/TOOLS.md does not list these action log outcomes (in backticks): {missing}"
    for word in ("Developer > History", "Replay"):
        if word not in docs: return f"docs/TOOLS.md does not explain '{word}'"


def check_the_action_log_tests_exist():
    for name, need in (("ActionLogTest.kt", 20), ("ActionReplayTest.kt", 14)):
        p = ROOT / "app/src/test/java/savah/assistant/tools" / name
        if not p.exists(): return f"app/src/test/.../tools/{name} is missing: the proof for the action log and replay"
        n = len(re.findall(r"@Test", p.read_text(encoding="utf-8")))
        if n < need: return f"{name} has only {n} tests (expected at least {need}): were some deleted?"


def check_the_task_and_note_tools_are_safe_and_wired():
    # Step 2.2: create_task, update_task, create_note, search_notes.
    by_name = {n: r for _, n, r in kotlin_tools()}
    want = {"create_task": "MEDIUM", "update_task": "MEDIUM", "create_note": "MEDIUM", "search_notes": "LOW"}
    for name, risk in want.items():
        if name not in by_name: return f"the tool {name} is missing"
        if by_name[name] != risk: return f"{name} must be {risk} risk (it {'only reads' if risk == 'LOW' else 'changes what the person saved'}); the code says {by_name[name]}"
    for f in ("CreateTaskTool.kt", "UpdateTaskTool.kt", "CreateNoteTool.kt", "SearchNotesTool.kt"):
        text = read(TOOLS_DIR + "/" + f)
        if "withContext(Dispatchers.IO)" not in text: return f"{f} must touch the database inside withContext(Dispatchers.IO) (the main thread must never wait for the disk)"
        if f in ("CreateTaskTool.kt", "UpdateTaskTool.kt") and "DueDate.parse(" not in text: return f"{f} no longer refuses a due time in the past (DueDate.parse)"
    if "findOpen(" not in read(TOOLS_DIR + "/CreateTaskTool.kt") or "allow_duplicate" not in read(TOOLS_DIR + "/CreateTaskTool.kt"): return "create_task lost its duplicate rule (findOpen / allow_duplicate)"
    if "AndroidDataAccess(" not in read(TOOLS_DIR + "/ToolRegistry.kt"): return "Tools.get must register the tools with AndroidDataAccess (the real database)"
    if "DataAccess.Unavailable" not in read(KT): return "BuiltInTools.all must default to DataAccess.Unavailable so a registry without a database fails cleanly"
    p = ROOT / "app/src/test/java/savah/assistant/tools/DataToolsTest.kt"
    if not p.exists(): return "DataToolsTest.kt is missing: the proof for the task and note tools"
    n = len(re.findall(r"@Test", p.read_text(encoding="utf-8")))
    if n < 30: return f"DataToolsTest.kt has only {n} tests (expected at least 30): were some deleted?"
    docs = read("docs/TOOLS.md")
    for word in ("allow_duplicate", "in the past", "Task numbers"):
        if word not in docs: return f"docs/TOOLS.md no longer explains '{word}'"


def check_the_calendar_tools_are_safe_and_wired():
    # Step 2.4 and 2.5: create_event, list_events, the Today page.
    by_name = {n: r for _, n, r in kotlin_tools()}
    want = {"create_event": "MEDIUM", "list_events": "LOW"}
    for name, risk in want.items():
        if name not in by_name: return f"the tool {name} is missing"
        if by_name[name] != risk: return f"{name} must be {risk} risk ({'it only reads the calendar' if risk == 'LOW' else 'it changes the phone calendar'}); the code says {by_name[name]}"
    for f in ("CreateEventTool.kt", "ListEventsTool.kt"):
        if "withContext(Dispatchers.IO)" not in read(TOOLS_DIR + "/" + f): return f"{f} must use the calendar inside withContext(Dispatchers.IO) (the main thread must never wait for the calendar provider)"
    create = read(TOOLS_DIR + "/CreateEventTool.kt")
    for word in ("EventRules.parse(", "allow_duplicate", "canWrite()", "override suspend fun verify"):
        if word not in create: return f"CreateEventTool.kt lost '{word}' (past starts, duplicates, the permission check and the read-back)"
    android = read("app/src/main/java/savah/assistant/calendar/AndroidCalendarAccess.kt")
    for word in ("SecurityException", "READ_CALENDAR", "WRITE_CALENDAR", "CalResult.Denied", "CalResult.NoCalendar"):
        if word not in android: return f"AndroidCalendarAccess.kt lost '{word}': a missing permission or calendar must be a normal answer, not a crash"
    manifest = read("app/src/main/AndroidManifest.xml")
    for perm in ("READ_CALENDAR", "WRITE_CALENDAR"):
        if perm not in manifest: return f"the manifest no longer declares {perm}"
    if "override val calendar" not in read(TOOLS_DIR + "/DataAccess.kt"): return "AndroidDataAccess must give the tools the real calendar"
    if "Dest.TODAY" not in read("app/src/main/java/savah/assistant/ui/MainActivity.kt") or "Dest.TODAY" not in read("app/src/main/java/savah/assistant/ui/DrawerContent.kt"):
        return "the Today page is not wired into MainActivity.kt and the menu (DrawerContent.kt)"
    if "DayPlanner.build(" not in read("app/src/main/java/savah/assistant/ui/TodayScreen.kt"): return "TodayScreen must draw what DayPlanner.build returns (the rules are unit tested there)"
    for rel, need in (("calendar/EventRulesTest.kt", 25), ("calendar/DayPlannerTest.kt", 18), ("tools/CalendarToolsTest.kt", 22)):
        p = ROOT / "app/src/test/java/savah/assistant" / rel
        if not p.exists(): return f"app/src/test/.../{rel} is missing: the proof for the calendar"
        n = len(re.findall(r"@Test", p.read_text(encoding="utf-8")))
        if n < need: return f"{rel} has only {n} tests (expected at least {need}): were some deleted?"
    docs = read("docs/TOOLS.md")
    for word in ("Calendar tools", "Overlaps", "all-day", "Allow calendar"):
        if word not in docs: return f"docs/TOOLS.md no longer explains '{word}'"


def check_read_screen_is_private():
    # Step 3.2: read_screen.
    if {n: r for _, n, r in kotlin_tools()}.get("read_screen") != "LOW": return "read_screen must exist and be LOW risk (it only reads)"
    if "historyMessage = head" not in read(TOOLS_DIR + "/ReadScreenTool.kt"): return "read_screen must save only a summary in the action log, not the words on the screen"
    if "historyMessage" not in read(TOOLS_DIR + "/ActionLog.kt"): return "the action log no longer honours historyMessage"
    reader = read("app/src/main/java/savah/assistant/screen/ScreenReader.kt")
    if "selectedApps" not in reader: return "read_screen must only read apps in Supported Apps"
    if "isPassword" not in read("app/src/main/java/savah/assistant/accessibility/SavahAccessibilityService.kt"): return "password fields must stay hidden"


def check_shizuku_runs_only_fixed_commands():
    # Step 3.3.
    if {n: r for _, n, r in kotlin_tools()}.get("shizuku_command") != "MEDIUM": return "shizuku_command must exist and be MEDIUM risk"
    tool = read(TOOLS_DIR + "/ShizukuCommandTool.kt")
    for word in ("allowed = ShellCommands.COMMANDS", "allowed = ShellCommands.KEYS", "allowed = ShellCommands.SETTINGS", "ShellCommands.argv("):
        if word not in tool: return f"ShizukuCommandTool.kt lost '{word}': no free text may reach the shell"
    cmds = read("app/src/main/java/savah/assistant/shizuku/ShellCommands.kt")
    if re.search(r'"(sh|su)"', cmds) or '"-c"' in cmds: return "ShellCommands must never start a shell interpreter"
    if "ShizukuProvider" not in read("app/src/main/AndroidManifest.xml"): return "the manifest lost ShizukuProvider"


CHECKS = [
    ("shizuku: only fixed commands, no shell interpreter, provider declared", check_shizuku_runs_only_fixed_commands),
    ("screen: read_screen is low risk, limited to supported apps and keeps screen text out of the history", check_read_screen_is_private),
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
    ("history: the runner tells the action log about every run", check_the_runner_tells_the_action_log_about_every_run),
    ("history: the Tools screen saves its runs", check_the_tools_screen_saves_its_runs),
    ("history: replay goes through the runner and the risk gate", check_replay_goes_through_the_runner_and_the_gate),
    ("history: the History tab is wired and replay asks again", check_the_history_tab_is_wired_and_asks_again),
    ("history: the confirmation dialog fails closed (one yes only)", check_the_confirmation_dialog_fails_closed),
    ("history: the action log stays small and private", check_the_action_log_stays_small_and_private),
    ("history: docs/TOOLS.md names every outcome and Replay", check_the_docs_name_every_outcome),
    ("history: the action log tests exist", check_the_action_log_tests_exist),
    ("calendar: create_event and list_events have the right risk, ask for permission, read back, and Today is wired", check_the_calendar_tools_are_safe_and_wired),
    ("data tools: task and note tools have the right risk, refuse past dates and duplicates, use the database off the main thread", check_the_task_and_note_tools_are_safe_and_wired),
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
