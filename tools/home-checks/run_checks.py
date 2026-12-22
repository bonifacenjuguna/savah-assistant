"""Home must keep linking to the Plan pages."""
import pathlib, sys
src = (pathlib.Path(__file__).resolve().parents[2] / "app/src/main/java/savah/assistant/ui/HomeScreen.kt").read_text(encoding="utf-8")
missing = [d for d in ("TODAY", "TASKS", "NOTES", "REMINDERS") if f"go(Dest.{d})" not in src]
print("FAIL home: no link to " + ", ".join(missing) if missing else "PASS home: links to all Plan pages")
sys.exit(1 if missing else 0)
