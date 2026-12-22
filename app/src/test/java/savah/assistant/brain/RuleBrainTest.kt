package savah.assistant.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDateTime

class RuleBrainTest {
    private val now = LocalDateTime.of(2026, 12, 22, 14, 0)
    private val brain = RuleBrain()
    private fun tools(text: String) = brain.think(text, now).steps.map { it.tool }

    @Test fun phraseTableIsAllCorrect() {
        val table = """
open chrome|open_app
Open Chrome.|open_app
launch spotify|open_app
start the camera app|open_app
please open maps|open_app
hey savah open gmail|open_app
opne chrome|open_app
lanch youtube|open_app
add task buy milk|create_task
create a task call the bank|create_task
new todo water plants|create_task
ad task pay rent|create_task
add taks fix the tap|create_task
add task buy milk and eggs|create_task
take a note door code is 4412|create_note
new note ideas for dad|create_note
remind me to call mom at 5pm|set_reminder
remind me to stretch in 10 minutes|set_reminder
remind me to pay rent tomorrow at 9|set_reminder
remnd me to drink water in two hours|set_reminder
set a timer for 5 minutes|set_timer
timer 30 sec|set_timer
start timer for ten minutes|set_timer
set timr for 2 hours|set_timer
set an alarm for 7 am|set_alarm
wake me up at 6:30|set_alarm
set alrm at 22:15|set_alarm
turn on the flashlight|flashlight
torch off|flashlight
trun on torch|flashlight
switch flashlite on|flashlight
volume 40|set_volume
set the volume to 70%|set_volume
set volme to fifty|set_volume
google best biryani|web_search
search the web for kotlin flows|web_search
call 9876543210|dial_number
dial +91 98765 43210|dial_number
navigate to the airport|open_map
directions to city mall|open_map
split 1200 between 4|split_bill
20% off 500|discount_price
5 miles to km|convert_units
calculate 12*8|calculate
search milk|search_everything
what next|suggest_next_task
battery|battery_status
batery|battery_status
storage|storage_status
wifi|network_status
daily briefing|daily_briefing
my tasks|list_tasks
could you open calculator for me|open_app
""".trim().lines().map { it.split("|") }
        val wrong = table.filter { tools(it[0]) != listOf(it[1]) }.map { "${it[0]} -> ${tools(it[0])}" }
        assertEquals("${table.size - wrong.size}/${table.size} correct", emptyList<String>(), wrong)
    }

    @Test fun timesAreExact() {
        assertEquals("2026-12-22 17:00", WhenParser.parse("at 5pm", now))
        assertEquals("2026-12-23 09:00", WhenParser.parse("at 9", now))
        assertEquals("2026-12-22 21:00", WhenParser.parse("tonight at 9", now))
        assertEquals(null, WhenParser.parse("at 13pm", now))
    }

    @Test fun chainsAndNamesAreSafe() {
        assertEquals(listOf("flashlight", "set_timer"), tools("torch on and then timer 5 minutes"))
        assertEquals("opne", brain.think("open opne", now).steps[0].args["name"])
        assertEquals("buy one get one", brain.think("add task buy one get one", now).steps[0].args["title"])
    }

    @Test fun longerForms() {
        assertEquals("2026-12-25 17:00", WhenParser.parse("friday at 5pm", now))
        assertEquals(5400L, brain.think("timer 1 hour 30 minutes", now).steps[0].args["seconds"])
        assertEquals(listOf("set_reminder"), tools("remind me at 5pm to call mom"))
        assertEquals(listOf("clear_notifications"), tools("clear my notifications"))
    }

    @Test fun codesAreFoundButAmountsAreNot() {
        fun item(text: String) = savah.assistant.notifrules.Inbox.Item("k", "a", "", text, 0, true, false)
        assertEquals("482913", savah.assistant.notifrules.Inbox.code(item("Your OTP is 482913.")))
        assertEquals(null, savah.assistant.notifrules.Inbox.code(item("Rs 25000 credited")))
    }

    @Test fun reportedSentenceAndNumbers() {
        assertEquals(listOf("open_app", "set_timer"), tools("opne chrome and then timer ten minutes"))
        assertEquals(1500L, brain.think("timer twenty five minutes", now).steps[0].args["seconds"])
        assertNotNull(brain.think("open chrome then blorp", now).question)
    }

    @Test fun unsureMeansAsk() {
        listOf(brain, FakeBrain()).forEach { assertNotNull(it.think("blorp the zib", now).question) }
        assertNotNull(brain.think("remind me to call mom", now).question)
    }

    @Test fun fakeFollowsTheSameContract() {
        val plan = brain.think("open chrome", now)
        assertEquals(plan, FakeBrain(mapOf("open chrome" to plan)).think("Open Chrome", now))
    }

    @Test fun commandsSaidWithoutAndAreSplit() {
        val plan = RuleBrain().think("open chrome remind me to call my mom at 5 pm", java.time.LocalDateTime.of(2026, 12, 22, 9, 0))
        org.junit.Assert.assertEquals(listOf("open_app", "set_reminder"), plan.steps.map { it.tool })
        org.junit.Assert.assertEquals(listOf("create_note"), RuleBrain().think("add note remind me to smile").steps.map { it.tool })
    }
}
