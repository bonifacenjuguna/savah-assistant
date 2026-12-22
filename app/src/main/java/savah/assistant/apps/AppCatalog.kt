package savah.assistant.apps

/** Where an app comes from. Background means a system part with no icon of its own. */
enum class AppKind(val label: String) { YOURS("Your apps"), SYSTEM("System apps"), BACKGROUND("Background services") }

enum class AppFilter(val label: String) { ALL("All"), YOURS("Yours"), SYSTEM("System"), BACKGROUND("Background"), OFF("Off") }

enum class AppSort(val label: String) { NAME("Name A-Z"), NAME_REVERSE("Name Z-A"), NEWEST("Newest installed"), UPDATED("Recently updated") }

enum class AppGrouping(val label: String) { KIND("By type"), CATEGORY("By category") }

data class CatalogApp(
    val pkg: String, val label: String, val kind: AppKind, val category: String = OTHER,
    val installed: Long = 0, val updated: Long = 0
) {
    companion object { const val OTHER = "Other" }
}

/** The rules of the Supported Apps list. Plain Kotlin, so they are unit tested. */
object AppCatalog {
    /** Every app is supported until the person turns it off. [known] remembers which apps have been offered already. */
    data class Selection(val selected: Set<String>, val known: Set<String>)

    /** Turns on the apps never seen before. An app that was turned off is known, so it stays off. */
    fun include(current: Selection, installed: Collection<String>): Selection {
        val fresh = installed.filter { it !in current.known }
        if (fresh.isEmpty()) return current
        return Selection(current.selected + fresh, current.known + fresh)
    }

    fun show(apps: List<CatalogApp>, query: String, filter: AppFilter, selected: Set<String>, sort: AppSort): List<CatalogApp> {
        val q = query.trim()
        val found = apps.filter { a ->
            (q.isEmpty() || a.label.contains(q, true) || a.pkg.contains(q, true)) && matches(a, filter, selected)
        }
        val byName = compareBy<CatalogApp>({ it.label.lowercase() }, { it.pkg })
        return found.sortedWith(
            when (sort) {
                AppSort.NAME -> byName
                AppSort.NAME_REVERSE -> byName.reversed()
                AppSort.NEWEST -> compareByDescending<CatalogApp> { it.installed }.then(byName)
                AppSort.UPDATED -> compareByDescending<CatalogApp> { it.updated }.then(byName)
            }
        )
    }

    fun matches(a: CatalogApp, filter: AppFilter, selected: Set<String>): Boolean = when (filter) {
        AppFilter.ALL -> true
        AppFilter.YOURS -> a.kind == AppKind.YOURS
        AppFilter.SYSTEM -> a.kind == AppKind.SYSTEM
        AppFilter.BACKGROUND -> a.kind == AppKind.BACKGROUND
        AppFilter.OFF -> a.pkg !in selected
    }

    /** Sections in a fixed order; "Other" is always last. The order inside a section is the order given. */
    fun sections(apps: List<CatalogApp>, grouping: AppGrouping): List<Pair<String, List<CatalogApp>>> = when (grouping) {
        AppGrouping.KIND -> AppKind.entries.mapNotNull { k -> apps.filter { it.kind == k }.takeIf { it.isNotEmpty() }?.let { k.label to it } }
        AppGrouping.CATEGORY -> apps.groupBy { it.category }.toList()
            .sortedWith(compareBy({ it.first == CatalogApp.OTHER }, { it.first }))
    }
}
