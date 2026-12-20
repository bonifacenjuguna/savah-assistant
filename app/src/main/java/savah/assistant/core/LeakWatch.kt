package savah.assistant.core

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Roadmap Step 1.6: Savah's own small leak watcher (debug builds only). LeakCanary stays exactly as it is; this one reports in
 * Developer > Console (amber line) and counts in Developer > Status, so nobody has to open another icon.
 *
 * How it works: when a screen or a service is destroyed it is handed to [LeakWatch.watch]. Only a WEAK reference is kept.
 * After [LeakWatcher.DEFAULT_WAIT_MS] and a garbage collection, an object that is still alive was kept in memory by something: that is a leak.
 *
 * [LeakWatcher] is plain Kotlin (no Android) so it is unit tested with pretend objects. [LeakWatch] below is the Android wrapper.
 */

/** A reference that does not keep its object alive. Pretend ones are used in tests. */
interface LeakRef { fun get(): Any? }

class WeakLeakRef(o: Any) : LeakRef {
    private val ref = WeakReference(o)
    override fun get(): Any? = ref.get()
}

/** Where Leak Watch writes. [warn] is an amber console line, [info] a plain one. */
interface LeakSink {
    fun warn(message: String)
    fun info(message: String)
}

/** What one [LeakWatcher.check] found. */
data class LeakCheck(val checked: Int, val released: Int, val leaked: Int, val notDueYet: Int)

/** The counts shown in Developer > Status. [stillInMemory] is live: a leaked object that was freed later is no longer counted. */
data class LeakCounts(val watched: Int, val released: Int, val leaked: Int, val stillInMemory: Int, val waiting: Int)

class LeakWatcher(
    private val sink: LeakSink,
    private val now: () -> Long,
    private val gc: () -> Unit,
    private val waitMs: Long = DEFAULT_WAIT_MS,
    private val makeRef: (Any) -> LeakRef = { WeakLeakRef(it) },
) {
    private class Entry(val label: String, val kind: String, val at: Long, val ref: LeakRef)

    private val lock = Any()
    private val waiting = ArrayList<Entry>()
    private val leakedList = ArrayList<Entry>()
    private var watched = 0
    private var released = 0
    private var leaked = 0

    /** Starts watching [obj], which has just been destroyed. Keeps only a weak reference and the class name. */
    fun watch(obj: Any, kind: String) {
        val name = labelOf(obj)
        if (ignored(obj.javaClass.name)) return
        val e = Entry(name, kind, now(), makeRef(obj))
        synchronized(lock) {
            watched++
            waiting.add(e)
            if (waiting.size > MAX_WAITING) waiting.removeAt(0)   // never grows without limit
        }
    }

    /**
     * Looks at everything whose wait is over. Nothing is looked at, and no garbage collection is asked for, before the wait is over.
     * Reports each leak once, and says so in one line when everything that was due had been freed.
     */
    fun check(): LeakCheck {
        val (due, pending) = synchronized(lock) {
            val t = now()
            val d = waiting.filter { t - it.at >= waitMs }
            waiting.removeAll(d.toSet())
            Pair(d, waiting.size)
        }
        if (due.isEmpty()) return LeakCheck(0, 0, 0, pending)
        runCatching { gc() }
        var freed = 0
        val found = ArrayList<Entry>()
        for (e in due) if (e.ref.get() == null) freed++ else found.add(e)
        synchronized(lock) {
            released += freed
            leaked += found.size
            leakedList.addAll(found)
            while (leakedList.size > MAX_LEAKED) leakedList.removeAt(0)
        }
        for (e in found) runCatching { sink.warn(leakLine(e.label, e.kind, waitMs)) }
        if (found.isEmpty()) runCatching { sink.info(cleanLine(due.map { it.label })) }
        return LeakCheck(due.size, freed, found.size, pending)
    }

    fun counts(): LeakCounts = synchronized(lock) {
        LeakCounts(watched, released, leaked, leakedList.count { it.ref.get() != null }, waiting.size)
    }

    /** Forgets what was found so far (the watch itself keeps running). */
    fun reset() {
        synchronized(lock) {
            waiting.clear(); leakedList.clear()
            watched = 0; released = 0; leaked = 0
        }
    }

    companion object {
        const val DEFAULT_WAIT_MS = 5_000L
        const val MAX_WAITING = 100
        const val MAX_LEAKED = 50

        /** Screens and services of other libraries (LeakCanary has its own report) are not watched here. */
        fun ignored(className: String): Boolean =
            className.startsWith("leakcanary.") || className.startsWith("com.squareup.leakcanary.")

        fun labelOf(obj: Any): String = obj.javaClass.simpleName.ifBlank { obj.javaClass.name.substringAfterLast('.') }

        fun leakLine(label: String, kind: String, waitMs: Long): String =
            "$label ($kind) is still in memory ${waitMs / 1000} s after it was destroyed. Something is holding on to it."

        fun cleanLine(labels: List<String>): String {
            val n = labels.size
            val names = labels.distinct().take(3).joinToString(", ") + if (labels.distinct().size > 3) ", ..." else ""
            return "nothing leaked ($n checked: $names)"
        }
    }
}

/** The Android side: hooks every screen automatically and is called from the services' onDestroy. A no-op until [install] ran (debug builds only). */
object LeakWatch {
    private const val TAG = "LeakWatch"
    @Volatile private var watcher: LeakWatcher? = null
    private var timer: ScheduledExecutorService? = null

    /** Called once from [Core.init], and only in debug builds. In a release build nothing is installed and every call below does nothing. */
    fun install(app: Application) {
        if (watcher != null) return
        val sink = object : LeakSink {
            override fun warn(message: String) = AppLog.w(TAG, message)
            override fun info(message: String) = AppLog.i(TAG, message)
        }
        val w = LeakWatcher(sink, now = { System.currentTimeMillis() }, gc = { collectGarbage() })
        watcher = w
        timer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "savah-leakwatch").apply { isDaemon = true } }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityDestroyed(activity: Activity) = watch(activity, "screen")
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        })
        AppLog.i(TAG, "Leak Watch is on (debug build): a destroyed screen or service still in memory after ${LeakWatcher.DEFAULT_WAIT_MS / 1000} s shows as a warning")
    }

    val isOn: Boolean get() = watcher != null

    /** Hand over a screen or service that was just destroyed. [kind] is "screen" or "service". */
    fun watch(obj: Any, kind: String) {
        val w = watcher ?: return
        w.watch(obj, kind)
        runCatching { timer?.schedule(Runnable { runCatching { w.check() } }, LeakWatcher.DEFAULT_WAIT_MS + 700, TimeUnit.MILLISECONDS) }
    }

    /** "Check now" in Developer > Status: looks at everything whose wait is over. */
    fun checkNow(): LeakCheck? = watcher?.check()

    fun counts(): LeakCounts? = watcher?.counts()

    fun reset() { watcher?.reset() }

    /** A garbage collection is only a request, so it is asked twice with a short pause. Runs on the watcher's own thread, never the main one. */
    private fun collectGarbage() {
        Runtime.getRuntime().gc()
        try { Thread.sleep(100) } catch (_: InterruptedException) {}
        System.runFinalization()
        Runtime.getRuntime().gc()
    }
}
