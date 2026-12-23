package savah.assistant.understand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import savah.assistant.brain.RuleBrain
import savah.assistant.brain.WhenParser
import savah.assistant.data.ReminderEntity
import savah.assistant.data.TaskEntity
import savah.assistant.lists.ListBook
import savah.assistant.tools.ToolCall
import savah.assistant.tools.Understand
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Step 6.1b batch 2: lists, calendar dates and questions about your own data. */
class BatchTwoTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = LocalDateTime.of(2026, 12, 23, 14, 0)
    private val today: LocalDate = now.toLocalDate()

    private fun read(text: String, context: Understand.Context = Understand.Context()) =
        Understand.read(text, RuleBrain(), emptyMap(), "", now, context)

    @Test fun datesAreNeverInThePast() {
        assertEquals(LocalDate.of(2027, 1, 5), DateWords.day("5 January", today))
        assertEquals(LocalDate.of(2027, 1, 5), DateWords.day("jan 5th", today))
        assertEquals(LocalDate.of(2026, 12, 31), DateWords.day("the 31st", today))
        assertEquals(LocalDate.of(2026, 12, 28), DateWords.day("next week", today))
        assertNull(DateWords.day("31 april", today))
        assertNull(DateWords.day("milk", today))
    }

    @Test fun datesWithTimes() {
        assertEquals("2027-01-05 09:00", WhenParser.parse("on 5 january", now))
        assertEquals("2027-01-05 15:00", WhenParser.parse("5 jan at 3pm", now))
        assertEquals("2027-01-05 15:00", WhenParser.parse("at 3pm on january 5", now))
    }

    @Test fun remindersAndTasksTakeDates() {
        val reminder = read("remind me to pay rent 5 january").calls.single()
        assertEquals("set_reminder", reminder.tool)
        assertEquals("2027-01-05 09:00", reminder.args["at"])
        val task = read("add task renew licence on 12 february").calls.single()
        assertEquals("renew licence", task.args["title"])
        assertEquals("2027-02-12 09:00", task.args["due"])
    }

    @Test fun listSentences() {
        assertEquals("add_to_list", read("add milk and eggs to my shopping list").calls.single().tool)
        assertEquals("show_list", read("what's on my shopping list").calls.single().tool)
        assertEquals("clear_list", read("clear bought items").calls.single().tool)
        assertEquals("create_task", read("add task buy milk").calls.single().tool)
        val milk = listOf(ListBook.Item("shopping", "milk", false))
        assertEquals("tick_item", read("got the milk", Understand.Context(listed = milk)).calls.single().tool)
    }

    @Test fun followUpAddsToTheSameList() {
        val last = listOf(ToolCall("add_to_list", mapOf("items" to "tape", "list" to "packing")))
        val call = read("socks too", Understand.Context(last = last)).calls.single()
        assertEquals("packing", call.args["list"])
        assertEquals("socks", call.args["items"])
    }

    @Test fun listBookKeepsOneOfEach() {
        val book = ListBook(folder.root)
        assertEquals(listOf("milk", "eggs", "bread"), book.add("grocery", "milk, eggs and some bread").added)
        assertEquals(listOf("milk"), book.add("shopping", "Milk").already)
        assertTrue(book.tick("shopping", "egg", true)!!.done)
        assertEquals(1, book.clear("shopping", doneOnly = true))
        assertEquals(0, book.merge(book.export()))
        assertEquals(2, book.items("shopping").size)
    }

    @Test fun questionsAreAnsweredFromYourData() {
        val noon = LocalDateTime.of(2026, 12, 24, 12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val facts = Questions.Facts(
            listOf(TaskEntity(1, "pay rent", dueAt = noon, createdAt = 0, updatedAt = 0)), emptyList(),
            listOf(ReminderEntity(1, "call mum", noon, createdAt = 0)), emptyList(), emptyList(),
            now.toInstant(ZoneOffset.UTC).toEpochMilli(), ZoneOffset.UTC
        )
        fun ask(q: String) = Questions.answer(Questions.parse(q, today)!!, facts)
        assertTrue("pay rent" in ask("what's due tomorrow"))
        assertEquals("1 open task(s).", ask("how many tasks do i have"))
        assertTrue("call mum" in ask("when is my next reminder"))
        assertTrue(ask("am i free on friday").startsWith("Yes"))
        assertEquals("ask_data", read("what's due tomorrow").calls.single().tool)
        assertNull(Questions.parse("what do i have today", today))
    }
}
