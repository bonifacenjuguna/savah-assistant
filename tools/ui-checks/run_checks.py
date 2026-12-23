"""Screen rules: deleting asks first, user screens never point to Developer tools, Home lists each page once."""
import pathlib, re, sys
UI = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/java/savah/assistant/ui"
read = lambda n: (UI / n).read_text(encoding="utf-8")
bad = 0
def check(name, ok):
    global bad
    print(("PASS " if ok else "FAIL ") + name)
    bad += 0 if ok else 1

for f in ("TasksScreen.kt", "NotesScreen.kt", "RemindersScreen.kt", "PhrasesScreen.kt"):
    check(f + " asks before deleting", "ConfirmDelete(" in read(f))
for f in ("TasksScreen.kt", "NotesScreen.kt", "RemindersScreen.kt", "ListsScreen.kt", "PhrasesScreen.kt", "TodayScreen.kt"):
    shown = [l for l in read(f).splitlines() if "EmptyState(" in l or "Text(" in l]
    check(f + " shows no developer wording", not any("Developer >" in l or "Database: schema" in l for l in shown))
for f, raw in (("ActivitySettingsScreens.kt", "}) { Text(\"Clear\") }\n        }"), ("MenuScreens.kt", "onClick = { Core.clearActivity() }"),
               ("MenuScreens.kt", "onClick = { AppLog.clear(ctx)"), ("LearningScreen.kt", "onClick = { io { store.forget"),
               ("DictionaryScreen.kt", "onClick = { scope.launch { message = say(ctx, \"dictionary_remove\""), ("ScriptSheets.kt", "onClick = { ScriptRepo.remove")):
    check(f + " removes only after a yes", "rememberConfirm()" in read(f) and (f == "ActivitySettingsScreens.kt" or raw not in read(f)))
dests = re.findall(r"Shortcut\(.*go\(Dest\.(\w+)\)", read("HomeScreen.kt"))
check("Home lists each page once", len(dests) >= 12 and len(dests) == len(set(dests)))
sys.exit(1 if bad else 0)
