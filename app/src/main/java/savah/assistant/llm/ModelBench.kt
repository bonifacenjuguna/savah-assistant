package savah.assistant.llm

/** What the tools need from the benchmark, so they can be tested without Android. */
interface ModelBench {
    fun models(): List<String>
    fun results(): List<BenchResult>
    /** Accuracy exam scores, one line each. */
    fun scores(): List<String> = emptyList()
    /** Loads the model, asks the test question, saves and returns the result. */
    suspend fun run(model: String, gpu: Boolean): BenchResult

    object Unavailable : ModelBench {
        override fun models() = emptyList<String>()
        override fun results() = emptyList<BenchResult>()
        override suspend fun run(model: String, gpu: Boolean): BenchResult = error("Models are not available here.")
    }
}
