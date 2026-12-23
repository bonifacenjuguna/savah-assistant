package savah.assistant.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.vosk.Model
import org.vosk.Recognizer
import savah.assistant.core.AppLog
import kotlin.coroutines.coroutineContext

/** What a screen shows while the microphone is open. Never written to a log. */
data class Listening(
    val active: Boolean = false, val partial: String = "", val level: Float = 0f, val paused: Boolean = false,
    val manual: Boolean = false, val showWords: Boolean = true
)

/** Vosk on the phone's own microphone. One listener at a time; the microphone is released as soon as the words are in. */
class AndroidSpeech private constructor(private val context: Context) : Speech {
    val live = MutableStateFlow(Listening())

    @Volatile private var model: Model? = null
    @Volatile private var stopRequested = false
    private val lock = Any()
    private var busy = false

    @Volatile private var cancelRequested = false
    @Volatile private var paused = false
    /** Why the last recording may have gone badly, or null. */
    @Volatile var hint: String? = null
        private set

    /** Ends the recording and keeps the words. */
    fun stop() { stopRequested = true }
    fun cancel() { cancelRequested = true; stopRequested = true }
    fun togglePause() { paused = !paused }

    private fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun status() = SpeechStatus(SpeechModel.name(context.filesDir), allowed(), live.value.active)

    private fun claim(): Boolean = synchronized(lock) { if (busy) false else { busy = true; true } }
    private fun release() = synchronized(lock) { busy = false }

    /** Blocking work, so it runs off the main thread. */
    suspend fun install(uri: Uri, onProgress: (Long) -> Unit): SpeechModel.Install = withContext(Dispatchers.IO) {
        if (!claim()) return@withContext SpeechModel.Install.Bad("Stop listening first.")
        try {
            model?.close()
            model = null
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext SpeechModel.Install.Bad("Could not open that file.")
            input.use { SpeechModel.install(it, context.filesDir, onProgress = onProgress) }
        } catch (e: SecurityException) {
            SpeechModel.Install.Bad("Savah is not allowed to read that file.")
        } catch (e: java.io.IOException) {
            SpeechModel.Install.Bad("Could not open that file.")
        } finally {
            release()
        }
    }

    fun removeModel(): Boolean {
        if (!claim()) return false
        try {
            model?.close()
            model = null
            SpeechModel.remove(context.filesDir)
            return true
        } finally {
            release()
        }
    }

    @SuppressLint("MissingPermission")   // checked by allowed() first
    override suspend fun listen(maxSeconds: Int): ListenOutcome = listen(ListenOptions(maxSeconds))

    @SuppressLint("MissingPermission")
    override suspend fun listen(options: ListenOptions): ListenOutcome = withContext(Dispatchers.IO) {
        if (!allowed()) return@withContext ListenOutcome.Failed("The microphone is not allowed yet. Open Menu > Voice > Voice.")
        if (SpeechModel.name(context.filesDir) == null) return@withContext ListenOutcome.Failed("No speech model yet. Open Menu > Voice > Voice and import one.")
        if (!claim()) return@withContext ListenOutcome.Failed("Savah is already listening.")
        stopRequested = false
        cancelRequested = false
        paused = false
        hint = null
        try {
            live.value = Listening(active = true, partial = "Getting ready...")
            // Never record Savah's own voice: stop it, and give the sound a moment to die.
            val speaker = AndroidSpeaker.get(context)
            speaker.stop()
            if (speaker.stoppedJustNow()) kotlinx.coroutines.delay(AndroidSpeaker.SETTLE_MS)
            val loaded = model ?: Model(SpeechModel.folder(context.filesDir).absolutePath).also { model = it }
            val size = maxOf(AudioRecord.getMinBufferSize(SpeechSession.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), SpeechSession.RATE)
            val record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SpeechSession.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return@withContext ListenOutcome.Failed("The microphone could not be opened. Another app may be using it.")
            }
            val source = object : AudioSource {
                override fun start() = record.startRecording()
                override fun read(buffer: ShortArray) = record.read(buffer, 0, buffer.size)
                override fun close() { runCatching { record.stop() }; record.release() }
            }
            // Live autocorrect while the words appear; the full correction runs when the sentence ends.
            val store = LearnStore(AndroidWords.folder(context))
            val settings = store.options()
            val learned = store.state().phrases.take(100).map { it.text }
            val entries = WordBook(AndroidWords.folder(context)).entries()
            source.use { plain ->
                val mic = BoostedSource(plain, settings.boost)
                VoskRecognizer(Recognizer(loaded, SpeechSession.RATE.toFloat()).apply { setWords(true); if (settings.secondGuess) setMaxAlternatives(4) }).use { recognizer ->
                    live.value = Listening(active = true)
                    savah.assistant.core.Haptics.play(context, savah.assistant.core.Haptic.TICK)   // "speak now"
                    val job = coroutineContext
                    val brain = savah.assistant.brain.RuleBrain()
                    val session = SpeechSession(endSilenceMs = settings.pauseMs.toLong(), manual = options.manual) { guesses ->
                        Guesses.pick(guesses, { g -> brain.think(SpokenText.tidy(g)).steps.isNotEmpty() }, learned)
                    }
                    val longest = if (options.manual) MANUAL_MS else options.seconds * 1000L
                    val outcome = session.run(mic, recognizer, longest, { job.isActive && !stopRequested }, { partial, level ->
                        live.value = Listening(true, Corrector.personal(partial, entries).text, level, paused, options.manual, settings.showWords)
                    }, { paused })
                    hint = mic.hint()
                    coroutineContext.ensureActive()
                    if (cancelRequested) ListenOutcome.Failed("Cancelled.") else outcome
                }
            }
        } catch (e: CancellationException) {
            throw e   // it is also an IllegalStateException, so it must be caught first
        } catch (e: java.io.IOException) {
            AppLog.w("Speech", "The model would not load: ${e.javaClass.simpleName}")
            ListenOutcome.Failed("The speech model would not load. Import it again.")
        } catch (e: UnsatisfiedLinkError) {
            AppLog.w("Speech", "Vosk has no library for this phone: ${e.message ?: ""}")
            ListenOutcome.Failed("The speech engine does not run on this phone.")
        } catch (e: IllegalStateException) {
            ListenOutcome.Failed("The microphone could not be used. Try again.")
        } finally {
            live.value = Listening()
            release()
        }
    }

    private class VoskRecognizer(private val r: Recognizer) : RecognizerPort {
        override fun accept(buffer: ShortArray, count: Int): Boolean = r.acceptWaveForm(buffer, count)
        override fun result(): String = r.result
        override fun partial(): String = r.partialResult
        override fun finish(): String = r.finalResult
        override fun close() = r.close()
    }

    companion object {
        private const val MANUAL_MS = 90_000L
        @SuppressLint("StaticFieldLeak")   // holds the application context only
        @Volatile private var instance: AndroidSpeech? = null

        fun get(context: Context): AndroidSpeech = instance ?: synchronized(this) {
            instance ?: AndroidSpeech(context.applicationContext).also { instance = it }
        }
    }
}
