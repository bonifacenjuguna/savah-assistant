package savah.assistant.speech

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * The offline speech model lives in the app's private folder. Savah has no internet permission, so the person downloads the
 * model zip and imports it. The zip is untrusted: paths are checked, size is capped, and the old model is replaced only
 * after the new one is complete.
 */
object SpeechModel {
    const val MAX_BYTES = 300L * 1024 * 1024
    const val MAX_ENTRIES = 2_000
    private const val NAME_FILE = "savah-name.txt"
    private val required = listOf("am/final.mdl", "conf/mfcc.conf")

    sealed class Install {
        data class Ok(val name: String) : Install()
        data class Bad(val reason: String) : Install()
    }

    fun folder(filesDir: File) = File(filesDir, "speech/model")

    private fun complete(dir: File) = required.all { File(dir, it).isFile } && File(dir, "graph").isDirectory

    /** The installed model's name, or null. */
    fun name(filesDir: File): String? {
        val dir = folder(filesDir)
        if (!complete(dir)) return null
        return runCatching { File(dir, NAME_FILE).readText().trim() }.getOrNull()?.ifEmpty { null } ?: "speech model"
    }

    fun remove(filesDir: File) { File(filesDir, "speech").deleteRecursively() }

    fun install(input: InputStream, filesDir: File, maxBytes: Long = MAX_BYTES, onProgress: (Long) -> Unit = {}): Install {
        val staging = File(filesDir, "speech/staging")
        val old = File(filesDir, "speech/old")
        staging.deleteRecursively()
        old.deleteRecursively()
        return try {
            if (!staging.mkdirs()) return Install.Bad("Could not make room for the model.")
            val rootPath = staging.canonicalPath + File.separator
            var total = 0L
            var count = 0
            ZipInputStream(input.buffered()).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++count > MAX_ENTRIES) return Install.Bad("That zip has too many files to be a speech model.")
                    val out = File(staging, entry.name)
                    if (!out.canonicalPath.startsWith(rootPath)) return Install.Bad("That zip is not safe (a file points outside its folder).")
                    if (entry.isDirectory) { out.mkdirs(); continue }
                    out.parentFile?.mkdirs()
                    out.outputStream().use { sink ->
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > maxBytes) return Install.Bad("That model is too big for a phone. Use a \"small\" Vosk model.")
                            sink.write(buffer, 0, n)
                            onProgress(total)
                        }
                    }
                }
            }
            val root = staging.walkTopDown().maxDepth(3).firstOrNull { it.isDirectory && complete(it) }
                ?: return Install.Bad("That is not a Vosk model zip (am/final.mdl, conf/mfcc.conf and graph are needed).")
            val name = if (root == staging) "speech model" else root.name
            File(root, NAME_FILE).writeText(name)
            val target = folder(filesDir)
            if (target.exists() && !target.renameTo(old)) return Install.Bad("Could not replace the old model.")
            if (!root.renameTo(target)) {
                old.renameTo(target)
                return Install.Bad("Could not save the model.")
            }
            Install.Ok(name)
        } catch (e: IOException) {
            Install.Bad("Could not read that file: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            staging.deleteRecursively()
            old.deleteRecursively()
        }
    }
}
