package savah.assistant.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.data.ReminderEntity
import savah.assistant.data.TaskEntity
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Step 2.5: the Today page logic: an empty day, a full day, overlapping events, overdue tasks. Clock: 2026-12-21 10:00 UTC. */
class DayPlannerTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-12-21")
    private fun ms(d: String, h: Int, m: Int = 0) = LocalDate.parse(d).atTime(h, m).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun midnight(d: String) = LocalDate.parse(d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private val now = ms("2026-12-21", 10)

    private fun task(id: Long, title: String, due: Long?, done: Boolean = false) =
        TaskEntity(id = id, title = title, done = done, dueAt = due, createdAt = 0, updatedAt = 0)
    private fun reminder(id: Long, title: String, at: Long, done: Boolean = false) =
        ReminderEntity(id = id, title = title, remindAt = at, done = done, createdAt = 0)
    private fun event(id: Long, title: String, s: Long, e: Long, allDay: Boolean = false) = CalEvent(id, title, s, e, allDay)

    private fun plan(day: LocalDate = today, tasks: List<TaskEntity> = emptyList(), reminders: List<ReminderEntity> = emptyList(), events: List<CalEvent> = emptyList()) =
        DayPlanner.build(day, utc, now, tasks, reminders, events)

    @Test fun emptyDay() {
        val p = plan()
        assertTrue(p.isEmpty)
        assertEquals("Nothing planned for this day.", p.summary())
        assertFalse(p.busy)
        assertEquals(0, p.clashes)
    }

    @Test fun mergesEventsTasksAndRemindersInTimeOrder() {
        val p = plan(
            events = listOf(event(1, "Standup", ms("2026-12-21", 9), ms("2026-12-21", 9, 15))),
            tasks = listOf(task(1, "Send report", ms("2026-12-21", 14))),
            reminders = listOf(reminder(1, "Call mum", ms("2026-12-21", 12)))
        )
        assertEquals(listOf("Standup", "Call mum", "Send report"), p.timed.map { it.title })
        assertEquals(listOf(PlanKind.EVENT, PlanKind.REMINDER, PlanKind.TASK), p.timed.map { it.kind })
        assertEquals("1 event, 1 task, 1 reminder", p.summary())
    }

    @Test fun sameStartTimeOrdersEventThenTaskThenReminder() {
        val t = ms("2026-12-21", 15)
        val p = plan(
            events = listOf(event(1, "Z", t, t + 60_000)),
            tasks = listOf(task(1, "Y", t)),
            reminders = listOf(reminder(1, "X", t))
        )
        assertEquals(listOf(PlanKind.EVENT, PlanKind.TASK, PlanKind.REMINDER), p.timed.map { it.kind })
    }

    @Test fun dateOnlyTaskIsDueTodayWithoutATime() {
        val p = plan(tasks = listOf(task(1, "Pay rent", ms("2026-12-21", 23, 59))))
        assertTrue(p.timed.isEmpty())
        assertEquals(listOf("Pay rent"), p.dueToday.map { it.title })
        assertEquals(null, p.dueToday.single().startMs)
    }

    @Test fun finishedTasksStayVisibleAfterOpenOnes() {
        val d = ms("2026-12-21", 23, 59)
        val p = plan(tasks = listOf(task(1, "A done", d, true), task(2, "B open", d)))
        assertEquals(listOf("B open", "A done"), p.dueToday.map { it.title })
        assertTrue(p.dueToday.last().done)
    }

    @Test fun overlappingEventsClash() {
        val p = plan(events = listOf(
            event(1, "Dentist", ms("2026-12-21", 11), ms("2026-12-21", 12)),
            event(2, "Call", ms("2026-12-21", 11, 30), ms("2026-12-21", 12, 30))
        ))
        assertEquals(1, p.clashes)
        assertEquals(listOf("Call"), p.timed.first { it.title == "Dentist" }.clashesWith)
        assertEquals(listOf("Dentist"), p.timed.first { it.title == "Call" }.clashesWith)
        assertTrue(p.summary().contains("1 clash"))
    }

    @Test fun backToBackEventsDoNotClash() {
        val p = plan(events = listOf(
            event(1, "A", ms("2026-12-21", 9), ms("2026-12-21", 10)),
            event(2, "B", ms("2026-12-21", 10), ms("2026-12-21", 11))
        ))
        assertEquals(0, p.clashes)
        assertTrue(p.timed.all { it.clashesWith.isEmpty() })
    }

    @Test fun threeWayOverlapCountsThreePairs() {
        val p = plan(events = listOf(
            event(1, "A", ms("2026-12-21", 9), ms("2026-12-21", 12)),
            event(2, "B", ms("2026-12-21", 10), ms("2026-12-21", 11)),
            event(3, "C", ms("2026-12-21", 10, 30), ms("2026-12-21", 11, 30))
        ))
        assertEquals(3, p.clashes)
    }

    @Test fun remindersAndTasksNeverClash() {
        val t = ms("2026-12-21", 11)
        val p = plan(events = listOf(event(1, "A", t, t + 3_600_000)), tasks = listOf(task(1, "T", t + 60_000)), reminders = listOf(reminder(1, "R", t + 120_000)))
        assertEquals(0, p.clashes)
    }

    @Test fun overloadedDayIsCalledBusyAndOverlapsCountOnce() {
        val p = plan(events = listOf(
            event(1, "Workshop", ms("2026-12-21", 8), ms("2026-12-21", 13)),
            event(2, "Review", ms("2026-12-21", 12), ms("2026-12-21", 17, 30))
        ))
        assertEquals(9 * 60L + 30, p.busyMinutes)
        assertTrue(p.busy)
        assertTrue(p.summary().contains("busy day: 9h 30m"))
    }

    @Test fun sevenHoursIsNotBusy() {
        val p = plan(events = listOf(event(1, "Long", ms("2026-12-21", 9), ms("2026-12-21", 16))))
        assertEquals(420L, p.busyMinutes)
        assertFalse(p.busy)
    }

    @Test fun eventOverMidnightIsClippedToTheDay() {
        val p = plan(events = listOf(event(1, "Night shift", ms("2026-12-20", 22), ms("2026-12-21", 6))))
        assertEquals(360L, p.busyMinutes)
        assertEquals(1, p.timed.size)
    }

    @Test fun allDayEventsComeFirstAndAreNotClashes() {
        val p = plan(events = listOf(
            event(1, "Holiday", midnight("2026-12-21"), midnight("2026-12-22"), true),
            event(2, "Birthday", midnight("2026-12-21"), midnight("2026-12-22"), true),
            event(3, "Meeting", ms("2026-12-21", 9), ms("2026-12-21", 10))
        ))
        assertEquals(listOf("Birthday", "Holiday"), p.allDay.map { it.title })
        assertEquals(0, p.clashes)
        assertEquals(0L, p.busyMinutes - 60L)
    }

    @Test fun otherDaysAreLeftOut() {
        val p = plan(
            events = listOf(event(1, "Tomorrow", ms("2026-12-22", 9), ms("2026-12-22", 10))),
            tasks = listOf(task(1, "Later", ms("2026-12-22", 9))),
            reminders = listOf(reminder(1, "Later", ms("2026-12-22", 9)))
        )
        assertTrue(p.isEmpty)
    }

    @Test fun overdueTasksShowOnlyOnTodayAndOnlyWhenOpen() {
        val tasks = listOf(
            task(1, "Old open", ms("2026-12-15", 9)),
            task(2, "Old done", ms("2026-12-14", 9), true),
            task(3, "Oldest open", ms("2026-12-10", 9)),
            task(4, "No due", null)
        )
        assertEquals(listOf("Oldest open", "Old open"), plan(tasks = tasks).overdue.map { it.title })
        assertTrue(plan(day = LocalDate.parse("2026-12-22"), tasks = tasks).overdue.isEmpty())
        assertTrue(plan(day = LocalDate.parse("2026-12-20"), tasks = tasks).overdue.isEmpty())
        assertTrue(plan(tasks = tasks).summary().contains("2 overdue"))
    }

    @Test fun aTimedTaskEarlierTodayIsInTheScheduleNotOverdue() {
        val p = plan(tasks = listOf(task(1, "Morning", ms("2026-12-21", 8))))
        assertTrue(p.overdue.isEmpty())
        assertEquals(1, p.timed.size)
    }

    @Test fun repeatedInstancesOfOneEventAreKept_butTheSameInstanceOnlyOnce() {
        val a = event(1, "Gym", ms("2026-12-21", 7), ms("2026-12-21", 8))
        val p = plan(events = listOf(a, a))
        assertEquals(1, p.timed.size)
    }

    @Test fun pluralsInTheSummary() {
        val p = plan(events = listOf(
            event(1, "A", ms("2026-12-21", 9), ms("2026-12-21", 10)),
            event(2, "B", ms("2026-12-21", 11), ms("2026-12-21", 12))
        ), reminders = listOf(reminder(1, "R", ms("2026-12-21", 13))))
        assertEquals("2 events, 1 reminder", p.summary())
    }

    @Test fun anOverloadedDayWithEverythingStillBuilds() {
        val events = (0 until 40).map { event(it.toLong(), "E$it", ms("2026-12-21", 6) + it * 20 * 60_000L, ms("2026-12-21", 6) + it * 20 * 60_000L + 30 * 60_000L) }
        val tasks = (0 until 40).map { task(it.toLong(), "T$it", ms("2026-12-21", 8) + it * 60_000L) }
        val p = plan(events = events, tasks = tasks)
        assertEquals(80, p.timed.size)
        assertTrue(p.clashes > 0)
        assertTrue(p.busy)
    }

    @Test fun dayBoundariesFollowTheTimeZone() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        // 2026-12-21 23:30 in Tokyo is 14:30 UTC the same day; 2026-12-22 00:30 in Tokyo is 15:30 UTC.
        val lateEvening = event(1, "Late", ms("2026-12-21", 14, 30), ms("2026-12-21", 14, 45))
        val after = event(2, "After midnight", ms("2026-12-21", 15, 30), ms("2026-12-21", 15, 45))
        val p = DayPlanner.build(LocalDate.parse("2026-12-21"), tokyo, now, emptyList(), emptyList(), listOf(lateEvening, after))
        assertEquals(listOf("Late"), p.timed.map { it.title })
    }
}
