# The database (Step 2.1)

Savah keeps what the person saves in one SQLite file, `savah.db`, in the app's private folder (nothing else on the phone can read it, and it is never uploaded).
It is managed by **Room**, Google's wrapper around the phone's own SQLite. No internet is needed.

## What is in it (schema version 1)

| Table | What it holds | Screen / tool |
|---|---|---|
| `tasks` | title, notes, done, due time, created and changed time | Menu > Plan > **Tasks** (Step 2.1). Tools `create_task`, `update_task`: Step 2.2 |
| `notes` | title, body, times | later step |
| `reminders` | title, remind time, done | Step 2.3 |
| `action_log` | every tool run (the History tab in Developer) | Developer > History |

Code: `app/src/main/java/savah/assistant/data/` (`Entities.kt` the tables, `Daos.kt` the questions, `SavahDatabase.kt` the database and `Databases`, `Migrations.kt`).
Times are milliseconds since 1970. Sorting for the task list is done in Kotlin (`TaskRules.order`) so it is unit tested.

## The action log moved here (from `action_log.jsonl`)

Before Step 2.1 the History tab read a text file. At app start (in a small background thread) Savah reads that file **once**, copies every readable entry into `action_log`
with its **old id** (so "replay of #N" still works), checks that each one is in the database, and only then deletes the file. A crash half way is safe: entries that are
already there are skipped, never doubled. If anything is doubtful the file is kept and tried again at the next start. The Console shows one line (`Database: Moved N saved action(s) ...`).

## How to change a table (every time, in this order)

The database remembers its version on the phone. When the app is updated, Room compares that number with `SavahDatabase.VERSION`. If the tables changed and the number did not,
the app crashes at start. If the number went up and there is no `Migration`, it also stops. There is deliberately **no** `fallbackToDestructiveMigration` (it would silently
delete everything the person saved); `tools/db-checks` fails if it appears.

1. Change the class in `Entities.kt` (for example add `val priority: Int = 0` to `TaskEntity`).
2. Raise `SavahDatabase.VERSION` (1 becomes 2).
3. Add the step to `Migrations.ALL` in `Migrations.kt`, with SQL that keeps the old rows:
   ```kotlin
   val ALL: Array<Migration> = arrayOf(
       object : Migration(1, 2) {
           override fun migrate(db: SupportSQLiteDatabase) {
               db.execSQL("ALTER TABLE tasks ADD COLUMN priority INTEGER NOT NULL DEFAULT 0")
           }
       }
   )
   ```
   (add `import androidx.sqlite.db.SupportSQLiteDatabase`). A new column needs a `DEFAULT` that matches the default in the class.
4. Build once. Room writes `app/schemas/savah.assistant.data.SavahDatabase/2.json`. **Commit it together with the older ones** (`1.json` stays forever).
5. Run `.\scripts\quality.ps1 -Fast`. `tools/db-checks` fails when: the version has no migration for each step, a committed schema file changed under the same version,
   a table is missing from `@Database`, or a schema file is missing.

## What the gate proves, and what it does not

- Proven by the unit tests (plain Kotlin, no phone): the task rules and ordering, the task repository against a pretend table, the action log in the database against a pretend
  table (saving, order, limit 200, clear, replay link, problems never crash a run), and the move of the old file (ids kept, bad lines skipped, crash and retry, no duplicates, file kept when in doubt).
- Proven by `tools/db-checks`: version and migrations agree, the schema files match the code, no destructive fallback, no main-thread queries, the database is private.
- **Not proven by the gate:** that real Room runs your SQL on a real older database. That needs Android's `MigrationTestHelper` on a phone or emulator, and running it on the owner's
  phone would uninstall the app and wipe its data, so it is not part of `quality.ps1`. Do it on an emulator when the first real migration is written. The tests above use pretend tables,
  so the first build also has to be confirmed on the phone (smoke test #56 to #65).

## Not in backups yet

Tasks, notes and reminders are **not** part of Backup & Restore yet (`.svx` files hold flows, variables, scripts and settings). Adding them is a later step; until then a
reinstall that clears app data also clears the tasks.
