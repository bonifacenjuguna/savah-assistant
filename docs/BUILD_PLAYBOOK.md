# Build playbook: what every build must finish with

Follow this at the end of **every** roadmap step, in this order. It is what keeps a new chat as reliable as the old one.

## 1. Before changing anything
1. Read `HANDOFF.md`, `ROADMAP.md` (the Progress table says what is next), `PROJECT_SPEC.md` and the newest entry of `CHANGELOG.md`.
2. Say in two lines what you are about to build and what you will not touch.

## 2. Build the step
- Write the code, tests and scripts for the roadmap step. Reuse what exists (`AppLog`, `CrashLog`, `Permissions`, `PrivilegeStatus`, ...).
- Add a **check for this build**. Pick the cheapest that would have caught a real mistake:
  - Kotlin logic: a unit test in `app/src/test/...` (runs inside `quality`).
  - Rules or formats shared with scripts or docs: a function in `tools/repo-checks/run_checks.py`, or a new folder `tools/<name>-checks/run_checks.py`
    (any folder ending in `-checks` is picked up automatically by `scripts/quality.*`).
  - Something only visible on the phone: add 1 to 3 taps to `docs/SMOKE_TEST.md`.
- Keep every script pair (`.ps1` and `.sh`) in step.

## 3. Version and records (all in the same commit)
- **Version rule:** each roadmap step bumps the patch number: `0.0.1-beta.1` -> `0.0.2-beta.1`. A fix to an already tagged build is `beta.2`.
  `versionCode` goes up by 1 every build. Change both in `app/build.gradle.kts`.
- Add a `## <version>` entry at the top of `CHANGELOG.md` (what changed, in plain words, grouped as App / Scripts / Fixes / Docs and tests).
- Update `README.md` ("Version x"), the Progress table and the step's Status line in `ROADMAP.md`, and `docs/HANDOFF.md` ("Where we are", next step).
- `python tools/repo-checks/run_checks.py` fails when any of these forget the new version, so run it.

## 4. Update the quality gate for this build
- Make sure the new checks run from `scripts/quality.*` (they are discovered automatically). If a new kind of check is needed, add it to the script and
  to the `-List` output. Run `.\scripts\quality.ps1 -List` to confirm it appears.
- If the build adds a screen or a permission, extend `docs/SMOKE_TEST.md` and `PrivilegeStatus.kt`.

## 5. Hand back
1. A **patch zip** with only the changed files, in their folder structure, plus the **full project zip** (without `build` and `.gradle`).
2. Say honestly what could not be run here (Android build, tests, PowerShell scripts).
3. Give the owner the exact commands, in this order, each in a code block:
   `.\scripts\quality.ps1 -Fast` (about 3 min), then `.\scripts\quality.ps1` (about 6 min), then `.\scripts\quality.ps1 -Device` before tagging.
4. For every new thing the owner can try on the phone, give the exact text to type or paste (for example the JSON of a tool call), plus what he should see.
5. **Commit message and description, as two separate code blocks** (the subject line alone, then the description), then the commands:
   `git add -A`, `git commit` (paste both), `git tag v<version>`.
6. **Update `docs/NEW_CHAT_PROMPT.txt` yourself.** After every build, re-read it. If anything about how we work changed (new rules, new habits of the owner,
   a new kind of check, a changed folder or command), edit it in the same commit. Then send the current copy to the owner next to the zips, even when nothing
   changed, so he can use it for the next chat. He should never have to ask for this.
7. End with one line: "Next: Step x.y", and tell the owner to send the quality table and anything that failed.

## Commit format
Subject: `feat: Savah <version> - <what this build adds>` (use `fix:`, `docs:`, `chore:` when it fits).

Description sections, in this order, skipping empty ones:

```
<one sentence: what this build is>

App
- ...
Scripts
- ...
Fixes to existing code
- ...
Docs and tests
- ...
Results
- Unit tests: <n> passed. Android Lint: <n> errors. Reference checks: <list>. Repo checks: <n>/<n>.
Still to do (tracked in docs/ROADMAP.md): ...
```

Write what changed for a person, not file names only. Never claim a test passed unless the owner sent the output showing it.
