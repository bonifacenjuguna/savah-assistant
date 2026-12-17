package savah.assistant.ui

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import savah.assistant.core.Core

/** Settings > Keep Savah running: the battery setting that stops Android from cutting off the overlay, schedules and triggers. */
@Composable
fun ReliabilityScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tick = rememberTick(1500)
    val unrestricted = remember(tick) { (ctx.getSystemService(android.content.Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName) }
    val mode = themeMode()
    Column(Modifier.fillMaxSize()) {
        AvTopBar("Keep Savah running", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(8.dp))
            Group {
                ListRow("Battery optimisation", if (unrestricted) "Savah is not restricted" else "Android may stop Savah in the background",
                    Icons.Outlined.BatteryChargingFull,
                    trailing = { StatusChip(if (unrestricted) "Good" else "Restricted", if (unrestricted) Semantic.ok(mode) else Semantic.warn(mode)) })
                RowDivider()
                ListRow("Open battery settings", "Find Savah in the list and choose Don't optimise", Icons.Outlined.Settings, onClick = {
                    val i = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { ctx.startActivity(i) }.onFailure { Toast.makeText(ctx, "Open Settings, Apps, Savah, Battery.", Toast.LENGTH_LONG).show() }
                })
                RowDivider()
                ListRow("Open Savah's app settings", "Battery, permissions and notifications for Savah", Icons.Outlined.Info, onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                })
            }
            HelpLink("running", "Why Savah needs to keep running")
            SectionHeader("If flows still stop by themselves")
            Group {
                ListRow("Allow background activity", "Choose Unrestricted if your phone offers it")
                RowDivider()
                ListRow("Allow auto-start", "Often under Security, Battery or App launch")
                RowDivider()
                ListRow("Lock Savah in Recents", "Long-press Savah in the app switcher")
            }
                        Spacer(Modifier.height(24.dp))
        }
    }
}
