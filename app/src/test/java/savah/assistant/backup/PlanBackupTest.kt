package savah.assistant.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import savah.assistant.data.NoteEntity
import savah.assistant.data.TaskEntity

class PlanBackupTest {
    @Test fun whatGoesInComesOut() {
        val json = PlanBackup.encode(PlanBackup.Data(
            listOf(TaskEntity(title = "Buy milk", createdAt = 1, updatedAt = 2)),
            listOf(NoteEntity(title = "Shopping", body = "eggs", createdAt = 3, updatedAt = 4)), emptyList()))
        val d = PlanBackup.decode(json)
        assertEquals("Buy milk", d.tasks[0].title)
        assertNull(d.tasks[0].dueAt)
        assertEquals("eggs", d.notes[0].body)
        assertEquals(2, d.size)
    }

    @Test fun theDictionaryTravelsWithTheBackup() {
        val entry = savah.assistant.speech.WordBook.Entry("jon", "John")
        val json = PlanBackup.encode(PlanBackup.Data(emptyList(), emptyList(), emptyList(), listOf(entry)))
        assertEquals(listOf(entry), PlanBackup.decode(json).words)
    }
}
