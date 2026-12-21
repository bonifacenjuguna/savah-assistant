# Commit format (the same in every repo)

Every commit comes as **one block** the owner pastes into Windows PowerShell 5.1: go to the repo, stage, commit with the message, tag (releases only), show the status.
Nothing in the format belongs to one project. The only project-specific part is the folder after `cd`, which comes from that project's handoff
(Savah: `docs/HANDOFF.md`, "The owner's setup").

## The block

```
cd <REPO_FOLDER>
git add -A
@'
<type>: <subject>

<one or two sentences: what this commit is and why>

<Section>
- <what changed, in words a person understands>
<Section>
- <...>

Results
- <what the owner's own run showed>
Still to do (tracked in <file>): <open items, or "nothing">
'@ | git commit -F -
git tag v<version>
git status
```

## Rules

1. **`<REPO_FOLDER>`** is the folder of the repo this commit is for, taken from that repo's handoff. Never reuse another repo's path, never leave the
   placeholder in an answer. If the folder is not written down anywhere, ask once and record it in the handoff.
2. **One block, always.** No separate subject block and no separate description block.
3. **`git tag v<version>` only on a release** (a build that bumps the version). Leave the line out for docs, chore and fix-up commits.
4. **Subject:** `<type>: <subject>`, 72 characters or fewer, no full stop. Types: `feat`, `fix`, `docs`, `chore`, `refactor`, `test`. A release says the
   version: `feat: <Project> <version> - <what this build adds>`.
5. **Sections:** pick the ones that fit the change and skip empty ones. Savah uses `App`, `Scripts`, `Fixes to existing code`,
   `Docs and tests`; another repo can use `UI`, `Build`, `Data` and so on. `Results` and `Still to do` are always there.
6. **Results** report only what the owner sent, short and in the gate's own words (`Unit tests PASS. Android Lint PASS. Backup 18/18, repo 20/20.`).
   Nothing run or reported yet: write `Not run yet.` Never claim a pass the owner did not show.
7. **Still to do** names where the list lives (`docs/ROADMAP.md`) and lists what is open, including phone taps not reported yet.
8. **Typing safety in PowerShell 5.1:** ASCII only (no long dashes, arrows, curly quotes or emoji; they turn into garbage). The line `@'` ends its line, and the
   closing `'@` starts its line with nothing before it. Do not put `'@` inside the text. Do not indent the message. Apostrophes inside are fine.
9. **More than one repo in one answer:** one full block per repo, each with its own `cd`.

## Worked example (Savah)

```
cd C:\Users\Boniface\Desktop\GitHub\savah-assistant-v2
git add -A
@'
docs: mark Steps 2.1 and 2.2 done (all gates passed)

Steps 2.1 (database, Tasks screen) and 2.2 (task and note tools) are done: all gates passed on the owner's PC.

Docs and tests
- ROADMAP and HANDOFF: 2.1 and 2.2 marked done; next step is 2.3 (reminders and alarms). Phone taps #56 to #78 are listed as not reported yet.
- HANDOFF records the rewritten git history (18 commits, one tag per release, not pushed) and the one-block commit-and-tag rule.

Results
- Unit tests PASS. Android Lint PASS. Backup 18/18, schedule 43/43, notifications 45/45, repo 20/20, tool 23/23, db 12/12, leak 10/10. Script syntax PASS.
Still to do (tracked in docs/ROADMAP.md): phone taps #56 to #78; Step 2.3 reminders and alarms; tasks and notes in backups; detekt and ktlint.
'@ | git commit -F -
git status
```

(No `git tag` line here: this commit is not a release.)
