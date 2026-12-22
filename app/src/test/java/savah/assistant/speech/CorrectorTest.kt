package savah.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CorrectorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val english = listOf("open", "crime", "call", "mom", "my", "the", "remind", "me", "to", "buy", "milk", "calendar")
    private fun words(apps: List<String> = listOf("Chrome", "WhatsApp", "Calculator")) =
        Words(tmp.root, { english.asSequence() }, { apps })

    @Test fun accentSwapsSoundAlike() {
        assertEquals(Sounds.key("remind"), Sounds.key("lemind"))
        assertEquals(Sounds.key("chrome"), Sounds.key("crome"))
    }

    @Test fun yourDictionaryAppliesOnceAndNotInsideWords() {
        val entries = listOf(WordBook.Entry("mum", "mom"), WordBook.Entry("mom", "Mama Njeri"))
        assertEquals("call mom minimum", Corrector.personal("call mum minimum", entries).text)
    }

    @Test fun aMisheardCommandAndAppAreFixed() {
        val c = words().correct("opun crome")
        assertEquals("open chrome", c.text)
        assertEquals(2, c.fixes.size)
    }

    @Test fun aRealWordIsNeverChangedOnlySuggested() {
        val c = words().correct("open crime")
        assertEquals("open crime", c.text)
        assertTrue(c.suggestions.any { it.to == "chrome" })
    }

    @Test fun ordinarySentencesStay() {
        assertEquals("remind me to buy milk", words().correct("remind me to buy milk").text)
    }

    @Test fun theBookRefusesDangerousEntriesAndReplacesOldOnes() {
        val book = WordBook(tmp.root)
        assertNotNull(book.add("to", "two"))
        assertNull(book.add("Jon!", "John"))
        assertNull(book.add("jon", "Joan"))
        assertEquals(listOf(WordBook.Entry("jon", "Joan")), book.entries())
        assertTrue(book.remove("JON"))
    }

    @Test fun teachingFindsWhatWasMisheard() {
        assertEquals(listOf(WordBook.Entry("crome", "chrome")), Corrector.teach("open chrome", "open crome"))
    }

    @Test fun importedListsAndWordGames() {
        val w = words()
        assertEquals(2, w.importWords("2\nhabari/XY\nmambo\n".byteInputStream()))
        assertTrue(w.lexicon.contains("Habari"))
        assertEquals(listOf("milk"), w.lexicon.match("m?lk"))
        assertTrue("call" in w.lexicon.from("llca"))
    }
}
