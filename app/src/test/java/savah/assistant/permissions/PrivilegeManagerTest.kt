package savah.assistant.permissions

import org.junit.Assert.*
import org.junit.Test

class PrivilegeManagerTest {
    private fun tap(vararg g: Grant) = PrivilegeManager.choose(Capability.TAP_AND_TYPE, g.toSet())

    @Test fun shizukuComesBeforeAccessibility() {
        val c = tap(Grant.ACCESSIBILITY, Grant.SHIZUKU)
        assertEquals(Mechanism.SHIZUKU, c.best)
        assertEquals("Via Shizuku, then Accessibility", c.text())
    }
    @Test fun accessibilityTakesOverWithoutShizuku() {
        assertEquals(Mechanism.ACCESSIBILITY, tap(Grant.ACCESSIBILITY).best)
    }
    @Test fun nothingAvailableSaysWhatIsNeeded() {
        assertNull(tap().best)
        assertEquals("Needs Shizuku or Accessibility", tap().text())
    }
    @Test fun openingAppsNeedsNothing() {
        assertEquals(Mechanism.STANDARD, PrivilegeManager.choose(Capability.OPEN_APPS, emptySet()).best)
    }
    @Test fun deviceOwnerComesFirstForSuspending() {
        val c = PrivilegeManager.choose(Capability.SUSPEND_APPS, setOf(Grant.SHIZUKU, Grant.DEVICE_OWNER))
        assertEquals(Mechanism.DEVICE_OWNER, c.best)
    }
    @Test fun everyCapabilityIsListed() {
        assertEquals(Capability.values().size, PrivilegeManager.all(emptySet()).size)
        assertTrue(PrivilegeManager.toText(emptySet()).contains("Read the screen: Needs Accessibility"))
    }
}
