# Variable Manager (v0.0.4)

Where the code lives
- `core/VarDecl.kt` — `VarType`, `VarScope`, `VarDecl` (a variable's definition) and its JSON. `Workflow.vars` holds a flow's own (local) definitions, so they are copied, versioned, backed up and shared with the flow.
- `vars/VarRules.kt` — names, types, lenient number reading for screen text, range checks, type-aware comparisons. Pure Kotlin.
- `vars/VarSpace.kt` — what one run can see: globals + the flow's locals, closest scope wins; every write is checked; `copy()` is the debugger's sandbox.
- `vars/VarStoreCodec.kt`, `vars/VarRepo.kt` — encrypted storage (`variables` key in `Store.SECURE_KEYS`) and the live state the screens watch.
- `vars/VarUsage.kt`, `vars/VarHealth.kt` — which flows use which names, safe rename, and the Check tab.
- `vars/VarTransfer.kt` — `.svx` export/import (hidden values and screen text are never written).
- `debug/FlowInterpreter.kt` — routes `Set variable` / `Read text` to saved variables when the name is declared, otherwise keeps the old temporary behaviour.
- `ui/VariablesScreen.kt`, `ui/VariableEditor.kt` — the page (menu, Automate tab, search), editor, detail sheet, and the flow editor's Variables sheet.

Rules worth remembering
1. A name is looked up in the flow's locals, then the globals. A write to a declared name changes that variable; any other name is a temporary run variable.
2. A variable kept after the run refuses text read from the screen (and anything built from it) unless `allowScreen` is on; such a variable is always hidden and never exported.
3. A refused write fails the step with a reason that never contains the value.
4. The debugger works on a copy unless "Change my real variables" is chosen for an on-device run.
5. Backups: format version 2 only when variables are present, so older apps can still open every other file.

Known limits
- Renaming a local variable starts it again from its starting value (its saved value is kept under the old name and then dropped). A global keeps its value when renamed.
- "Save as global" in the debugger creates the global at once, but the session in progress already has its copy, so it applies from the next run.
- Smart Analysis (aai) does not look at variables yet; the Check tab (`VarHealth`) does.
- A local that resets every run cannot be given a value by hand, because it would not last.
