"""Repo hygiene checks. Fast, no Android needed. Run by scripts/quality.* (and by hand: python tools/repo-checks/run_checks.py).

Every check is one small function that returns None when fine or a short reason when not. To add a check: write the function and
append it to CHECKS at the bottom. Add one whenever a mistake got past the existing checks.
"""
import re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


def gradle_value(name):
    m = re.search(name + r'\s*=\s*"?([^"\n]+)"?', read("app/build.gradle.kts"))
    return m.group(1).strip() if m else None


def check_version_in_changelog():
    v = gradle_value("versionName")
    m = re.search(r"^## (\S+)", read("CHANGELOG.md"), re.M)
    if not m: return "CHANGELOG.md has no '## <version>' heading"
    if m.group(1) != v: return f"build.gradle.kts says {v} but the newest CHANGELOG entry is {m.group(1)}"


def check_version_in_readme():
    v = gradle_value("versionName")
    if f"Version {v}" not in read("README.md") and f"**Version {v}**" not in read("README.md"):
        return f"README.md does not mention 'Version {v}'"


def check_version_in_handoff():
    v = gradle_value("versionName")
    if v not in read("docs/HANDOFF.md"): return f"docs/HANDOFF.md does not mention {v}. Update it with every build."


def check_version_in_roadmap():
    v = gradle_value("versionName")
    if v not in read("docs/ROADMAP.md"): return f"docs/ROADMAP.md progress table does not mention {v}"


def check_local_model_library_pinned():
    g = read("app/build.gradle.kts")
    if not re.search(r'litertlm-android:\d+\.\d+\.\d+"', g): return "litertlm-android needs an exact version, not latest.release"
    k = re.search(r'kotlin\.android"\)\s*version\s*"(\d+)\.(\d+)', read("build.gradle.kts"))
    if not k or (int(k.group(1)), int(k.group(2))) < (2, 2): return "LiteRT-LM needs Kotlin 2.2 or newer"


def check_local_model_uses_callback():
    k = read("app/src/main/java/savah/assistant/llm/LiteRtRunner.kt")
    if "MessageCallback" not in k or ".collect" in k: return "use the callback form of sendMessageAsync: the Flow form crashes on LiteRT-LM 0.16.1"


def check_version_code_is_number():
    c = gradle_value("versionCode")
    if not (c and c.isdigit() and int(c) > 0): return f"versionCode is '{c}'"


def check_ps1_ascii_only():
    bad = []
    for f in (ROOT / "scripts").glob("*.ps1"):
        for i, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
            if any(ord(ch) > 127 for ch in line): bad.append(f"{f.name}:{i}")
    if bad: return "non-ASCII characters (Windows PowerShell 5.1 breaks on them): " + ", ".join(bad[:5])


def check_script_pairs():
    names = {f.stem for f in (ROOT / "scripts").glob("*.ps1")} | {f.stem for f in (ROOT / "scripts").glob("*.sh")}
    missing = [n for n in sorted(names) if not (ROOT / f"scripts/{n}.ps1").exists() or not (ROOT / f"scripts/{n}.sh").exists()]
    if missing: return "needs both a .ps1 and a .sh: " + ", ".join(missing)


def check_scripts_use_the_app_package():
    app_id = gradle_value("applicationId")
    bad = [f.name for f in (ROOT / "scripts").glob("setup_adb.*") if app_id not in f.read_text(encoding="utf-8")]
    if bad: return f"{', '.join(bad)} do not mention applicationId {app_id}"


def check_internet_stays_removed():
    m = read("app/src/main/AndroidManifest.xml")
    declared = re.findall(r'<uses-permission[^>]*android\.permission\.INTERNET[^>]*>', m)
    if not declared: return "the manifest no longer removes INTERNET (libraries merge it back in)"
    if not all('tools:node="remove"' in d for d in declared): return "INTERNET is declared; Savah is offline by design"


def check_allow_backup_off():
    if 'android:allowBackup="false"' not in read("app/src/main/AndroidManifest.xml"):
        return 'android:allowBackup is not "false": app data could be copied to cloud backups'


def check_roadmap_has_progress_table():
    r = read("docs/ROADMAP.md")
    if "## Progress" not in r or "| Step | Status |" not in r: return "docs/ROADMAP.md lost its Progress table"


def check_every_checks_folder_runs():
    bad = [d.name for d in (ROOT / "tools").glob("*-checks") if d.is_dir() and not (d / "run_checks.py").exists()]
    if bad: return "folder without run_checks.py: " + ", ".join(bad)


def check_playbook_files_exist():
    need = ["docs/HANDOFF.md", "docs/BUILD_PLAYBOOK.md", "docs/COMMITS.md", "docs/SMOKE_TEST.md", "docs/ROADMAP.md", "docs/PROJECT_SPEC.md"]
    missing = [n for n in need if not (ROOT / n).exists()]
    if missing: return "missing: " + ", ".join(missing)


# The old "A V" logo from the app Savah was started from. It must never come back (it once survived as a night-mode splash).
OLD_LOGO_PATH_SNIPPETS = ["136.86,108.16 L162.7,152.53", "M103.71,167.42 L136.86,108.16"]


def check_old_logo_is_gone():
    hits = []
    for folder in ("app/src/main/res", "branding"):
        for f in (ROOT / folder).rglob("*"):
            if f.is_file() and f.suffix in (".xml", ".svg"):
                text = f.read_text(encoding="utf-8", errors="ignore")
                if any(sn in text for sn in OLD_LOGO_PATH_SNIPPETS): hits.append(str(f.relative_to(ROOT)))
    if hits: return "the old logo is in: " + ", ".join(hits)


def check_splash_has_one_logo():
    night = sorted(p.name for p in (ROOT / "app/src/main/res").glob("drawable-night*/splash_logo*"))
    if night: return "a night-only splash logo can show an old logo on dark phones: " + ", ".join(night)


def check_splash_logo_has_no_background():
    # The splash logo is the mark only. A filled circle behind it (the old white disc) shows as a white background on the splash.
    res = ROOT / "app/src/main/res/drawable"
    files = sorted(res.glob("splash_logo*.xml"))
    if not files: return "no splash_logo*.xml found"
    problems = []
    for f in files:
        text = f.read_text(encoding="utf-8")
        paths = re.findall(r"<path\b.*?/>", text, re.S)
        if len(paths) != 1: problems.append(f"{f.name} has {len(paths)} paths (expected only the mark)")
        if "A96,96" in text: problems.append(f"{f.name} still draws the background circle")
    themes = read("app/src/main/res/values/themes.xml")
    if "splash_logo_color" in themes: problems.append("themes.xml still uses splash_logo_color")
    for style, logo in (("Dark", "splash_logo_white"), ("Amoled", "splash_logo_white"), ("Light", "splash_logo_black")):
        m = re.search(r'name="Theme\.Savah\.Starting\.' + style + r'".*?</style>', themes, re.S)
        if not m or logo not in m.group(0): problems.append(f"the {style} splash should use {logo} (a mark that shows on its background)")
    if problems: return "; ".join(problems)


def check_new_chat_prompt_updates_itself():
    p = ROOT / "docs/NEW_CHAT_PROMPT.txt"
    if not p.exists(): return "docs/NEW_CHAT_PROMPT.txt is missing"
    t = p.read_text(encoding="utf-8")
    if "NEW_CHAT_PROMPT" not in t or "update" not in t.lower(): return "NEW_CHAT_PROMPT.txt no longer tells Claude to update the file itself after each build"
    if "NEW_CHAT_PROMPT" not in read("docs/BUILD_PLAYBOOK.md"): return "docs/BUILD_PLAYBOOK.md does not mention updating NEW_CHAT_PROMPT.txt"


def check_commit_format_is_one_block():
    """The commit comes as one PowerShell block (docs/COMMITS.md); the playbook, the prompt and the handoff must say the same."""
    if not (ROOT / "docs/COMMITS.md").exists(): return "docs/COMMITS.md is missing"
    c = read("docs/COMMITS.md")
    for need in ("git add -A", "@'", "'@ | git commit -F -", "git status", "cd <REPO_FOLDER>"):
        if need not in c: return f"docs/COMMITS.md lost a part of the block: {need}"
    for n in ("docs/BUILD_PLAYBOOK.md", "docs/NEW_CHAT_PROMPT.txt", "docs/HANDOFF.md"):
        t = read(n)
        if "COMMITS.md" not in t: return f"{n} does not point to docs/COMMITS.md"
        if "TWO SEPARATE CODE BLOCKS" in t or "two separate code blocks" in t.lower(): return f"{n} still asks for the commit in two code blocks"


def check_accessibility_keeper_is_wired():
    m = read("app/src/main/AndroidManifest.xml")
    if "WRITE_SECURE_SETTINGS" not in m: return "WRITE_SECURE_SETTINGS left the manifest: Savah can no longer switch its own Accessibility back on"
    i = m.find(".accessibility.AccessibilityKeeperReceiver")
    if i < 0: return "the AccessibilityKeeperReceiver is not in the manifest"
    block = m[i:m.find("</receiver>", i)]
    for a in ("MY_PACKAGE_REPLACED", "BOOT_COMPLETED"):
        if a not in block: return f"AccessibilityKeeperReceiver no longer listens for {a}"
    if "AccessibilityKeeper.ensureOn" not in read("app/src/main/java/savah/assistant/ui/MainActivity.kt"):
        return "MainActivity no longer calls AccessibilityKeeper.ensureOn when Savah opens"
    if not (ROOT / "app/src/test/java/savah/assistant/accessibility/AccessibilityKeeperTest.kt").exists():
        return "AccessibilityKeeperTest.kt is missing"


def check_no_secrets_committed():
    pat = re.compile(r'(api[_-]?key|secret|password)\s*[:=]\s*"[A-Za-z0-9_\-]{16,}"', re.I)
    hits = []
    for f in list((ROOT / "app/src").rglob("*.kt")) + list((ROOT / "scripts").glob("*")):
        try: text = f.read_text(encoding="utf-8")
        except Exception: continue
        if pat.search(text): hits.append(f.name)
    if hits: return "looks like a hard-coded secret in: " + ", ".join(hits[:5])


def check_test_fixtures_are_reproducible():
    # The gate rewrites the test fixtures on every run. They must come out byte for byte the same, or every run dirties git
    # (random salt, zip time stamps, or a text file written in the computer's own encoding made a second "noise" commit each time).
    ref = read("tools/backup-checks/svx_reference.py")
    if "date_time=(2024, 1, 1, 0, 0, 0)" not in ref or "z.writestr(n, d)" in ref: return "svx_reference.py must write zip entries with a fixed time stamp (_entry), not the current time"
    if "FIXTURE_SALT" not in read("tools/backup-checks/run_checks.py"): return "the encrypted test fixture must use the fixed FIXTURE_SALT and FIXTURE_NONCE"
    notif = read("tools/notif-checks/run_checks.py")
    if notif.count('encoding="utf-8", newline="\\n"') < 2: return "notif-checks must write matcher_vectors.json and .tsv as UTF-8 with LF line endings on every computer"


CHECKS = [
    ("model: the answer is read through the callback, not the Flow", check_local_model_uses_callback),
    ("model: the local AI library is pinned and Kotlin is new enough", check_local_model_library_pinned),
    ("branding: the splash logo has no background disc and shows on every splash", check_splash_logo_has_no_background),
    ("accessibility: the keeper is wired (receiver, app start, permission, test)", check_accessibility_keeper_is_wired),
    ("version: build.gradle.kts matches the newest CHANGELOG entry", check_version_in_changelog),
    ("version: README mentions the current version", check_version_in_readme),
    ("version: HANDOFF mentions the current version", check_version_in_handoff),
    ("version: ROADMAP mentions the current version", check_version_in_roadmap),
    ("version: versionCode is a positive number", check_version_code_is_number),
    ("scripts: .ps1 files are ASCII only", check_ps1_ascii_only),
    ("scripts: every script has a .ps1 and a .sh twin", check_script_pairs),
    ("scripts: setup_adb names the app's package", check_scripts_use_the_app_package),
    ("privacy: INTERNET stays removed from the manifest", check_internet_stays_removed),
    ("privacy: allowBackup stays off", check_allow_backup_off),
    ("privacy: no hard-coded secrets", check_no_secrets_committed),
    ("branding: the old logo is not in res or branding", check_old_logo_is_gone),
    ("branding: no night-only splash logo", check_splash_has_one_logo),
    ("docs: NEW_CHAT_PROMPT.txt exists and updates itself every build", check_new_chat_prompt_updates_itself),
    ("docs: the commit comes as one block, in the format of COMMITS.md", check_commit_format_is_one_block),
    ("docs: roadmap keeps its Progress table", check_roadmap_has_progress_table),
    ("docs: handoff, playbook, commit format, smoke test, roadmap and spec exist", check_playbook_files_exist),
    ("tools: every *-checks folder has a run_checks.py", check_every_checks_folder_runs),
    ("fixtures: the generated test files are the same bytes on every run", check_test_fixtures_are_reproducible),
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
