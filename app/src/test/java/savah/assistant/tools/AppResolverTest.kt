package savah.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 1.2: how a typed name becomes one app, or a clear "no" or "which one?". */
class AppResolverTest {
    private val apps = FakeLauncher.DEFAULT_APPS
    private fun found(q: String) = (AppResolver.resolve(q, apps) as AppMatch.Found).app.packageName

    @Test fun exactLabelIgnoresCaseAndSpaces() {
        assertEquals("com.android.chrome", found("Chrome"))
        assertEquals("com.android.chrome", found("  chrome  "))
        assertEquals("com.google.android.apps.maps", found("googlemaps"))
        assertEquals("com.google.android.apps.maps", found("GOOGLE   MAPS"))
    }
    @Test fun accentsDoNotMatter() {
        assertEquals("org.example.cafenotes", found("cafe notes"))
        assertEquals("org.example.cafenotes", found("Café Notes"))
    }
    @Test fun packageNameWorksEvenForDuplicateLabels() {
        assertEquals("com.android.documentsui", found("com.android.documentsui"))
        assertEquals("com.android.documentsui", found("COM.ANDROID.DOCUMENTSUI"))
    }
    @Test fun startOfTheNameIsEnoughWhenItIsOnlyOneApp() {
        assertEquals("com.android.chrome", found("chro"))
        assertEquals("com.android.settings", found("sett"))
    }
    @Test fun middleOfTheNameWorksWhenNothingStartsWithIt() {
        assertEquals("com.google.android.apps.maps", found("maps"))
    }
    @Test fun twoAppsWithTheSameNameAreAmbiguousAndNothingIsPicked() {
        val m = AppResolver.resolve("Files", apps) as AppMatch.Ambiguous
        assertEquals(setOf("com.google.android.apps.nbu.files", "com.android.documentsui"), m.apps.map { it.packageName }.toSet())
    }
    @Test fun aShortStartThatFitsSeveralAppsIsAmbiguous() {
        val m = AppResolver.resolve("ca", apps) as AppMatch.Ambiguous
        assertTrue(m.apps.map { it.label }.containsAll(listOf("Calculator", "Camera", "Café Notes")))
    }
    @Test fun anExactLabelBeatsALongerLabelThatStartsTheSame() {
        val list = listOf(AppEntry("Maps", "a.maps"), AppEntry("Maps Go", "b.mapsgo"))
        assertEquals("a.maps", (AppResolver.resolve("maps", list) as AppMatch.Found).app.packageName)
    }
    @Test fun oneLetterNeverMatchesByPartOfName() {
        assertTrue(AppResolver.resolve("c", apps) is AppMatch.NotFound)
    }
    @Test fun nothingFitsGivesNotFoundWithSuggestionsForTypos() {
        val m = AppResolver.resolve("chrmoe", apps) as AppMatch.NotFound
        assertEquals("Chrome", m.suggestions.first().label)
        val m2 = AppResolver.resolve("calculater", apps) as AppMatch.NotFound
        assertEquals("Calculator", m2.suggestions.first().label)
    }
    @Test fun nonsenseGivesNoSuggestions() {
        assertEquals(emptyList<AppEntry>(), (AppResolver.resolve("zzzzzzzz", apps) as AppMatch.NotFound).suggestions)
    }
    @Test fun blankAndSymbolOnlyTextIsNotFound() {
        assertTrue(AppResolver.resolve("   ", apps) is AppMatch.NotFound)
        assertTrue(AppResolver.resolve("!!!", apps) is AppMatch.NotFound)
    }
    @Test fun anEmptyPhoneIsNotFound() {
        assertTrue(AppResolver.resolve("chrome", emptyList()) is AppMatch.NotFound)
    }
    @Test fun aListedAmbiguityIsCapped() {
        val many = (1..20).map { AppEntry("Game $it", "g.$it") }
        assertEquals(AppResolver.MAX_LISTED, (AppResolver.resolve("game", many) as AppMatch.Ambiguous).apps.size)
    }
}
