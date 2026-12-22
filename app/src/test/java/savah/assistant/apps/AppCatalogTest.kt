package savah.assistant.apps

import org.junit.Assert.assertEquals
import org.junit.Test
import savah.assistant.backup.SettingsSchema

class AppCatalogTest {
    private val mail = CatalogApp("a.mail", "Mail", AppKind.YOURS, "Productivity", installed = 3, updated = 1)
    private val clock = CatalogApp("b.clock", "Clock", AppKind.SYSTEM, installed = 1, updated = 9)
    private val core = CatalogApp("android", "Android System", AppKind.BACKGROUND, installed = 2, updated = 2)
    private val all = listOf(mail, clock, core)

    private fun show(filter: AppFilter = AppFilter.ALL, sort: AppSort = AppSort.NAME, query: String = "", on: Set<String> = emptySet()) =
        AppCatalog.show(all, query, filter, on, sort).map { it.label }

    @Test fun `every app starts on`() {
        val s = AppCatalog.include(AppCatalog.Selection(emptySet(), emptySet()), listOf("a.mail", "android"))
        assertEquals(setOf("a.mail", "android"), s.selected)
    }

    @Test fun `an app turned off stays off and a new one is on`() {
        val s = AppCatalog.include(AppCatalog.Selection(emptySet(), setOf("a.mail")), listOf("a.mail", "b.clock"))
        assertEquals(setOf("b.clock"), s.selected)
        assertEquals(setOf("a.mail", "b.clock"), s.known)
    }

    @Test fun `sorting`() {
        assertEquals(listOf("Android System", "Clock", "Mail"), show())
        assertEquals(listOf("Mail", "Clock", "Android System"), show(sort = AppSort.NAME_REVERSE))
        assertEquals(listOf("Mail", "Android System", "Clock"), show(sort = AppSort.NEWEST))
        assertEquals(listOf("Clock", "Android System", "Mail"), show(sort = AppSort.UPDATED))
    }

    @Test fun `filters and search`() {
        assertEquals(listOf("Clock"), show(AppFilter.SYSTEM))
        assertEquals(listOf("Android System", "Mail"), show(AppFilter.OFF, on = setOf("b.clock")))
        assertEquals(listOf("Clock"), show(query = "b.cl"))
    }

    @Test fun `sections by type and by category with Other last`() {
        assertEquals(listOf("Your apps", "System apps", "Background services"), AppCatalog.sections(all, AppGrouping.KIND).map { it.first })
        assertEquals(listOf("Productivity", "Other"), AppCatalog.sections(all, AppGrouping.CATEGORY).map { it.first })
    }

    @Test fun `a backup keeps the package named android`() {
        assertEquals(setOf("android", "a.mail"), SettingsSchema.normalise("apps", setOf("android", "a.mail")))
    }
}
