package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.data.NoteRepository
import savah.assistant.data.ReminderDao
import savah.assistant.data.ReminderEntity
import savah.assistant.data.TaskRepository
import java.time.ZoneId
import java.time.ZoneOffset

class SetReminderToolTest {
    private val rows = mutableListOf<ReminderEntity>()
    private val alarms = mutableListOf<Long>()

    private val data = object : DataAccess {
        override val tasks: TaskRepository get() = error("unused")
        override val notes: NoteRepository get() = error("unused")
        override val zone: ZoneId = ZoneOffset.UTC
        override fun nowMs() = 0L
        override fun schedule(id: Long, atMs: Long): Boolean = alarms.add(atMs)
        override val reminders = object : ReminderDao {
            override fun insert(reminder: ReminderEntity): Long { rows.add(reminder); return rows.size.toLong() }
            override fun all() = rows
            override fun get(id: Long): ReminderEntity? = null
            override fun delete(id: Long) = 0
            override fun claim(id: Long) = 0
            override fun count() = rows.size
        }
    }

    private fun run(title: String, at: String) =
        runBlocking { SetReminderTool(data).execute(mapOf("title" to title, "at" to at)) }

    @Test fun savesAndSetsTheAlarm() {
        assertTrue(run("Tea", "1970-01-01 00:01") is ToolResult.Success)
        assertEquals(listOf(60_000L), alarms)
        assertEquals("Tea", rows.single().title)
    }

    @Test fun refusesBadInputAndSavesNothing() {
        listOf("1970-01-02", "none", "tomorrow", "1969-12-31 10:00").forEach {
            assertTrue(run("Tea", it) is ToolResult.Failure)
        }
        assertTrue(run(" ", "1970-01-01 00:01") is ToolResult.Failure)
        assertTrue(rows.isEmpty() && alarms.isEmpty())
    }
}
