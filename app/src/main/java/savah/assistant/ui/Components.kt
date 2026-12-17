package savah.assistant.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import savah.assistant.core.Tokens
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import savah.assistant.core.Core
import savah.assistant.core.Engine
import savah.assistant.core.Haptic
import savah.assistant.core.Haptics
import savah.assistant.core.EngineStatus
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import savah.assistant.core.ThemeMode
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun rememberTick(periodMs: Long = 1000): Int {
    var t by remember { mutableIntStateOf(0) }
    LaunchedEffect(periodMs) { while (true) { delay(periodMs); t++ } }
    // Coming back from Android's settings (where permissions are changed) refreshes at once instead of waiting for the next tick.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) t++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    return t
}

@Composable
fun themeMode(): ThemeMode = Core.theme.collectAsState().value

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
    )
}

/** A grouped block of rows. Rows are separated by hairlines, not by nested cards. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) { Column(content = content) }
}

@Composable
fun RowDivider() { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), modifier = Modifier.padding(horizontal = 16.dp)) }

@Composable
fun ListRow(
    title: String, subtitle: String? = null, icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null
) {
    val m = if (onClick != null && enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Row(
        m.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        } else if (icon != null) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
                Icon(icon, null, tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // No chevron: the row's ripple and its subtitle already say it opens something, as in Android's own Settings.
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    ListRow(
        title, subtitle, enabled = enabled,
        trailing = { AvSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
        onClick = { Haptics.play(ctx, Haptic.TICK); onChange(!checked) }
    )
}

@Composable
fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onFinished: (() -> Unit)? = null, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, onValueChangeFinished = onFinished)
    }
}

@Composable
fun StatusChip(text: String, color: Color) {
    Row(
        Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp), shape = CircleShape) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp), shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DangerButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = modifier.heightIn(min = 48.dp), shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, maxLines = 1)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, actionLabel: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (actionLabel != null && onAction != null) { Spacer(Modifier.height(20.dp)); FilledTonalButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(actionLabel, maxLines = 1) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    // Top-level screens (no back arrow) get a larger title; pages you drill into keep the compact one.
    val long = onBack != null && title.length > 22
    // Titles use the title font (a little wider than the system font, so the sizes are a step smaller).
    val titleStyle = when {
        onBack == null -> MaterialTheme.typography.headlineMedium.copy(fontFamily = TitleFont, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 34.sp)
        long -> MaterialTheme.typography.titleLarge.copy(fontFamily = TitleFont, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 22.sp)
        else -> MaterialTheme.typography.titleLarge.copy(fontFamily = TitleFont, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp)
    }
    TopAppBar(
        title = { Text(title, style = titleStyle, maxLines = if (long) 2 else 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, titleContentColor = MaterialTheme.colorScheme.onBackground)
    )
}

/** Top bar whose title is any content, for example an editable name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvTopBarCustom(title: @Composable () -> Unit, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = title,
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, titleContentColor = MaterialTheme.colorScheme.onBackground)
    )
}

fun fmtTime(t: Long): String =
    if (t <= 0L) "" else SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(Date(t))

fun fmtDate(t: Long): String = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(Date(t))

fun fmtSize(b: Long): String = when {
    b >= 1_000_000_000L -> "%.2f GB".format(b / 1_000_000_000.0)
    b >= 1_000_000L -> "%.1f MB".format(b / 1_000_000.0)
    b >= 1_000L -> "${b / 1000} KB"
    else -> "$b B"
}

fun fmtDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}


/**
 * Switch with a clearly readable OFF state. The Material default draws the off thumb and border in the
 * theme's hairline colour, which on dark themes looks disabled. Here off uses the muted text colour.
 */
@Composable
fun AvSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val tap: ((Boolean) -> Unit)? = onCheckedChange?.let { cb -> { v: Boolean -> Haptics.play(ctx, Haptic.TICK); cb(v) } }
    Switch(
        checked = checked, onCheckedChange = tap, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = cs.onPrimary, checkedTrackColor = cs.primary, checkedBorderColor = cs.primary,
            checkedIconColor = cs.primary,
            uncheckedThumbColor = cs.onSurfaceVariant, uncheckedTrackColor = cs.surfaceContainerHighest,
            uncheckedBorderColor = cs.onSurfaceVariant, uncheckedIconColor = cs.surfaceContainerHighest,
            disabledCheckedThumbColor = cs.onPrimary.copy(alpha = 0.6f), disabledCheckedTrackColor = cs.primary.copy(alpha = 0.35f),
            disabledCheckedBorderColor = Color.Transparent,
            disabledUncheckedThumbColor = cs.onSurfaceVariant.copy(alpha = 0.45f), disabledUncheckedTrackColor = cs.surfaceContainerHighest.copy(alpha = 0.5f),
            disabledUncheckedBorderColor = cs.onSurfaceVariant.copy(alpha = 0.3f)
        )
    )
}

/** Lets any screen open the Help page at a topic, e.g. LocalOpenHelp.current("schedules"). Provided by SavahApp. */
val LocalOpenHelp = staticCompositionLocalOf<(String?) -> Unit> { {} }

/** A quiet one-line link to the matching Help topic. Long explanations live in Help, not on the screen itself. */
@Composable
fun HelpLink(topic: String, label: String = "How this works", modifier: Modifier = Modifier) {
    val open = LocalOpenHelp.current
    Row(
        modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { open(topic) }.padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.HelpOutline, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** Small muted explanatory line under a group. Keep these to a few words; anything longer belongs in Help. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp))
}

/**
 * Shown on a feature page only while its engine is not ready. Engine switches live in the Permission Centre,
 * so this is the one place a page mentions an engine, and its button raises the permission sheet.
 */
@Composable
fun EngineHint(engine: Engine, message: String, action: String = "Turn on", modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val tick = rememberTick(1500)
    val on by Core.appOn.collectAsState()
    val ready = remember(tick, on) { on && Core.status(ctx, engine) == EngineStatus.ENABLED }
    if (ready) return
    Surface(modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (on) message else "Savah is paused. Switch it on in the menu.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            if (on) {
                Spacer(Modifier.width(12.dp))
                Button(onClick = { savah.assistant.ui.EngineControl.ensure(ctx, engine, message) }, shape = CircleShape) { Text(action, maxLines = 1) }
            }
        }
    }
}

/** A tappable card with an icon, used for actions that deserve more weight than a list row. */
@Composable
fun ActionCard(
    icon: ImageVector, title: String, body: String, buttonText: String, danger: Boolean = false, onClick: () -> Unit
) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(Modifier.fillMaxWidth().padding(bottom = 10.dp), shape = RoundedCornerShape(20.dp),
        color = if (danger) MaterialTheme.colorScheme.error.copy(alpha = 0.10f).compositeOver(MaterialTheme.colorScheme.surfaceContainer) else MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), Alignment.Center) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (danger) DangerButton(buttonText, Modifier.fillMaxWidth(), onClick = onClick)
            else SecondaryButton(buttonText, Modifier.fillMaxWidth(), onClick = onClick)
        }
    }
}

// ======================================================================================================
// Tappable tonal surface: a flat fill, no gradient and no outline. Feedback is the system ripple.
// Built only from theme colours, so it follows AMOLED, Dark and Light on its own.
// ======================================================================================================

/**
 * A tappable tonal surface. [container] overrides the fill; [tint] (the red Stop recording tile) washes the fill with a colour.
 * Padding is left to the caller so it can hold anything.
 */
@Composable
fun Modifier.avCardButton(
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color? = null,
    enabled: Boolean = true,
    role: Role = Role.Button,
    container: Color? = null,
    onClick: () -> Unit
): Modifier {
    val cs = MaterialTheme.colorScheme
    val base = container ?: cs.surfaceContainer
    val fill = if (tint == null) base else tint.copy(alpha = 0.14f).compositeOver(base)
    return this
        .clip(shape)
        .background(fill)
        .clickable(enabled = enabled, role = role, onClick = onClick)
}

/** A round icon badge: the icon keeps its colour and the badge is a faint wash of it. */
@Composable
fun IconTile(icon: ImageVector, tint: Color, enabled: Boolean = true, size: Dp = 44.dp) {
    val c = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.14f)), Alignment.Center) {
        Icon(icon, null, tint = c, modifier = Modifier.size(size * 0.5f))
    }
}


/** Tab with a clear selected state: accent when selected, muted when not. Material's default paints every tab in the accent. */
@Composable
fun AvTab(selected: Boolean, onClick: () -> Unit, text: @Composable () -> Unit) {
    Tab(
        selected = selected, onClick = onClick, text = text,
        selectedContentColor = MaterialTheme.colorScheme.primary,
        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
