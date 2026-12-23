package savah.assistant.speech

/** "What can I say?" Every sentence here is checked by a unit test to be one Savah really understands. */
object VoiceGuide {
    data class Topic(val title: String, val examples: List<String>)

    val topics = listOf(
        Topic("Your day", listOf("good morning", "brief me", "what next", "overdue", "my week")),
        Topic("Plan", listOf("add task buy milk", "add note call the plumber", "remind me in 10 minutes to stretch", "remind me at 17:00 to call mom")),
        Topic("Phone", listOf("open chrome", "torch on", "torch off", "set a timer for 5 minutes", "set an alarm for 6 am", "set volume to 40 percent", "battery")),
        Topic("Find", listOf("navigate to the airport", "search the web for bus times", "call 0700 000 000")),
        Topic("Chains", listOf("torch on then set a timer for 2 minutes", "open chrome then set volume to 30 percent")),
        Topic("Your own words", listOf("save routine good night: torch off then set volume to 0 percent")),
        Topic("Everyday words", listOf("it is too dark", "how much battery do i have left", "don't let me forget to call mum tomorrow at 5pm", "what should i do now", "what is 15 percent of 2000", "washa tochi")),
        Topic("Teach me", listOf("when i say movie time i mean volume 80", "when i say buzz me * i mean remind me in 10 minutes to *", "my phrases")),
        Topic("Talking", listOf("say good night", "speak slower", "speak faster", "be quiet", "repeat", "help", "bye"))
    )

    fun search(query: String): List<Topic> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return topics
        return topics.mapNotNull { t ->
            if (t.title.lowercase().contains(q)) t
            else t.examples.filter { it.lowercase().contains(q) }.takeIf { it.isNotEmpty() }?.let { t.copy(examples = it) }
        }
    }
}
