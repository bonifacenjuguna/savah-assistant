package savah.assistant.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import savah.assistant.core.AppLog
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Step 5.4: the phone's own text to speech, offline voices only. One sentence at a time. It never speaks while the
 * microphone is open, and the words are never written to a log.
 */
class AndroidSpeaker private constructor(private val context: Context) : SpeechOutput {
    val speaking = MutableStateFlow(false)
    val store = TalkStore(AndroidWords.folder(context))

    private val turn = Mutex()
    private val starting = Mutex()
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var lastStop = 0L
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<SayResult>>()
    private val ids = AtomicInteger()
    private val audio get() = context.getSystemService(AudioManager::class.java)

    private val speechSound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    private fun finish(id: String?, result: SayResult) { waiting.remove(id ?: return)?.complete(result) }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}
        override fun onDone(utteranceId: String?) = finish(utteranceId, SayResult.Spoken)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finish(utteranceId, SayResult.Failed("The voice engine could not say that."))
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId, SayResult.Interrupted)
    }

    /** Null when the phone has no working voice engine. Tried again next time. */
    private suspend fun engine(): TextToSpeech? = starting.withLock {
        tts?.let { return@withLock it }
        val ready = CompletableDeferred<Int>()
        val made = withContext(Dispatchers.Main) { TextToSpeech(context) { ready.complete(it) } }
        if (withTimeoutOrNull(START_MS) { ready.await() } != TextToSpeech.SUCCESS) {
            made.shutdown()
            AppLog.w("Speaker", "No voice engine answered")
            return@withLock null
        }
        made.setOnUtteranceProgressListener(listener)
        made.setAudioAttributes(speechSound)
        tts = made
        made
    }

    /** English voices that need no internet and are installed. */
    private fun offline(engine: TextToSpeech): List<Voice> = runCatching {
        engine.voices.orEmpty().filter {
            !it.isNetworkConnectionRequired && it.locale.language == "en" && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
        }.sortedWith(compareByDescending<Voice> { it.locale.country == Locale.getDefault().country }.thenByDescending { it.quality }.thenBy { it.name })
    }.getOrDefault(emptyList())

    private fun choose(engine: TextToSpeech, wanted: String): Voice? = offline(engine).let { all -> all.firstOrNull { it.name == wanted } ?: all.firstOrNull() }

    suspend fun voices(): List<String> = withContext(Dispatchers.Default) { engine()?.let { e -> offline(e).map { it.name } }.orEmpty() }

    private fun headphones(): Boolean = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
    }

    override suspend fun status(): OutputStatus = withContext(Dispatchers.Default) {
        val e = engine() ?: return@withContext OutputStatus(false, null, null, "No voice engine. Install or switch on text-to-speech in Android settings.")
        val s = store.settings()
        val voice = choose(e, s.voice)
        OutputStatus(voice != null, e.defaultEngine, voice?.name,
            if (voice == null) "No offline English voice. Install voice data in Android's text-to-speech settings."
            else s.blocked(java.time.LocalTime.now().hour, headphones()))
    }

    override suspend fun say(text: String): SayResult = turn.withLock {
        val words = text.trim().take(MAX_CHARS)
        if (words.isEmpty()) return@withLock SayResult.Spoken
        val s = withContext(Dispatchers.IO) { store.settings() }
        s.blocked(java.time.LocalTime.now().hour, headphones())?.let { return@withLock SayResult.Skipped(it) }
        if (AndroidSpeech.get(context).live.value.active) return@withLock SayResult.Skipped("The microphone is open.")
        val e = engine() ?: return@withLock SayResult.Failed("No voice engine on this phone.")
        val voice = choose(e, s.voice) ?: return@withLock SayResult.Failed("No offline English voice is installed.")
        // Starting the engine takes time: the microphone may have been opened meanwhile.
        if (AndroidSpeech.get(context).live.value.active) return@withLock SayResult.Skipped("The microphone is open.")
        e.setVoice(voice)
        e.setSpeechRate(s.rate.toFloat())
        e.setPitch(s.pitch.toFloat())

        val id = "savah-${ids.incrementAndGet()}"
        val done = CompletableDeferred<SayResult>()
        waiting[id] = done
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(speechSound).build()
        try {
            audio.requestAudioFocus(focus)   // music gets quieter while Savah talks
            speaking.value = true
            if (e.speak(words, TextToSpeech.QUEUE_FLUSH, Bundle(), id) != TextToSpeech.SUCCESS) {
                release()
                return@withLock SayResult.Failed("The voice engine refused. Try again.")
            }
            // Never wait for ever: a slow voice says about 8 letters a second.
            withTimeoutOrNull(5_000 + (words.length * 125 / s.rate).toLong()) { done.await() }
                ?: SayResult.Failed("The voice engine did not finish.").also { e.stop() }
        } finally {
            waiting.remove(id)
            if (!done.isCompleted) e.stop()
            speaking.value = false
            audio.abandonAudioFocusRequest(focus)
        }
    }

    /** A broken engine is thrown away so the next sentence starts a fresh one. */
    private fun release() { runCatching { tts?.shutdown() }; tts = null }

    override fun stop() {
        if (speaking.value) lastStop = System.currentTimeMillis()
        runCatching { tts?.stop() }
        waiting.keys.toList().forEach { finish(it, SayResult.Interrupted) }
    }

    /** True just after speech was cut off, while its sound may still be in the room. */
    fun stoppedJustNow() = System.currentTimeMillis() - lastStop < SETTLE_MS

    companion object {
        const val SETTLE_MS = 350L
        private const val START_MS = 8_000L
        private const val MAX_CHARS = 2_000
        @android.annotation.SuppressLint("StaticFieldLeak")   // holds the application context only
        @Volatile private var instance: AndroidSpeaker? = null

        fun get(context: Context): AndroidSpeaker = instance ?: synchronized(this) {
            instance ?: AndroidSpeaker(context.applicationContext).also { instance = it }
        }
    }
}
