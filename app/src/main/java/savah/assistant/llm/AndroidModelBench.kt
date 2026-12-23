package savah.assistant.llm

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import savah.assistant.speech.AndroidWords

class AndroidModelBench(private val context: Context) : ModelBench {
    override fun models() = ModelStore.list(context.filesDir)

    override fun results() = BenchLog(AndroidWords.folder(context)).items()

    override fun scores() = AccuracyLog(AndroidWords.folder(context)).items().map { it.line() }

    override suspend fun run(model: String, gpu: Boolean): BenchResult {
        val file = ModelStore.file(context.filesDir, model) ?: error("No model called $model.")
        check(lock.tryLock()) { "A model test is still running. If it is stuck, close Savah fully." }
        // Loading a model is native code that cannot be interrupted, so it runs apart and only the waiting is given up.
        // The lock stays taken until it really ends, so a second model is never loaded on top of a stuck one.
        val work = apart.async {
            try {
                LiteRtRunner.measure(model, file.path, context.cacheDir.path, PROMPT, gpu)
            } finally {
                lock.unlock()
            }
        }
        val limit = if (gpu) GPU_WAIT_MS else CPU_WAIT_MS
        val result = withTimeoutOrNull(limit) { work.await() } ?: error(
            "No answer after ${limit / 1000} s" + (if (gpu) ". The graphics chip does not seem to work with this model here" else "") +
                ". Close Savah fully before testing again."
        )
        BenchLog(AndroidWords.folder(context)).add(result)
        return result
    }

    companion object {
        private const val PROMPT = "In about 60 words, explain why a phone battery drains faster in cold weather."
        /** One model in memory at a time, shared with the accuracy exam. */
        val lock = Mutex()
        private val apart = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private const val GPU_WAIT_MS = 60_000L
        private const val CPU_WAIT_MS = 110_000L
    }
}
