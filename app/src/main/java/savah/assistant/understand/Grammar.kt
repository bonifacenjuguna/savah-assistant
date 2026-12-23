package savah.assistant.understand

/** Small, safe English fixes for text that gets saved: capitals, "I", apostrophes, doubled words, "a" and "an". */
object Grammar {
    private val contractions = mapOf(
        "dont" to "don't", "cant" to "can't", "im" to "I'm", "ive" to "I've", "isnt" to "isn't", "doesnt" to "doesn't",
        "didnt" to "didn't", "arent" to "aren't", "wasnt" to "wasn't", "youre" to "you're", "theyre" to "they're",
        "thats" to "that's", "whats" to "what's", "couldnt" to "couldn't", "shouldnt" to "shouldn't", "wouldnt" to "wouldn't"
    )
    private val names = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "january", "february",
        "april", "june", "july", "august", "september", "october", "november", "december")

    fun tidy(text: String): String {
        var s = text.replace(Regex("[ \\t]+"), " ").trim()
        if (s.isEmpty()) return s
        s = s.replace(Regex(" +([,.;!?])(?=\\s|$)"), "$1").replace(Regex(",(?=\\p{L})"), ", ")
        s = Regex("(?<![\\p{L}'./@-])(${contractions.keys.joinToString("|")})(?![\\p{L}'./@-])", RegexOption.IGNORE_CASE)
            .replace(s) { contractions.getValue(it.value.lowercase()) }
        s = s.replace(Regex("\\b(the|a|an|to|and|of|in|is|it|my) \\1\\b", RegexOption.IGNORE_CASE), "$1")
        s = s.replace(Regex("(?<![\\p{L}\\p{N}'./-])i(?=$|[ ,!?']|\\.(?!\\p{L}))"), "I")
        s = s.replace(Regex("\\b([Aa]) (?=(?!one\\b|once\\b|eu|uni|use|usu)[aeiou]\\p{Ll}{2})"), "$1n ")
        s = s.replace(Regex("\\b([Aa])n (?=[bcdfgjklmnpqrstvwyz]\\p{Ll}{2})"), "$1 ")
        s = Regex("\\b(${names.joinToString("|")})\\b").replace(s) { it.value.replaceFirstChar { c -> c.uppercase() } }
        s = Regex("(^|[.!?] )(\\p{Ll})").replace(s) { it.groupValues[1] + it.groupValues[2].uppercase() }
        return s
    }
}
