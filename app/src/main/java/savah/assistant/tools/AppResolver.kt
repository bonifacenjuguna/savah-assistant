package savah.assistant.tools

import java.text.Normalizer

/** One launchable app on the phone. */
data class AppEntry(val label: String, val packageName: String)

/** The answer of [AppResolver.resolve]. */
sealed class AppMatch {
    data class Found(val app: AppEntry) : AppMatch()
    /** Several apps fit. Nothing is opened: the person must be more exact. */
    data class Ambiguous(val apps: List<AppEntry>) : AppMatch()
    /** Nothing fits. [suggestions] are the closest labels (may be empty). */
    data class NotFound(val suggestions: List<AppEntry>) : AppMatch()
}

/**
 * Finds the app a person means by a name or a package. Pure Kotlin, so it is unit tested. Order of trust:
 * 1. the exact package name, 2. the exact label, 3. a label that starts with the text, 4. a label that contains it.
 * The first step that finds anything decides. Exactly one hit opens the app; two or more is "ambiguous" and nothing opens.
 * Case, accents and spaces never matter ("google chrome" = "GoogleChrome").
 */
object AppResolver {
    const val MIN_PARTIAL = 2
    const val MAX_LISTED = 5

    fun resolve(query: String, apps: List<AppEntry>): AppMatch {
        val raw = query.trim()
        val q = key(raw)
        if (q.isEmpty()) return AppMatch.NotFound(emptyList())

        apps.filter { it.packageName.equals(raw, ignoreCase = true) }.let { if (it.isNotEmpty()) return decide(it) }
        apps.filter { key(it.label) == q }.let { if (it.isNotEmpty()) return decide(it) }
        if (q.length >= MIN_PARTIAL) {
            apps.filter { key(it.label).startsWith(q) }.let { if (it.isNotEmpty()) return decide(it) }
            apps.filter { key(it.label).contains(q) }.let { if (it.isNotEmpty()) return decide(it) }
        }
        return AppMatch.NotFound(suggest(q, apps))
    }

    private fun decide(hits: List<AppEntry>): AppMatch {
        val unique = hits.distinctBy { it.packageName }
        return if (unique.size == 1) AppMatch.Found(unique[0]) else AppMatch.Ambiguous(unique.sortedBy { it.label.lowercase() }.take(MAX_LISTED))
    }

    /** Labels one or two typos away from the text (or from one word of the label), closest first. */
    internal fun suggest(q: String, apps: List<AppEntry>): List<AppEntry> {
        val limit = maxOf(1, minOf(2, q.length / 3))
        return apps.map { app ->
            val whole = key(app.label)
            val words = app.label.split(' ', '-', '_').map { key(it) }.filter { it.isNotEmpty() }
            app to (listOf(whole) + words).minOf { ToolValidator.distance(q, it) }
        }.filter { it.second <= limit }
            .sortedWith(compareBy({ it.second }, { it.first.label.lowercase() }))
            .map { it.first }.distinctBy { it.packageName }.take(3)
    }

    /** Lower case, no accents, only letters and digits. */
    internal fun key(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).filter { it.isLetterOrDigit() }.lowercase()
}
