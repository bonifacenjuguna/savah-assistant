package savah.assistant.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class ModelStoreTest {
    private fun dir() = Files.createTempDirectory("llm").toFile()
    private fun bytes(n: Int) = ByteArrayInputStream(ByteArray(n) { 1 })

    @Test fun onlyModelFilesAreAccepted() {
        assertNull(ModelStore.safeName("photo.jpg"))
        assertEquals("my_model.litertlm", ModelStore.safeName("../x/my model.litertlm"))
    }

    @Test fun importListsAndRemoves() {
        val d = dir()
        assertNull(ModelStore.install(bytes(10), "a.litertlm", d))
        assertEquals(listOf("a.litertlm"), ModelStore.list(d))
        ModelStore.remove(d, "a.litertlm")
        assertEquals(emptyList<String>(), ModelStore.list(d))
    }

    @Test fun tooBigLeavesNothingBehind() {
        val d = dir()
        assertNotNull(ModelStore.install(bytes(100), "a.litertlm", d, maxBytes = 50))
        assertEquals(0, ModelStore.folder(d).listFiles()!!.size)
    }

    @Test fun catalogKnowsTheThreeFiles() {
        val files = listOf("mobile-actions_q8_ekv1024.litertlm", "Gemma3-1B-IT_q4.litertlm", "gemma-4-E2B-it.litertlm")
        files.forEachIndexed { i, f -> assertEquals(listOf(i), ModelCatalog.all.indices.filter { ModelCatalog.all[it].matches(f) }) }
    }

    @Test fun fastestIgnoresShortAnswers() {
        val slow = BenchResult("slow", 1, 0, 4000, 21, 0, 0)
        val short = BenchResult("short", 1, 0, 100, 5, 0, 0)
        assertEquals("slow", ModelCatalog.fastest(listOf(short, slow))?.model)
    }

    @Test fun resultsAreSavedAndMergedOnce() {
        val log = BenchLog(dir())
        val r = BenchResult("m", 1, 2, 3, 4, 5, 6, "GPU", 7)
        log.add(r)
        assertEquals(0, log.merge(log.export()))
        assertEquals(listOf(r), log.items())
        assertEquals(emptyList<BenchResult>(), BenchLog.decode("broken line"))
    }
}
