package savah.assistant.llm

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import savah.assistant.speech.AndroidWords

class AndroidModelBench(private val context: Context) : ModelBench {
    override fun models() = ModelStore.list(context.filesDir)

    override fun results() = BenchLog(AndroidWords.folder(context)).items()

    override suspend fun run(model: String, gpu: Boolean): BenchResult {
        val file = ModelStore.file(context.filesDir, model) ?: error("No model called $model.")
        check(lock.tryLock()) { "A model test is already running." }
        try {
            val result = LiteRtRunner.measure(model, file.path, context.cacheDir.path, PROMPT, gpu)
            BenchLog(AndroidWords.folder(context)).add(result)
            return result
        } finally {
            lock.unlock()
        }
    }

    private companion object {
        const val PROMPT = "In about 60 words, explain why a phone battery drains faster in cold weather."
        val lock = Mutex()
    }
}
