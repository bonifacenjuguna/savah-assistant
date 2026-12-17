# Templates

A template is a normal flow with blanks written as `[[name]]` (lower case letters, digits and `_`). Before a flow is made the person fills the
blanks in; every `[[name]]` in names, targets, trigger values and conditions is replaced, node ids are renewed, and the flow arrives
**switched off**, unprotected and unstarred.

## Where templates live
| Kind | Where | Notes |
|---|---|---|
| Built in | `templates/BuiltInTemplates.kt` | Code, shipped with the app. 17 templates in 7 categories. |
| Made by you | `files/templates/mine.json` | Sealed with the Vault key when available. Made from a flow with *Save as template* or from *My templates*. |
| Imported | same file, marked `IMPORTED` | Ids are always prefixed `imp.` so a file can never replace a built-in or one of your own. |

Nothing is downloaded or uploaded. Favourites and recently used are kept in `state.json` beside it.

## File format
A template file is an ordinary `.svx` (see BACKUP_FORMAT.md), kind `FLOWS`, signed with the phone's key. Each flow JSON carries one extra block, ignored by older versions:

```json
"template": { "tid": "mine.ab12", "tagline": "...", "about": "...", "cat": "SCREEN", "diff": "EASY", "author": "Ada", "ver": 1,
              "tags": ["tap"], "slots": [ { "key": "app", "label": "App", "kind": "APP", "hint": "", "def": "" } ] }
```
Slot kinds: `APP` (a package name), `TEXT`, `NUMBER` (whole number 0 to 600000). A file whose flows use blanks that no slot declares is refused for those flows.

## Safety
Import shows who signed (valid / changed / new signer / trusted), the same plain-words review as shared flows, and what the flow needs. Adding a template only saves it.
Using it shows the review again for the finished flow. The signature proves the file is unchanged since signing and comes from that key; it does not prove who the person is.
Trusted keys are listed, and removable, on the Community tab.

## Community library (not built yet)
The Community tab is a designed placeholder. Planned: a curated, reviewed index; each entry signed by its publisher; the index itself signed; the app verifies before it shows anything. Nothing connects until that exists.
