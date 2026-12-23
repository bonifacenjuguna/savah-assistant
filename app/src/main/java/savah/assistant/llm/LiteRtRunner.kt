package savah.assistant.llm

import android.os.Debug
import android.os.SystemClock
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Loads a .litertlm model on the processor or graphics chip, asks one question, measures it and frees the model. */
object LiteRtRunner {
    private fun ramMb(): Long = Debug.getPss() / 1024

    suspend fun measure(name: String, modelPath: String, cacheDir: String, prompt: String, gpu: Boolean): BenchResult =
        withContext(Dispatchers.Default) {
            val ramBefore = ramMb()
            val loadStart = SystemClock.elapsedRealtime()
            val engine = Engine(EngineConfig(modelPath = modelPath, backend = if (gpu) Backend.GPU() else Backend.CPU(), cacheDir = cacheDir))
            engine.use {
                it.initialize()
                val loadMs = SystemClock.elapsedRealtime() - loadStart
                var first = 0L
                var pieces = 0
                val start = SystemClock.elapsedRealtime()
                it.createConversation().use { chat ->
                    // The callback form on purpose: the Flow form of 0.16.1 crashes with NoSuchMethodError when the answer ends.
                    suspendCancellableCoroutine { waiting ->
                        chat.sendMessageAsync(prompt, object : MessageCallback {
                            override fun onMessage(message: Message) {
                                if (pieces == 0) first = SystemClock.elapsedRealtime() - start
                                pieces++
                            }

                            override fun onDone() {
                                waiting.resume(Unit)
                            }

                            override fun onError(throwable: Throwable) {
                                waiting.resumeWithException(throwable)
                            }
                        })
                    }
                }
                val total = SystemClock.elapsedRealtime() - start
                BenchResult(name, loadMs, first, total, pieces, ramBefore, ramMb(), if (gpu) "GPU" else "CPU", System.currentTimeMillis())
            }
        }
}
