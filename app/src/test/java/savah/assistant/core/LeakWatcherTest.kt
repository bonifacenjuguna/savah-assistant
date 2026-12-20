package savah.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Leak Watch (Step 1.6) with pretend objects. A pretend reference answers "still alive" or "gone" when the test says so,
 * so nothing here depends on the real garbage collector.
 */
class LeakWatcherTest {
    private class Screen
    private class Service

    private class FakeRef(private var obj: Any?) : LeakRef {
        override fun get(): Any? = obj
        fun release() { obj = null }
    }

    private class Sink : LeakSink {
        val warnings = ArrayList<String>()
        val infos = ArrayList<String>()
        override fun warn(message: String) { warnings.add(message) }
        override fun info(message: String) { infos.add(message) }
    }

    private class Rig(waitMs: Long = 5_000L) {
        var time = 1_000L
        var gcCalls = 0
        val sink = Sink()
        val refs = ArrayList<FakeRef>()
        val watcher = LeakWatcher(sink, now = { time }, gc = { gcCalls++ }, waitMs = waitMs, makeRef = { o -> FakeRef(o).also { refs.add(it) } })
    }

    @Test fun aHeldObjectIsReportedAfterTheWait() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.time += 5_000
        val c = r.watcher.check()
        assertEquals(1, c.leaked)
        assertEquals(1, r.sink.warnings.size)
        assertTrue(r.sink.warnings[0].startsWith("Screen (screen) is still in memory 5 s"))
        assertTrue(r.sink.infos.isEmpty())
    }

    @Test fun aReleasedObjectIsNotReported() {
        val r = Rig()
        r.watcher.watch(Service(), "service")
        r.refs[0].release()
        r.time += 5_000
        val c = r.watcher.check()
        assertEquals(1, c.released)
        assertEquals(0, c.leaked)
        assertTrue(r.sink.warnings.isEmpty())
        assertEquals(listOf("nothing leaked (1 checked: Service)"), r.sink.infos)
    }

    @Test fun nothingIsReportedBeforeTheWaitIsOver() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.time += 4_999
        val c = r.watcher.check()
        assertEquals(0, c.checked)
        assertEquals(1, c.notDueYet)
        assertTrue(r.sink.warnings.isEmpty())
        assertTrue(r.sink.infos.isEmpty())
        assertEquals("no garbage collection before the wait is over", 0, r.gcCalls)
    }

    @Test fun anObjectThatWasNotDueIsStillCheckedLater() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.time += 4_000
        r.watcher.check()
        r.time += 1_000
        assertEquals(1, r.watcher.check().leaked)
    }

    @Test fun aLeakIsReportedOnlyOnce() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.time += 6_000
        r.watcher.check()
        r.time += 6_000
        r.watcher.check()
        assertEquals(1, r.sink.warnings.size)
    }

    @Test fun aGarbageCollectionRunsOncePerCheckThatHasSomethingDue() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.watcher.watch(Service(), "service")
        r.time += 5_000
        r.watcher.check()
        assertEquals(1, r.gcCalls)
        r.watcher.check()
        assertEquals("nothing due the second time", 1, r.gcCalls)
    }

    @Test fun onlyTheLeakedOneIsNamedWhenTwoAreChecked() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.watcher.watch(Service(), "service")
        r.refs[0].release()
        r.time += 5_000
        val c = r.watcher.check()
        assertEquals(1, c.released)
        assertEquals(1, c.leaked)
        assertEquals(1, r.sink.warnings.size)
        assertTrue(r.sink.warnings[0].startsWith("Service (service)"))
        assertTrue("no 'nothing leaked' line when something leaked", r.sink.infos.isEmpty())
    }

    @Test fun theCountsAddUp() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.watcher.watch(Screen(), "screen")
        r.watcher.watch(Service(), "service")
        r.refs[1].release()
        assertEquals(LeakCounts(watched = 3, released = 0, leaked = 0, stillInMemory = 0, waiting = 3), r.watcher.counts())
        r.time += 5_000
        r.watcher.check()
        assertEquals(LeakCounts(watched = 3, released = 1, leaked = 2, stillInMemory = 2, waiting = 0), r.watcher.counts())
    }

    @Test fun aLeakThatIsFreedLaterIsNoLongerCountedAsStillInMemory() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.time += 5_000
        r.watcher.check()
        assertEquals(1, r.watcher.counts().stillInMemory)
        r.refs[0].release()
        val c = r.watcher.counts()
        assertEquals(0, c.stillInMemory)
        assertEquals("it is still remembered as a leak that was reported", 1, c.leaked)
    }

    @Test fun resetStartsTheNumbersAgain() {
        val r = Rig()
        r.watcher.watch(Screen(), "screen")
        r.time += 5_000
        r.watcher.check()
        r.watcher.reset()
        assertEquals(LeakCounts(0, 0, 0, 0, 0), r.watcher.counts())
    }

    @Test fun theCleanLineNamesAtMostThreeClasses() {
        assertEquals("nothing leaked (1 checked: MainActivity)", LeakWatcher.cleanLine(listOf("MainActivity")))
        assertEquals("nothing leaked (2 checked: A)", LeakWatcher.cleanLine(listOf("A", "A")))
        assertEquals("nothing leaked (5 checked: A, B, C, ...)", LeakWatcher.cleanLine(listOf("A", "B", "C", "D", "E")))
    }

    @Test fun theLeakLineSaysHowLongAndWhat() {
        assertEquals(
            "OverlayService (service) is still in memory 8 s after it was destroyed. Something is holding on to it.",
            LeakWatcher.leakLine("OverlayService", "service", 8_000)
        )
    }

    @Test fun theWaitCanBeChanged() {
        val r = Rig(waitMs = 1_000)
        r.watcher.watch(Screen(), "screen")
        r.time += 1_000
        assertEquals(1, r.watcher.check().leaked)
    }

    @Test fun leakCanaryClassesAreNotWatched() {
        assertTrue(LeakWatcher.ignored("leakcanary.internal.activity.LeakActivity"))
        assertTrue(LeakWatcher.ignored("com.squareup.leakcanary.internal.Whatever"))
        assertFalse(LeakWatcher.ignored("savah.assistant.ui.MainActivity"))
    }

    @Test fun theWaitingListNeverGrowsWithoutLimit() {
        val r = Rig()
        repeat(LeakWatcher.MAX_WAITING + 40) { r.watcher.watch(Screen(), "screen") }
        assertEquals(LeakWatcher.MAX_WAITING, r.watcher.counts().waiting)
    }

    @Test fun theLeakListNeverGrowsWithoutLimit() {
        val r = Rig()
        repeat(LeakWatcher.MAX_LEAKED + 20) { r.watcher.watch(Screen(), "screen") }
        r.time += 5_000
        r.watcher.check()
        assertTrue(r.watcher.counts().stillInMemory <= LeakWatcher.MAX_LEAKED)
    }

    @Test fun aBrokenSinkOrGcNeverBreaksTheCheck() {
        val bad = object : LeakSink {
            override fun warn(message: String) = throw IllegalStateException("sink down")
            override fun info(message: String) = throw IllegalStateException("sink down")
        }
        var t = 0L
        val w = LeakWatcher(bad, now = { t }, gc = { throw IllegalStateException("no gc") }, makeRef = { WeakLeakRef(it) })
        val keep = Screen()
        w.watch(keep, "screen")
        t += 5_000
        assertEquals(1, w.check().leaked)
        assertNotNull(keep)
    }

    @Test fun theRealReferenceDoesNotLetGoOfAnObjectThatIsHeld() {
        val held = Screen()
        val ref = WeakLeakRef(held)
        assertTrue(ref.get() === held)
    }
}
