package savah.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import savah.assistant.tools.ActionRecord
import savah.assistant.tools.ActionRecordJson
import java.io.File

/**
 * Step 2.1: the one-time move of the old action_log.jsonl into the database. The old file's own lines are produced by the real
 * writer (ActionRecordJson), so this also proves that what Step 1.5 wrote can still be read.
 */
class ActionLogMigrationTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dao = FakeActionDao()

    private fun oldFile(vararg lines: String): File = File(tmp.root, "action_log.jsonl").also { it.writeText(lines.joinToString("") { l -> l + "\n" }) }
    private fun line(r: ActionRecord) = ActionRecordJson.toLine(r)

    @Test fun noFileMeansNothingToMove() {
        assertEquals(MoveResult.NothingToMove, ActionLogMigration.moveOnce(File(tmp.root, "action_log.jsonl"), dao))
        assertEquals(0, dao.rows.size)
    }

    @Test fun everyEntryIsMovedWithItsOldIdAndTheFileIsRemoved() {
        val f = oldFile(line(sampleRecord(1)), line(sampleRecord(2, replayOf = 1)), line(sampleRecord(5, outcome = savah.assistant.tools.Outcome.FAILED)))
        val r = ActionLogMigration.moveOnce(f, dao) as MoveResult.Moved
        assertEquals(3, r.moved)
        assertEquals(0, r.alreadyThere)
        assertEquals(0, r.unreadable)
        assertEquals(setOf(1L, 2L, 5L), dao.rows.keys)
        assertEquals(1L, dao.rows[2L]?.replayOf)          // "replay of #1" still points at #1
        assertFalse(f.exists())
    }

    @Test fun movedEntriesAreIdenticalToTheOnesThatWereSaved() {
        val original = sampleRecord(3, tool = "open_app", replayOf = 2)
        ActionLogMigration.moveOnce(oldFile(line(original)), dao)
        assertEquals(original, ActionRows.toRecord(dao.rows.getValue(3L)))
    }

    @Test fun newIdsContinueAboveTheMovedOnes() {
        ActionLogMigration.moveOnce(oldFile(line(sampleRecord(1)), line(sampleRecord(41))), dao)
        val newId = dao.insert(ActionRows.toEntity(sampleRecord(0), keepId = false))
        assertEquals(42L, newId)
    }

    @Test fun unreadableLinesAreSkippedAndCounted() {
        val f = oldFile(line(sampleRecord(1)), "{this is not json", "", line(sampleRecord(2)), "half a line {\"id\":3,\"tool\":\"ec")
        val r = ActionLogMigration.moveOnce(f, dao) as MoveResult.Moved
        assertEquals(2, r.moved)
        assertEquals(2, r.unreadable)
        assertFalse(f.exists())
    }

    @Test fun aSecondRunDoesNothingBecauseTheFileIsGone() {
        val f = oldFile(line(sampleRecord(1)))
        ActionLogMigration.moveOnce(f, dao)
        assertEquals(MoveResult.NothingToMove, ActionLogMigration.moveOnce(f, dao))
        assertEquals(1, dao.rows.size)
    }

    @Test fun aCrashHalfWayThenASecondTryMakesNoDuplicates() {
        // The first try copied entry 1 and died before deleting the file. The file is still there on the next start.
        dao.insert(ActionRows.toEntity(sampleRecord(1), keepId = true))
        val f = oldFile(line(sampleRecord(1)), line(sampleRecord(2)))
        val r = ActionLogMigration.moveOnce(f, dao) as MoveResult.Moved
        assertEquals(1, r.moved)
        assertEquals(1, r.alreadyThere)
        assertEquals(setOf(1L, 2L), dao.rows.keys)
        assertFalse(f.exists())
    }

    @Test fun anEntryAlreadyInTheDatabaseIsNeverOverwritten() {
        dao.insert(ActionRows.toEntity(sampleRecord(1).copy(message = "newer text"), keepId = true))
        ActionLogMigration.moveOnce(oldFile(line(sampleRecord(1))), dao)
        assertEquals("newer text", dao.rows.getValue(1L).message)
    }

    @Test fun aRepeatedIdInADamagedFileIsMovedOnce() {
        val r = ActionLogMigration.moveOnce(oldFile(line(sampleRecord(4)), line(sampleRecord(4).copy(message = "again"))), dao) as MoveResult.Moved
        assertEquals(1, r.moved)
        assertEquals(1, dao.rows.size)
    }

    @Test fun theFileIsKeptWhenAnEntryCannotBeConfirmedInTheDatabase() {
        dao.hidden += 2L
        val f = oldFile(line(sampleRecord(1)), line(sampleRecord(2)))
        val r = ActionLogMigration.moveOnce(f, dao)
        assertTrue(r.toString(), r is MoveResult.Failed)
        assertTrue(f.exists())
    }

    @Test fun aDatabaseErrorKeepsTheFileAndReportsIt() {
        dao.failInsert = IllegalStateException("disk full")
        val f = oldFile(line(sampleRecord(1)))
        val r = ActionLogMigration.moveOnce(f, dao) as MoveResult.Failed
        assertTrue(r.reason.contains("disk full"))
        assertTrue(f.exists())
    }

    @Test fun onlyTheNewestTwoHundredAreKept() {
        val f = oldFile(*(1L..230L).map { line(sampleRecord(it)) }.toTypedArray())
        ActionLogMigration.moveOnce(f, dao)
        assertEquals(RoomActionHistory.DEFAULT_MAX_ENTRIES, dao.rows.size)
        assertEquals(230L, dao.rows.keys.max())
        assertEquals(31L, dao.rows.keys.min())
    }

    @Test fun aLeftoverSideFileOfTheOldLogIsRemovedToo() {
        val f = oldFile(line(sampleRecord(1)))
        val side = File(f.path + ".tmp").also { it.writeText("old") }
        ActionLogMigration.moveOnce(f, dao)
        assertFalse(side.exists())
    }

    @Test fun anEmptyOldFileIsRemovedAndNothingIsAdded() {
        val f = oldFile()
        val r = ActionLogMigration.moveOnce(f, dao) as MoveResult.Moved
        assertEquals(0, r.moved)
        assertFalse(f.exists())
    }
}
