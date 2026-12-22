package savah.assistant.tools

/** Plain arithmetic and unit conversion for the calculator tools. */
object Sums {
    fun evaluate(text: String): Double {
        val s = text.filterNot { it.isWhitespace() }.replace('×', '*').replace('÷', '/').replace('−', '-').replace(Regex("(?<=[\\d)])[xX](?=[\\d(])"), "*").replace(Regex("(?<=\\d),(?=\\d)"), "")
        var i = 0
        fun eat(c: Char): Boolean = if (i < s.length && s[i] == c) { i++; true } else false
        fun sum(): Double {
            fun factor(): Double {
                if (eat('-')) return -factor()
                val fn = listOf("sqrt", "abs", "round").firstOrNull { s.startsWith("$it(", i, ignoreCase = true) }
                if (fn != null) i += fn.length
                val base = if (s.startsWith("pi", i, ignoreCase = true)) {
                    i += 2
                    Math.PI
                } else if (eat('(')) {
                    val v = sum()
                    require(eat(')')) { "a bracket is not closed" }
                    when (fn) {
                        "sqrt" -> Math.sqrt(v)
                        "abs" -> Math.abs(v)
                        "round" -> Math.round(v).toDouble()
                        else -> v
                    }
                } else {
                    val start = i
                    while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                    require(i > start) { "a number is missing" }
                    s.substring(start, i).toDouble()
                }
                return if (eat('^')) Math.pow(base, factor()) else base
            }
            fun term(): Double {
                var v = factor()
                while (true) v = when {
                    eat('*') -> v * factor()
                    eat('/') -> v / factor()
                    eat('%') -> if (i < s.length && (s[i].isDigit() || s[i] == '(')) v % factor() else v / 100
                    else -> return v
                }
            }
            var v = term()
            while (true) v = when {
                eat('+') -> v + term()
                eat('-') -> v - term()
                else -> return v
            }
        }
        val result = sum()
        require(i == s.length) { "there is something left over in the sum" }
        require(!result.isNaN() && !result.isInfinite()) { "that cannot be worked out" }
        return result
    }

    fun show(v: Double): String = if (v != 0.0 && Math.abs(v) < 0.000001) java.math.BigDecimal.valueOf(v).round(java.math.MathContext(6)).stripTrailingZeros().toString() else java.math.BigDecimal.valueOf(v).setScale(6, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private val scale = mapOf("m" to ("length" to 1.0), "km" to ("length" to 1000.0), "ft" to ("length" to 0.3048), "mi" to ("length" to 1609.344),
        "kg" to ("mass" to 1.0), "lb" to ("mass" to 0.45359237), "l" to ("volume" to 1.0), "gal" to ("volume" to 3.785411784),
        "mm" to ("length" to 0.001), "cm" to ("length" to 0.01), "in" to ("length" to 0.0254), "yd" to ("length" to 0.9144),
        "g" to ("mass" to 0.001), "oz" to ("mass" to 0.028349523125), "ml" to ("volume" to 0.001), "cup" to ("volume" to 0.2365882365),
        "tbsp" to ("volume" to 0.01478676478125), "tsp" to ("volume" to 0.00492892159375), "kmh" to ("speed" to 1.0 / 3.6), "mph" to ("speed" to 0.44704))

    fun convert(v: Double, from: String, to: String): Double {
        if (from == to) return v
        if (from == "c" && to == "f") return v * 9 / 5 + 32
        if (from == "f" && to == "c") return (v - 32) * 5 / 9
        val a = scale[from]
        val b = scale[to]
        require(a != null && b != null && a.first == b.first) { "cannot turn $from into $to" }
        return v * a.second / b.second
    }
}
