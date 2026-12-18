package savah.assistant.permissions

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PrivilegeReportTest {
    private fun item(tier: Int, label: String, state: PrivState, fix: String? = null) =
        PrivilegeItem(tier, label, "detail", state, fix)

    @Test fun `only missing items count as missing`() {
        val items = listOf(
            item(1, "A", PrivState.GRANTED), item(1, "B", PrivState.MISSING, "adb b"),
            item(3, "Shizuku", PrivState.PLANNED), item(4, "Owner", PrivState.OPTIONAL)
        )
        assertEquals(listOf("B"), PrivilegeReport.missing(items).map { it.label })
    }

    @Test fun `optional and planned items never count against the headline`() {
        val items = listOf(item(1, "A", PrivState.GRANTED), item(3, "S", PrivState.PLANNED), item(4, "O", PrivState.OPTIONAL))
        assertEquals("All 1 privilege granted", PrivilegeReport.headline(items))
    }

    @Test fun `headline counts granted against required`() {
        val items = listOf(item(1, "A", PrivState.GRANTED), item(1, "B", PrivState.MISSING), item(1, "C", PrivState.GRANTED))
        assertEquals("2 of 3 privileges granted", PrivilegeReport.headline(items))
    }

    @Test fun `fix commands list missing items once each`() {
        val items = listOf(
            item(1, "A", PrivState.MISSING, "adb one"), item(1, "B", PrivState.MISSING, "adb one"),
            item(1, "C", PrivState.MISSING, "adb two"), item(1, "D", PrivState.GRANTED, "adb never")
        )
        assertEquals("adb one\nadb two", PrivilegeReport.fixCommands(items))
    }

    @Test fun `report text groups by tier in order`() {
        val text = PrivilegeReport.toText(listOf(item(2, "X", PrivState.GRANTED), item(0, "Y", PrivState.MISSING)), "t")
        assertTrue(text.indexOf("Tier 0") in 0 until text.indexOf("Tier 2"))
        assertTrue(text.contains("[FAIL] Y"))
        assertTrue(text.contains("[ OK ] X"))
    }

    /** The ADB scripts depend on these exact names (PROJECT_SPEC section 1b). A rename must update the scripts in the same commit. */
    @Test fun `scripts name the same package and components as the app`() {
        assertEquals("savah.assistant", PrivilegeStatus.EXPECTED_PACKAGE)
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "scripts/setup_adb.ps1").isFile }
        if (root == null) return   // run from an unusual folder: nothing to compare
        for (name in listOf("setup_adb.ps1", "setup_adb.sh")) {
            val text = File(root, "scripts/$name").readText()
            assertTrue("$name package", text.contains("savah.assistant"))
            assertTrue("$name listener", text.contains("savah.assistant.notifrules.SavahNotificationListener"))
            assertTrue("$name accessibility", text.contains("savah.assistant.accessibility.SavahAccessibilityService"))
        }
    }
}
