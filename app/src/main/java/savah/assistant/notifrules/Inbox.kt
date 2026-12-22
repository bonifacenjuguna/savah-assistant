package savah.assistant.notifrules

/** The bell's brain: sorts live notifications. Nothing is stored. */
object Inbox {
    enum class Kind(val label: String) { CODE("Codes"), PERSON("People"), ALERT("Alerts"), NOISE("Other") }
    data class Item(val key: String, val app: String, val title: String, val text: String, val time: Long, val clearable: Boolean, val message: Boolean)

    private val codeWords = Regex("""\b(otp|code|passcode|pin|verification)\b""", RegexOption.IGNORE_CASE)
    private val digits = Regex("""(?<![\d.,])\d{4,8}(?![\d.,]*\d)""")
    private val alertWords = Regex("""\b(debited|credited|payment|bank|delivery|delivered|otp|alarm|missed call|security|due|failed)\b""", RegexOption.IGNORE_CASE)

    fun code(i: Item): String? = "${i.title} ${i.text}".takeIf { codeWords.containsMatchIn(it) }?.let { digits.find(it)?.value }
    fun kind(i: Item) = when {
        code(i) != null -> Kind.CODE
        i.message -> Kind.PERSON
        alertWords.containsMatchIn("${i.title} ${i.text}") -> Kind.ALERT
        else -> Kind.NOISE
    }
    /** Most important kind first, then newest. */
    fun sort(items: List<Item>) = items.sortedWith(compareBy<Item> { kind(it).ordinal }.thenByDescending { it.time })
    fun noise(items: List<Item>) = items.filter { it.clearable && kind(it) == Kind.NOISE }
    /** Counts only, so private text never reaches Activity logs. */
    fun digest(items: List<Item>): String = if (items.isEmpty()) "No notifications." else
        "${items.size} notifications. " + items.groupingBy { kind(it).label }.eachCount().entries.joinToString { "${it.key}: ${it.value}" } +
            ". Busiest: " + items.groupingBy { it.app }.eachCount().entries.sortedByDescending { it.value }.take(3).joinToString { "${it.key} ${it.value}" }
}
