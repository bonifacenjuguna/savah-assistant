package savah.assistant.shizuku

import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Runs inside Shizuku's process with adb (shell) rights. It only receives command lists built by [ShellCommands]. */
class ShellService : IShellService.Stub() {
    override fun destroy() { exitProcess(0) }

    override fun run(argv: Array<String>): String = try {
        val p = ProcessBuilder(*argv).redirectErrorStream(true).start()
        val out = StringBuilder()
        val reader = thread { runCatching { p.inputStream.bufferedReader().forEachLine { if (out.length < 4000) out.appendLine(it) } } }
        if (!p.waitFor(8, TimeUnit.SECONDS)) { p.destroy(); "-1\nThe command took too long and was stopped." }
        else { reader.join(1000); "${p.exitValue()}\n${out.toString().trim()}" }
    } catch (e: Exception) {
        "-1\n${e.javaClass.simpleName}: ${e.message}"
    }
}
