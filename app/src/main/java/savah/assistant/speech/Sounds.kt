package savah.assistant.speech

/** Step 5.2b: how alike two words sound, tolerant of common accent swaps (l/r, th/t/d, v/f, z/s, b/p). No engine involved. */
object Sounds {
    private val swaps = mapOf('c' to 'k', 'q' to 'k', 'g' to 'k', 'r' to 'l', 'v' to 'f', 'z' to 's', 'd' to 't', 'b' to 'p')
    private const val VOWELS = "aeiouy"

    fun key(word: String): String {
        var s = word.lowercase().filter { it in 'a'..'z' }.replace("ph", "f").replace("th", "t")
        if (s.isEmpty()) return ""
        s = s.first() + s.drop(1).replace("h", "")
        val out = StringBuilder()
        s.forEachIndexed { i, raw ->
            val c = if (raw in VOWELS) (if (i == 0) 'a' else return@forEachIndexed) else swaps[raw] ?: raw
            if (out.isEmpty() || out.last() != c) out.append(c)
        }
        return out.toString()
    }

    /** Letter changes needed: insert, delete, change, or swap two neighbours. */
    fun distance(a: String, b: String): Int {
        var two = IntArray(b.length + 1)
        var one = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val row = IntArray(b.length + 1)
            row[0] = i
            for (j in 1..b.length) {
                var v = minOf(one[j] + 1, row[j - 1] + 1, one[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, two[j - 2] + 1)
                row[j] = v
            }
            two = one
            one = row
        }
        return one[b.length]
    }

    /** 0.0 (nothing alike) to 1.0 (the same). */
    fun alike(a: String, b: String): Double {
        val x = a.lowercase()
        val y = b.lowercase()
        if (x == y) return 1.0
        if (x.isEmpty() || y.isEmpty()) return 0.0
        val letters = 1.0 - distance(x, y).toDouble() / maxOf(x.length, y.length)
        return if (key(x) == key(y)) 0.7 + 0.3 * letters else 0.8 * letters
    }
}
