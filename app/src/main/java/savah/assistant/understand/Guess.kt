package savah.assistant.understand

import savah.assistant.speech.Sounds

/** "Did you mean": the closest thing Savah knows. Nothing is offered when two different things are about as close. */
object Guess {
    /** Commands with no free words in them, so a guess can never invent a name or a message. */
    val known = listOf("torch on", "torch off", "battery", "storage", "network", "what next", "my tasks", "overdue", "my week", "brief me", "good morning")

    private fun score(a: String, b: String): Double {
        val x = a.split(' ')
        val y = b.split(' ')
        val shared = x.count { w -> y.any { Sounds.alike(w, it) >= 0.8 } }
        val words = if (x.size > 1 && y.size > 1) shared.toDouble() / (x.size + y.size - shared) else 0.0
        return maxOf(Sounds.alike(a, b), words)
    }

    fun best(input: String, familiar: List<String>): String? {
        val s = PhraseBook.normal(input)
        if (s.length < 4 || s.split(' ').size > 6) return null
        val scored = familiar.distinct().map { it to score(s, it) }.sortedByDescending { it.second }
        val first = scored.firstOrNull() ?: return null
        if (first.second < 0.72) return null
        if (scored.size > 1 && first.second - scored[1].second < 0.05) return null
        return first.first
    }
}
