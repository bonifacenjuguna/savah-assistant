package savah.assistant.data

import androidx.room.migration.Migration

/**
 * Every schema change needs one entry here: `Migration(oldVersion, newVersion) { db -> db.execSQL("...") }`.
 * Version 1 is the first one, so there is nothing to migrate yet. See docs/DATABASE.md for an example.
 * `tools/db-checks` fails when SavahDatabase.VERSION is N and there is no Migration for every step 1->2, 2->3 ... (N-1)->N.
 */
object Migrations {
    val ALL: Array<Migration> = arrayOf()
}
