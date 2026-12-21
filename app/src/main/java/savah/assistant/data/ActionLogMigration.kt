package savah.assistant.data

import savah.assistant.tools.ActionRecordJson
import java.io.File

/** How the one-time move of the old action_log.jsonl ended. */
sealed class MoveResult {
    /** There is no old file (a new install, or it was already moved). */
    object NothingToMove : MoveResult()
    data class Moved(val moved: Int, val alreadyThere: Int, val unreadable: Int) : MoveResult()
    data class Failed(val reason: String) : MoveResult()
}

/**
 * Roadmap Step 2.1 (decided in Step 1.5): the old text file action_log.jsonl is read ONCE and its entries are moved into the database.
 *
 * Safe by design:
 *  - An entry keeps its old id, so "replay of #N" still points at the right row, and new ids continue above the old ones.
 *  - Rows are inserted with "ignore if the id exists", so a crash half way and a second try never makes duplicates.
 *  - The file is deleted only after every readable entry was found in the database. Any doubt keeps the file.
 *  - A line that cannot be read was already skipped by the old log; it is counted and dropped.
 */
object ActionLogMigration {
    fun moveOnce(file: File, dao: ActionDao): MoveResult {
        if (!file.isFile) return MoveResult.NothingToMove
        return try {
            val records = ArrayList<savah.assistant.tools.ActionRecord>()
            var unreadable = 0
            for (line in file.readLines(Charsets.UTF_8)) {
                if (line.isBlank()) continue
                val r = ActionRecordJson.fromLine(line)
                if (r == null) unreadable++ else records += r
            }
            // The old file never repeats an id, but a damaged one might: the first line with an id wins.
            val unique = records.distinctBy { it.id }.filter { it.id > 0L }.sortedBy { it.id }
            var moved = 0
            var alreadyThere = 0
            for (r in unique) {
                if (dao.insert(ActionRows.toEntity(r, keepId = true)) > 0L) moved++ else alreadyThere++
            }
            val missing = unique.firstOrNull { dao.get(it.id) == null }
            if (missing != null) return MoveResult.Failed("entry #${missing.id} is not in the database after the move")
            dao.trimTo(RoomActionHistory.DEFAULT_MAX_ENTRIES)
            // The side file the old log used while trimming, if a crash left one behind.
            File(file.path + ".tmp").takeIf { it.isFile }?.delete()
            if (!file.delete()) return MoveResult.Failed("the entries were copied but ${file.name} could not be deleted")
            MoveResult.Moved(moved, alreadyThere, unreadable + (records.size - unique.size))
        } catch (e: Exception) {
            MoveResult.Failed("${e.javaClass.simpleName}: ${e.message ?: ""}")
        }
    }
}
