package savah.assistant.llm

import java.io.File
import java.io.IOException
import java.io.InputStream

/** Local model files, in the app's private folder. Too big for backups. Plain Kotlin, so it is unit tested. */
object ModelStore {
    const val MAX_BYTES = 6L * 1024 * 1024 * 1024
    private const val SPARE = 200L * 1024 * 1024
    private const val END = ".litertlm"

    fun folder(filesDir: File) = File(filesDir, "llm")

    fun list(filesDir: File): List<String> =
        folder(filesDir).listFiles { f -> f.isFile && f.name.endsWith(END) }?.map { it.name }?.sorted().orEmpty()

    fun file(filesDir: File, name: String): File? = if (name in list(filesDir)) File(folder(filesDir), name) else null

    /** A safe file name, or null when this is not a .litertlm file. */
    fun safeName(raw: String): String? {
        val name = raw.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^A-Za-z0-9._-]"), "_")
        return name.takeIf { it.lowercase().endsWith(END) && it.length > END.length }?.let { it.dropLast(END.length).take(60) + END }
    }

    fun remove(filesDir: File, name: String) { file(filesDir, name)?.delete() }

    /** Null when the model was saved, else the reason. The old file is kept until the new one is complete. */
    fun install(input: InputStream, rawName: String, filesDir: File, maxBytes: Long = MAX_BYTES, onProgress: (Long) -> Unit = {}): String? {
        val name = safeName(rawName) ?: return "Pick a file that ends in .litertlm."
        val dir = folder(filesDir)
        if (!dir.isDirectory && !dir.mkdirs()) return "Could not make room for the model."
        val part = File(dir, "import.part")
        return try {
            var total = 0L
            var shown = 0L
            part.outputStream().use { out ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) return "That file is too big for a phone."
                    if (dir.usableSpace < SPARE) return "The phone is almost out of space."
                    out.write(buffer, 0, n)
                    if (total - shown >= 25L * 1024 * 1024) { shown = total; onProgress(total) }
                }
            }
            if (total == 0L) "That file is empty."
            else if (part.renameTo(File(dir, name))) null else "Could not save the model."
        } catch (e: IOException) {
            "Could not copy that file: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            part.delete()
        }
    }
}
