package savah.assistant.llm

import java.io.File

/** Saved benchmark results, newest first, one per line. Included in backups. */
class BenchLog(private val dir: File) {
    private val file get() = File(dir, "bench.tsv")

    fun items(): List<BenchResult> = if (file.isFile) decode(file.readText()) else emptyList()

    fun add(r: BenchResult) = save(listOf(r) + items())

    fun clear() { file.delete() }

    fun export(): String = encode(items())

    /** Adds results that are not there yet and returns how many. */
    fun merge(text: String): Int {
        val mine = items()
        val new = decode(text).filter { r -> mine.none { it.at == r.at && it.model == r.model } }
        if (new.isNotEmpty()) save((mine + new).sortedByDescending { it.at })
        return new.size
    }

    private fun save(all: List<BenchResult>) {
        dir.mkdirs()
        file.writeText(encode(all.take(MAX)))
    }

    companion object {
        const val MAX = 50

        fun encode(all: List<BenchResult>): String = all.joinToString("") {
            listOf(it.model, it.loadMs, it.firstTokenMs, it.totalMs, it.pieces, it.ramBeforeMb, it.ramAfterMb, it.backend, it.at)
                .joinToString("\t") + "\n"
        }

        /** Damaged lines are skipped. */
        fun decode(text: String): List<BenchResult> = text.lineSequence().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size != 9) return@mapNotNull null
            runCatching {
                BenchResult(p[0], p[1].toLong(), p[2].toLong(), p[3].toLong(), p[4].toInt(), p[5].toLong(), p[6].toLong(), p[7], p[8].toLong())
            }.getOrNull()
        }.toList()
    }
}
