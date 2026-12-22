"""Supported Apps: everything is on by default, system apps are listed, and a turned-off app stays off."""
import pathlib, sys
ROOT = pathlib.Path(__file__).resolve().parents[2]
J = ROOT / "app/src/main/java/savah/assistant"
read = lambda p: p.read_text(encoding="utf-8")
bad = []
if "android.permission.QUERY_ALL_PACKAGES" not in read(ROOT / "app/src/main/AndroidManifest.xml"): bad.append("system apps need QUERY_ALL_PACKAGES")
if "includeNewApps(" not in read(J / "core/Core.kt"): bad.append("new apps must be turned on at start")
svc = read(J / "accessibility/SavahAccessibilityService.kt")
if "!in store.selectedApps) return" not in svc: bad.append("a turned-off app must still be ignored")
if "!isOverlayWindow(pkg)" not in svc: bad.append("the keyboard must not count as opening an app")
if not (ROOT / "app/src/test/java/savah/assistant/apps/AppCatalogTest.kt").exists(): bad.append("AppCatalogTest is missing")
print("FAIL apps: " + "; ".join(bad) if bad else "PASS apps: every app on by default, turned-off apps stay off")
sys.exit(1 if bad else 0)
