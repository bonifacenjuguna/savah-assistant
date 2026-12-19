package savah.assistant.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The text part of the Accessibility keeper: add Savah's service to the stored list without losing or doubling anything. */
class AccessibilityKeeperTest {
    private val me = "savah.assistant/savah.assistant.accessibility.SavahAccessibilityService"
    private val other = "com.example.clicker/com.example.clicker.ClickService"

    @Test fun anEmptyListBecomesJustSavah() {
        assertEquals(me, AccessibilityKeeper.withService(null, me))
        assertEquals(me, AccessibilityKeeper.withService("", me))
        assertEquals(me, AccessibilityKeeper.withService("null", me))
    }
    @Test fun otherServicesAreKept() {
        assertEquals("$other:$me", AccessibilityKeeper.withService(other, me))
    }
    @Test fun savahIsNeverAddedTwice() {
        assertEquals("$other:$me", AccessibilityKeeper.withService("$other:$me", me))
        assertEquals(me, AccessibilityKeeper.withService(me, me))
    }
    @Test fun theShortFormCountsAsTheSameService() {
        val short = "savah.assistant/.accessibility.SavahAccessibilityService"
        assertTrue(AccessibilityKeeper.sameService(short, me))
        assertEquals(short, AccessibilityKeeper.withService(short, me))
    }
    @Test fun capitalsDoNotMatter() {
        assertEquals(me.uppercase(), AccessibilityKeeper.withService(me.uppercase(), me))
    }
    @Test fun anotherAppsServiceWithTheSameClassNameIsNotSavah() {
        assertFalse(AccessibilityKeeper.sameService("com.other/savah.assistant.accessibility.SavahAccessibilityService", me))
    }
    @Test fun strayColonsAndSpacesAreCleanedUp() {
        assertEquals("$other:$me", AccessibilityKeeper.withService(":$other: :", me))
    }
}
