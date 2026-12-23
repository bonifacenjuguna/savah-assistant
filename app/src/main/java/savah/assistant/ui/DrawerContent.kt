package savah.assistant.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import savah.assistant.R
import savah.assistant.core.*

/**
 * Everything the menu offers, grouped by what the person is trying to do. A group is a heading and its pages.
 * Home, Automate, Overlay and Settings are the bottom tabs, so they are not repeated here.
 */
private val menuGroups: List<Pair<String, List<Dest>>> = listOf(
    "Plan" to listOf(Dest.TODAY, Dest.TASKS, Dest.NOTES, Dest.LISTS, Dest.REMINDERS),
    "Voice" to listOf(Dest.VOICE_CONTROL, Dest.PHRASES, Dest.DICTIONARY, Dest.VOICE, Dest.LEARNING),
    "Automate" to listOf(Dest.TEMPLATES, Dest.VARIABLES, Dest.SCRIPTS, Dest.SCHEDULES, Dest.NOTIFICATIONS, Dest.ANALYSIS),
    "Capture and inspect" to listOf(Dest.CAPTURE, Dest.INSPECTOR, Dest.ACTIVITY),
    "Your data and safety" to listOf(Dest.PERMISSIONS, Dest.PRIVILEGE, Dest.BACKUP),
    "More" to listOf(Dest.TOOLBOX, Dest.BENCHMARK, Dest.DEVELOPER, Dest.HELP)
)

/** Side menu: compact, logo and version on top, About last as a button. */
@Composable
fun AppDrawer(onGo: (Dest) -> Unit) {
    val ctx = LocalContext.current
    val mode = themeMode()
    val tick = rememberTick(1500)
    val attention = remember(tick) {
        Engine.entries.count { e -> Core.store.engineEnabled(e) && Core.status(ctx, e) == EngineStatus.AUTH_REQUIRED }
    }

    ModalDrawerSheet(
        modifier = Modifier.fillMaxWidth(0.74f).widthIn(max = 300.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        // The whole menu scrolls as one page: title, master switch, pages and About. Nothing is pinned.
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Row(Modifier.padding(start = 12.dp, top = 22.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
                    Image(painterResource(R.drawable.ic_logo), null, Modifier.size(26.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Savah", style = MaterialTheme.typography.titleMedium)
                    Text("Version ${appVersionName(ctx)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            AppPowerCard()
            Spacer(Modifier.height(6.dp))

            Column {
                menuGroups.forEachIndexed { gi, (title, pages) ->
                    Text(
                        title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = if (gi == 0) 8.dp else 20.dp, bottom = 6.dp)
                    )
                    pages.forEach { d ->
                        NavigationDrawerItem(
                            label = { Text(menuTitle(d), style = MaterialTheme.typography.bodyMedium) },
                            icon = { Icon(d.icon, null, Modifier.size(22.dp)) },
                            selected = false,
                            onClick = { onGo(d) },
                            badge = { if (d == Dest.PERMISSIONS && attention > 0) StatusChip("$attention", Semantic.warn(mode)) },
                            colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
                            shape = CircleShape,
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
            }

            // About closes the menu as a button of its own.
            FilledTonalButton(
                onClick = { onGo(Dest.ABOUT) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp).heightIn(min = 46.dp),
                shape = CircleShape
            ) {
                Icon(Icons.Outlined.Info, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("About")
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

/**
 * The master switch: one tap pauses or resumes everything. On by default. Paused turns red, so it never looks switched off
 * for good. A chunky two-line tile (badge with a soft halo, status, full-size switch) rather than a thin strip, so it reads
 * as the one big control of the menu and is easy to hit.
 */
@Composable
private fun AppPowerCard() {
    val ctx = LocalContext.current
    val on by Core.appOn.collectAsState()
    val scheme = MaterialTheme.colorScheme
    val base = scheme.surfaceContainerLow
    val bg by animateColorAsState(if (on) scheme.primaryContainer else AvoRed.copy(alpha = 0.16f).compositeOver(base), label = "powerBg")
    val badge by animateColorAsState(if (on) scheme.primary else AvoRed, label = "powerBadge")
    val shape = RoundedCornerShape(22.dp)
    // One place for the tap, so the row and the switch feel the same: a click when it comes on, a firmer one when it pauses.
    val flip = { to: Boolean ->
        Haptics.play(ctx, if (to) Haptic.CLICK else Haptic.HEAVY)
        EngineControl.setAppOn(ctx, to)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(shape).background(bg)
            .clickable { flip(!on) }
            .heightIn(min = 58.dp)
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Badge with a soft halo ring in its own colour.
        Box(Modifier.size(38.dp).clip(CircleShape).background(badge.copy(alpha = 0.18f)), Alignment.Center) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(badge), Alignment.Center) {
                Icon(Icons.Outlined.PowerSettingsNew, null, Modifier.size(17.dp), tint = if (on) scheme.onPrimary else Color.White)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (on) "Active" else "Paused", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                color = if (on) scheme.onPrimaryContainer else AvoRed, maxLines = 1)
            Text(if (on) "Everything is running" else "Tap to resume", style = MaterialTheme.typography.labelSmall,
                color = if (on) scheme.onPrimaryContainer.copy(alpha = 0.7f) else scheme.onSurfaceVariant, maxLines = 2)
        }
        // The Material switch is a fixed 52 x 32 dp. It is drawn at 72% inside a slot of that size, so the row really shrinks.
        Box(Modifier.size(width = 40.dp, height = 26.dp), Alignment.Center) {
            Switch(
                checked = on, onCheckedChange = { flip(it) },
                modifier = Modifier.requiredSize(52.dp, 32.dp).scale(0.72f),
                colors = SwitchDefaults.colors(
                    uncheckedTrackColor = AvoRed, uncheckedBorderColor = AvoRed, uncheckedThumbColor = Color.White
                )
            )
        }
    }
}

private fun menuTitle(d: Dest) = when (d) {
    Dest.ACTIVITY -> "Activity and History"
    Dest.PERMISSIONS -> "Permission Centre"
    else -> d.title
}
