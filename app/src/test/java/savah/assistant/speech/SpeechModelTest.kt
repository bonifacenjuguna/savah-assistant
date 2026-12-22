package savah.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SpeechModelTest {
    @get:Rule val temp = TemporaryFolder()

    private fun zip(vararg names: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> names.forEach { z.putNextEntry(ZipEntry(it)); z.write(ByteArray(10)); z.closeEntry() } }
    }.toByteArray().inputStream()

    private fun good(root: String) = zip("$root/am/final.mdl", "$root/conf/mfcc.conf", "$root/graph/words.txt")

    @Test fun aModelIsInstalledNamedAndRemoved() {
        val dir = temp.root
        assertEquals(SpeechModel.Install.Ok("vosk-small"), SpeechModel.install(good("vosk-small"), dir))
        assertEquals("vosk-small", SpeechModel.name(dir))
        SpeechModel.remove(dir)
        assertNull(SpeechModel.name(dir))
    }

    @Test fun aBadZipKeepsTheOldModel() {
        val dir = temp.root
        SpeechModel.install(good("first"), dir)
        assertTrue(SpeechModel.install(zip("readme.txt"), dir) is SpeechModel.Install.Bad)
        assertTrue(SpeechModel.install(zip("../escape.txt"), dir) is SpeechModel.Install.Bad)
        assertTrue(SpeechModel.install(good("big"), dir, maxBytes = 5) is SpeechModel.Install.Bad)
        assertEquals("first", SpeechModel.name(dir))
    }
}
