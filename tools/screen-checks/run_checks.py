"""Steps 4.1 and 4.2: the screen tools stay gated, verified and private."""
import pathlib, sys
ROOT = pathlib.Path(__file__).resolve().parents[2]
T = ROOT / "app/src/main/java/savah/assistant/tools"
read = lambda n: (T / n).read_text(encoding="utf-8")
bad = []
for f in ("TapTool.kt", "TapConfirmedTool.kt", "TypeTextTool.kt", "ScrollTool.kt", "PressKeyTool.kt"):
    if "ScreenAct.run(" not in read(f) or "ScreenAct.verification(" not in read(f): bad.append(f + " skips observe-act-verify")
if "ScreenMatch.risky(" not in read("TapTool.kt"): bad.append("tap lost its guard for Send, Pay and Delete")
if "RiskLevel.HIGH" not in read("TapConfirmedTool.kt"): bad.append("tap_confirmed must be high risk")
if "historyMessage = head" not in read("ScreenAct.kt"): bad.append("screen words must stay out of the action history")
svc = (ROOT / "app/src/main/java/savah/assistant/accessibility/SavahAccessibilityService.kt").read_text(encoding="utf-8")
if "TypeOutcome.PASSWORD" not in svc: bad.append("type_text must refuse password fields")
ui = ROOT / "app/src/main/java/savah/assistant/ui"
if "rememberSaveable(saver = listSaver" not in (ui / "MainActivity.kt").read_text(encoding="utf-8"): bad.append("the open page must survive a rebuilt screen")
if "ToolRuns.scope" not in (ui / "ToolsScreen.kt").read_text(encoding="utf-8"): bad.append("tool runs must outlive the Tools screen")
if "columnGap(" not in svc or "dispatchGesture(" not in svc: bad.append("words that are not pressable must still be tappable")
scr = (ui / "ToolsScreen.kt").read_text(encoding="utf-8")
if not 0 < scr.find('SectionHeader("Check a call")') < scr.find('SectionHeader("Registered tools")'): bad.append("Check a call must stay above the long tool list")
print("FAIL screen: " + "; ".join(bad) if bad else "PASS screen: actions are verified, risky taps ask, passwords are refused")
sys.exit(1 if bad else 0)
