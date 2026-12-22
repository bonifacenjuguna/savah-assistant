package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import savah.assistant.core.AppLog
import savah.assistant.permissions.PrivState
import savah.assistant.permissions.PrivilegeManager
import savah.assistant.permissions.PrivilegeItem
import savah.assistant.permissions.PrivilegeReport
import savah.assistant.permissions.PrivilegeStatus

/**
 * Roadmap Step 0.4: green or red for every privilege tier. It re-reads Android every 1.5 seconds and whenever the app
 * comes back to the front, so revoking a permission (for example `adb shell pm revoke`) turns its row red without a restart.
 */
@Composable
fun PrivilegeStatusScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val mode = themeMode()
    val tick = rememberTick(1500)
    val items = remember(tick) { PrivilegeStatus.collect(ctx) }
    val missing = PrivilegeReport.missing(items)
    val grants = remember(tick) { PrivilegeStatus.grants(ctx) }

    // Log a change so it shows up in the Dev Console too.
    var lastMissing by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(items) {
        val now = missing.map { it.label }
        if (lastMissing != null && lastMissing != now) AppLog.i("Privilege", "Missing now: ${now.ifEmpty { listOf("none") }.joinToString()}")
        lastMissing = now
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Privilege Status", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(8.dp))
            Group {
                ListRow(
                    PrivilegeReport.headline(items),
                    if (missing.isEmpty()) "Everything Savah needs right now is granted" else "${missing.size} missing. Tap a red row to copy its ADB command.",
                    Icons.Outlined.VerifiedUser,
                    trailing = { StatusChip(if (missing.isEmpty()) "Good" else "Missing", if (missing.isEmpty()) Semantic.ok(mode) else Semantic.danger(mode)) }
                )
            }

            SectionHeader("What Savah can do now")
            Group {
                PrivilegeManager.all(grants).forEachIndexed { i, choice ->
                    if (i > 0) RowDivider()
                    ListRow(
                        choice.capability.label, choice.text(), null,
                        trailing = {
                            if (choice.best != null) StatusChip("Ready", Semantic.ok(mode))
                            else StatusChip("Not yet", MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    )
                }
            }

            items.groupBy { it.tier }.toSortedMap().forEach { (tier, list) ->
                SectionHeader("Tier $tier  ·  ${PrivilegeReport.tierName(tier)}")
                Group {
                    list.forEachIndexed { i, entry ->
                        if (i > 0) RowDivider()
                        PrivilegeRow(entry, mode)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Copy report", Modifier.weight(1f), Icons.Outlined.ContentCopy) {
                    copyToClipboard(ctx, "Savah privileges", PrivilegeReport.toText(items, appVersionName(ctx)) + "\n" + PrivilegeManager.toText(grants), "Report copied")
                }
                SecondaryButton("Copy fixes", Modifier.weight(1f), Icons.Outlined.Terminal, enabled = missing.any { it.fix != null }) {
                    copyToClipboard(ctx, "Savah ADB fixes", PrivilegeReport.fixCommands(items), "ADB commands copied")
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Run scripts/setup_adb.ps1 -EnableAccessibility (Windows) or scripts/setup_adb.sh --enable-accessibility from your PC to grant tier 1 and 2 in one go.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PrivilegeRow(item: PrivilegeItem, mode: savah.assistant.core.ThemeMode) {
    val ctx = LocalContext.current
    val (text, color) = when (item.state) {
        PrivState.GRANTED -> "Granted" to Semantic.ok(mode)
        PrivState.MISSING -> "Missing" to Semantic.danger(mode)
        PrivState.OPTIONAL -> "Optional" to MaterialTheme.colorScheme.onSurfaceVariant
        PrivState.PLANNED -> "Planned" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    ListRow(
        item.label, item.detail, null,
        trailing = { StatusChip(text, color) },
        onClick = if (item.askShizuku) { { savah.assistant.shizuku.AndroidShell.askPermission() } }
            else item.fix?.takeIf { item.state == PrivState.MISSING }?.let { fix -> { copyToClipboard(ctx, "ADB command", fix, "ADB command copied") } }
    )
}
