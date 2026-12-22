package savah.assistant.brain

/** Step 6.1: which brain answers. Kept in memory only, so restarting Savah always goes back to the rules. */
object Brains {
    val ids = listOf("rule", "fake")
    @Volatile var activeId = "rule"

    fun make(id: String): Brain = if (id == "fake") FakeBrain() else RuleBrain()
    fun active(): Brain = make(activeId)
    fun label(id: String) = if (id == "fake") "Fake (testing)" else "Rules"
}
