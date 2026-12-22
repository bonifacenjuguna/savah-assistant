package savah.assistant.speech

import android.content.Context
import savah.assistant.data.Databases
import savah.assistant.tools.AndroidAppLauncher
import java.io.File

/** [Words] on the phone: the shipped word lists, the installed apps and the open tasks. */
object AndroidWords {
    @Volatile private var instance: Words? = null

    fun folder(context: Context) = File(context.filesDir, "words")

    fun get(context: Context): Words = instance ?: synchronized(this) {
        instance ?: context.applicationContext.let { app ->
            Words(
                folder(app),
                base = { sequenceOf("words_en.txt", "words_sw.txt").flatMap { name -> app.assets.open(name).bufferedReader().readLines().asSequence() } },
                apps = { runCatching { AndroidAppLauncher(app).installedApps().map { it.label } }.getOrDefault(emptyList()) },
                titles = { runCatching { Databases.get(app).tasks().all().filter { !it.done }.map { it.title } }.getOrDefault(emptyList()) }
            ).also { instance = it }
        }
    }
}
