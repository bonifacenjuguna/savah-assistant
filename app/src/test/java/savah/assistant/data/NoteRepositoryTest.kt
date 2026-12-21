package savah.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 2.2: note rules, finding notes, and the note repository. */
class NoteRepositoryTest {
    private val dao = FakeNoteDao()
    private val problems = mutableListOf<String>()
    private var now = 1_000L
    private val repo = NoteRepository(dao, clock = { now += 10; now }, onProblem = { problems += it })

    private fun note(id: Long, title: String, body: String = "") = NoteEntity(id = id, title = title, body = body, createdAt = id, updatedAt = id)

    // ---- rules ----
    @Test fun aNoteTitleIsTrimmedAndSpacesCollapse() {
        assertEquals(NoteRules.Clean.Ok("Shopping list", "milk"), NoteRules.clean("  Shopping \n  list ", " milk "))
    }

    @Test fun anEmptyNoteTitleIsRefused() {
        assertTrue(NoteRules.clean("  ") is NoteRules.Clean.Bad)
    }

    @Test fun theNoteLimitsAreExact() {
        assertTrue(NoteRules.clean("a".repeat(200), "b".repeat(5000)) is NoteRules.Clean.Ok)
        assertTrue(NoteRules.clean("a".repeat(201)) is NoteRules.Clean.Bad)
        assertTrue(NoteRules.clean("a", "b".repeat(5001)) is NoteRules.Clean.Bad)
    }

    // ---- search ----
    @Test fun aWordInTheTextFindsTheNote() {
        val hits = NoteSearch.search(listOf(note(1, "Shopping", "milk and eggs"), note(2, "Ideas", "paint the door")), "eggs", 5)
        assertEquals(listOf(1L), hits.map { it.id })
    }

    @Test fun capitalsDoNotMatter() {
        assertEquals(listOf(1L), NoteSearch.search(listOf(note(1, "MILK Run")), "milk rUN", 5).map { it.id })
    }

    @Test fun accentsDoNotMatterInEitherDirection() {
        val notes = listOf(note(1, "Caf\u00e9 plans"), note(2, "Cafe menu"))
        assertEquals(setOf(1L, 2L), NoteSearch.search(notes, "cafe", 5).map { it.id }.toSet())
        assertEquals(setOf(1L, 2L), NoteSearch.search(notes, "caf\u00e9", 5).map { it.id }.toSet())
    }

    @Test fun everyWordOfTheQueryMustBeThere() {
        val notes = listOf(note(1, "Shopping", "milk eggs"), note(2, "Shopping", "milk"))
        assertEquals(listOf(1L), NoteSearch.search(notes, "milk eggs", 5).map { it.id })
    }

    @Test fun theWordsCanBeSplitBetweenTitleAndText() {
        assertEquals(listOf(1L), NoteSearch.search(listOf(note(1, "Trip", "pack the tent")), "trip tent", 5).map { it.id })
    }

    @Test fun aTitleMatchComesFirstThenTheNewest() {
        val notes = listOf(note(1, "Dentist", "milk"), note(2, "Milk", ""), note(3, "Other", "milk"))
        assertEquals(listOf(2L, 3L, 1L), NoteSearch.search(notes, "milk", 5).map { it.id })
    }

    @Test fun theLimitIsHonoured() {
        val notes = (1L..10L).map { note(it, "Milk $it") }
        assertEquals(3, NoteSearch.search(notes, "milk", 3).size)
        assertTrue(NoteSearch.search(notes, "milk", 0).isEmpty())
    }

    @Test fun anEmptyQueryFindsNothing() {
        assertTrue(NoteSearch.search(listOf(note(1, "Milk")), "   ", 5).isEmpty())
    }

    @Test fun noMatchGivesAnEmptyList() {
        assertTrue(NoteSearch.search(listOf(note(1, "Milk")), "zebra", 5).isEmpty())
    }

    @Test fun aRepeatedWordCountsOnceAndTheWordCountIsCapped() {
        assertEquals(listOf("milk"), NoteSearch.words("milk MILK milk"))
        assertEquals(NoteSearch.MAX_WORDS, NoteSearch.words((1..20).joinToString(" ") { "w$it" }).size)
    }

    @Test fun theResultLineShowsNumberTitleAndAShortText() {
        assertEquals("#4 Shopping: milk eggs", NoteSearch.line(note(4, "Shopping", "milk\n  eggs")))
        assertEquals("#5 Empty", NoteSearch.line(note(5, "Empty")))
        val long = NoteSearch.line(note(6, "T", "x".repeat(200)))
        assertTrue(long, long.endsWith("...") && long.length < 100)
    }

    // ---- repository ----
    @Test fun aNoteIsSavedWithItsTimes() {
        val r = repo.add("  Idea ", "text") as NoteAddResult.Added
        assertEquals("Idea", r.note.title)
        assertTrue(r.note.id > 0)
        assertEquals(r.note.createdAt, r.note.updatedAt)
        assertEquals("text", repo.get(r.note.id)?.body)
    }

    @Test fun anEmptyTitleSavesNothing() {
        assertTrue(repo.add(" ") is NoteAddResult.Invalid)
        assertEquals(0, repo.count())
    }

    @Test fun listIsNewestFirstAndDeleteRemovesOnlyThatNote() {
        val a = (repo.add("a") as NoteAddResult.Added).note
        repo.add("b")
        assertEquals(listOf("b", "a"), repo.list().map { it.title })
        assertTrue(repo.delete(a.id))
        assertEquals(listOf("b"), repo.list().map { it.title })
        assertFalse(repo.delete(999L))
    }

    @Test fun searchGoesThroughTheSavedNotes() {
        repo.add("Shopping", "milk"); repo.add("Ideas", "door")
        assertEquals(listOf("Shopping"), repo.search("milk").map { it.title })
    }

    @Test fun aDatabaseProblemNeverThrowsOutOfTheRepository() {
        repo.add("x")
        dao.failWith = IllegalStateException("locked")
        assertTrue(repo.add("y") is NoteAddResult.Failed)
        assertTrue(repo.list().isEmpty())
        assertTrue(repo.search("x").isEmpty())
        assertNull(repo.get(1L))
        assertFalse(repo.delete(1L))
        assertEquals(0, repo.count())
        assertTrue(problems.isNotEmpty())
    }
}
