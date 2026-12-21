"""Database checks (Roadmap Step 2.1). Fast, no Android needed. Run by scripts/quality.* (and by hand: python tools/db-checks/run_checks.py).

What they catch, in plain words:
  - a table was changed but the database version was not raised (the phone would crash or lose data on update),
  - the version was raised but there is no Migration to carry the old data over,
  - somebody added "start again with an empty database" (it silently deletes everything the person saved),
  - the database is read on the main thread, or written outside the app's private folder,
  - the one-time move of the old action log lost its safety rules.

Every check is a small function that returns None when fine or a short reason when not. Add one whenever a mistake got past these.
"""
import json, re, subprocess, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DATA = "app/src/main/java/savah/assistant/data"
SCHEMA_DIR = ROOT / "app/schemas/savah.assistant.data.SavahDatabase"


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def db_version():
    m = re.search(r"const val VERSION\s*=\s*(\d+)", read(DATA + "/SavahDatabase.kt"))
    return int(m.group(1)) if m else None


def entity_tables():
    text = strip_comments(read(DATA + "/Entities.kt"))
    return re.findall(r'@Entity\(tableName\s*=\s*"(\w+)"\)\s*data class (\w+)', text)


def declared_entities():
    m = re.search(r"entities\s*=\s*\[(.*?)\]", strip_comments(read(DATA + "/SavahDatabase.kt")), re.S)
    return re.findall(r"(\w+)::class", m.group(1)) if m else []


def check_version_and_export_are_declared():
    v = db_version()
    if v is None or v < 1: return "SavahDatabase.VERSION must be a number of 1 or more"
    text = strip_comments(read(DATA + "/SavahDatabase.kt"))
    if "version = SavahDatabase.VERSION" not in text: return "@Database must use 'version = SavahDatabase.VERSION' (one place to raise it)"
    if "exportSchema = true" not in text: return "@Database must keep exportSchema = true (the schema files are what the checks compare)"


def check_every_entity_is_in_the_database():
    pairs = entity_tables()
    if not pairs: return "no @Entity classes found in Entities.kt"
    declared = set(declared_entities())
    missing = [cls for _, cls in pairs if cls not in declared]
    extra = sorted(declared - {cls for _, cls in pairs})
    if missing: return "entity classes missing from @Database(entities = [...]): " + ", ".join(missing)
    if extra: return "@Database lists classes that are not entities in Entities.kt: " + ", ".join(extra)
    names = [t for t, _ in pairs]
    if len(set(names)) != len(names): return "two entities use the same table name"


def check_gradle_is_set_up_for_room():
    g = read("app/build.gradle.kts")
    root = read("build.gradle.kts")
    if 'id("com.google.devtools.ksp")' not in g: return "app/build.gradle.kts lost the KSP plugin (Room's compiler needs it)"
    if "room.schemaLocation" not in g: return "app/build.gradle.kts lost ksp { arg(\"room.schemaLocation\", ...) }: no schema files would be written"
    if "androidx.room:room-runtime" not in g or 'ksp("androidx.room:room-compiler' not in g: return "room-runtime and ksp(room-compiler) must both be dependencies"
    k = re.search(r'kotlin\.android"\)\s*version\s*"([\d.]+)"', root)
    s = re.search(r'com\.google\.devtools\.ksp"\)\s*version\s*"([\d.]+)-', root)
    if not k or not s: return "could not read the Kotlin and KSP versions in build.gradle.kts"
    if k.group(1) != s.group(1): return f"the KSP version starts with {s.group(1)} but Kotlin is {k.group(1)}: they must match or the build fails"


def check_no_destructive_fallback_and_no_main_thread_queries():
    bad = []
    for f in (ROOT / "app/src/main").rglob("*.kt"):
        text = strip_comments(f.read_text(encoding="utf-8"))
        for word in ("fallbackToDestructiveMigration", "allowMainThreadQueries"):
            if word in text: bad.append(f"{f.name}: {word}")
    if bad: return "forbidden: " + "; ".join(bad) + " (the first one deletes saved data, the second one freezes the screen)"


def check_every_version_step_has_a_migration():
    v = db_version()
    text = strip_comments(read(DATA + "/Migrations.kt"))
    steps = {(int(a), int(b)) for a, b in re.findall(r"Migration\(\s*(\d+)\s*,\s*(\d+)\s*\)", text)}
    need = {(k, k + 1) for k in range(1, v)}
    missing = sorted(need - steps)
    extra = sorted(s for s in steps if s not in need)
    if missing: return "SavahDatabase.VERSION is %d but there is no Migration for: %s (see docs/DATABASE.md)" % (v, ", ".join(f"{a}->{b}" for a, b in missing))
    if extra: return "Migrations.kt has steps that do not lead to the current version: " + ", ".join(f"{a}->{b}" for a, b in extra)


def check_the_exported_schema_matches_the_code():
    v = db_version()
    built = (ROOT / "app/build/generated/ksp").exists()
    if not SCHEMA_DIR.exists():
        if built: return "the app was built but app/schemas was not written: check ksp { arg(\"room.schemaLocation\", ...) } in app/build.gradle.kts"
        return None   # nothing built yet; the first build writes app/schemas, and then this check starts to bite
    missing = [k for k in range(1, v + 1) if not (SCHEMA_DIR / f"{k}.json").exists()]
    if missing: return "schema files missing for version(s) " + ", ".join(map(str, missing)) + ": keep every version's file in git (a migration test needs the old ones)"
    data = json.loads((SCHEMA_DIR / f"{v}.json").read_text(encoding="utf-8"))
    db = data.get("database", {})
    if db.get("version") != v: return f"{v}.json says version {db.get('version')}"
    in_json = sorted(e["tableName"] for e in db.get("entities", []))
    in_code = sorted(t for t, _ in entity_tables())
    if in_json != in_code: return f"the tables in {v}.json ({', '.join(in_json)}) differ from Entities.kt ({', '.join(in_code)}): build again, then commit app/schemas"


def check_a_committed_schema_never_changes_under_the_same_version():
    # If version N's file is already in git, the tables of version N must not change any more: raise the version and add a migration.
    v = db_version()
    path = f"app/schemas/savah.assistant.data.SavahDatabase/{v}.json"
    if not (ROOT / path).exists(): return None
    try:
        committed = subprocess.run(["git", "show", f"HEAD:{path}"], cwd=ROOT, capture_output=True, text=True, timeout=30)
    except Exception:
        return None   # no git here: skip
    if committed.returncode != 0: return None   # not committed yet (a new version, or no repository)
    norm = lambda t: t.replace("\r\n", "\n").strip()
    if norm(committed.stdout) != norm((ROOT / path).read_text(encoding="utf-8")):
        return f"the tables changed but SavahDatabase.VERSION is still {v}, and version {v} is already committed. Raise the version, add a Migration (docs/DATABASE.md), build, commit app/schemas"


def check_schemas_are_not_git_ignored():
    for line in read(".gitignore").splitlines():
        if line.strip().lstrip("/").rstrip("/") in ("schemas", "app/schemas", "**/schemas"): return f".gitignore ignores the schema files ({line.strip()}): they must be committed"


def check_the_database_is_private_and_off_the_main_thread():
    text = strip_comments(read(DATA + "/SavahDatabase.kt"))
    if re.search(r'FILE_NAME\s*=\s*"[^"]*[/\\\\]', text): return "the database file name must be a plain name (no folders): it lives in the app's private folder"
    if "Room.databaseBuilder(context.applicationContext" not in text: return "Databases.get must build Room with the application context"
    for f in (ROOT / "app/src/main").rglob("*.kt"):
        t = f.read_text(encoding="utf-8")
        for bad in ("getExternalFilesDir", "externalCacheDir"):
            if "databaseBuilder" in t and bad in t: return f"{f.name}: the database must not be written to shared storage"
    ui = strip_comments(read("app/src/main/java/savah/assistant/ui/TasksScreen.kt"))
    if ui.count("withContext(Dispatchers.IO)") < 4: return "TasksScreen must read and write the database inside withContext(Dispatchers.IO)"
    core = read("app/src/main/java/savah/assistant/core/Core.kt")
    if "Databases.warmUp(" not in core: return "Core.init no longer opens the database and moves the old action log in (Databases.warmUp)"
    if "Thread(" not in core.split("Databases.warmUp(")[0].split("\n")[-1]: return "Databases.warmUp must run in its own thread, not on the main thread"


def check_the_action_log_move_is_safe():
    mig = strip_comments(read(DATA + "/ActionLogMigration.kt"))
    dao = strip_comments(read(DATA + "/Daos.kt"))
    if "OnConflictStrategy.IGNORE" not in dao.split("interface ActionDao")[1]: return "ActionDao.insert must ignore an id that exists (moving the old file twice must never duplicate or overwrite)"
    if "keepId = true" not in mig: return "the move must keep the old ids (replay of #N points at them)"
    i, j = mig.find("dao.get("), mig.find("file.delete()")
    if i < 0 or j < 0 or i > j: return "the old file must be deleted only AFTER every entry was found in the database (dao.get before file.delete)"
    hist = read("app/src/main/java/savah/assistant/tools/ActionLog.kt")
    if "Databases.actionHistory(" not in hist: return "ActionLogs.get must return the database-backed history"
    if "ActionLogs.legacyFile" not in read(DATA + "/SavahDatabase.kt"): return "Databases must move the file that ActionLogs.legacyFile names"
    if "action_log.jsonl" not in hist: return "ActionLogs.legacyFile no longer names action_log.jsonl"
    if 'ActionRows.toEntity(r, keepId = true)' not in read(DATA + "/ActionLogMigration.kt").replace("\n", " "): return "the move no longer writes rows with ActionRows.toEntity(r, keepId = true)"


def check_the_data_tests_exist():
    base = ROOT / "app/src/test/java/savah/assistant/data"
    for name, need in (("TaskRulesTest.kt", 13), ("TaskRepositoryTest.kt", 21), ("ActionHistoryDbTest.kt", 14), ("ActionLogMigrationTest.kt", 12), ("DueDateTest.kt", 15), ("NoteRepositoryTest.kt", 18)):
        p = base / name
        if not p.exists(): return f"app/src/test/.../data/{name} is missing: the proof for the database layer"
        n = len(re.findall(r"@Test", p.read_text(encoding="utf-8")))
        if n < need: return f"{name} has only {n} tests (expected at least {need}): were some deleted?"


def check_the_docs_explain_changing_a_table():
    p = ROOT / "docs/DATABASE.md"
    if not p.exists(): return "docs/DATABASE.md is missing"
    t = p.read_text(encoding="utf-8")
    for word in ("Migration", "app/schemas", "VERSION", "fallbackToDestructiveMigration"):
        if word not in t: return f"docs/DATABASE.md does not mention '{word}'"


CHECKS = [
    ("database: the version is declared once and the schema is exported", check_version_and_export_are_declared),
    ("database: every entity is in the database, no table name repeats", check_every_entity_is_in_the_database),
    ("database: Gradle has Room, KSP (same Kotlin version) and the schema folder", check_gradle_is_set_up_for_room),
    ("database: no destructive fallback, no main-thread queries", check_no_destructive_fallback_and_no_main_thread_queries),
    ("database: every version step has a Migration", check_every_version_step_has_a_migration),
    ("database: the exported schema matches the code", check_the_exported_schema_matches_the_code),
    ("database: a committed schema is never changed under the same version", check_a_committed_schema_never_changes_under_the_same_version),
    ("database: schema files are not git-ignored", check_schemas_are_not_git_ignored),
    ("database: private file, opened off the main thread", check_the_database_is_private_and_off_the_main_thread),
    ("database: the old action log is moved safely, once", check_the_action_log_move_is_safe),
    ("database: the unit tests exist", check_the_data_tests_exist),
    ("database: docs/DATABASE.md explains how to change a table", check_the_docs_explain_changing_a_table),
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
