package savah.assistant.llm

/** The models being compared. The files are too big to ship, so the person downloads them and imports each one. */
object ModelCatalog {
    class Entry(val title: String, val about: String, private val words: List<String>) {
        fun matches(file: String) = words.all { file.lowercase().replace("-", "").replace("_", "").contains(it) }
    }

    val all = listOf(
        Entry("FunctionGemma 270M", "About 290 MB. Made for calling tools, not chat.", listOf("mobileactions")),
        Entry("Gemma 3 1B", "About 560 MB. Small chat model.", listOf("gemma3", "1b")),
        Entry("Gemma 4 E2B", "About 2.6 GB. The strongest of the three.", listOf("gemma4", "e2b")),
    )

    /** The quickest model, judged on each model's newest test per chip. Very short answers do not count. */
    fun fastest(newestFirst: List<BenchResult>): BenchResult? =
        newestFirst.distinctBy { it.model to it.backend }.filter { !it.short }.maxByOrNull { it.perSecond }
}
