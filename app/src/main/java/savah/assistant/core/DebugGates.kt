package savah.assistant.core

import android.os.Build
import android.os.StrictMode
import java.util.concurrent.Executors

/**
 * Roadmap Step 0.2: debug-build checks that catch mistakes while you use the app.
 * StrictMode reports slow work on the main thread (disk, network) and leaked objects. Each distinct problem is written
 * once to the app log (visible in the Dev Console) and to Logcat. It only logs, it never crashes the app.
 * LeakCanary is added in app/build.gradle.kts for debug builds and needs no code.
 */
object DebugGates {
    private val seen: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    private var installed = false

    fun installStrictMode() {
        if (installed) return
        installed = true
        val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "savah-strictmode").apply { isDaemon = true } }
        val thread = StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog()
        val vm = StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectLeakedSqlLiteObjects().detectActivityLeaks().penaltyLog()
        if (Build.VERSION.SDK_INT >= 28) {
            thread.penaltyListener(exec) { v -> report(v) }
            vm.penaltyListener(exec) { v -> report(v) }
        }
        StrictMode.setThreadPolicy(thread.build())
        StrictMode.setVmPolicy(vm.build())
    }

    private fun report(v: Throwable) {
        val frame = v.stackTrace.firstOrNull { it.className.startsWith("savah.assistant") }
        val key = v.javaClass.simpleName + "@" + frame
        if (!seen.add(key)) return
        AppLog.w("StrictMode", "${v.javaClass.simpleName} at ${frame ?: "unknown"}")
    }
}
