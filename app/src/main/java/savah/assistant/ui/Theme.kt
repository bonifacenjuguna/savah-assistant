package savah.assistant.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import savah.assistant.R
import savah.assistant.core.ThemeMode
import savah.assistant.core.Tokens

fun Tokens.Set.c(argb: Int) = Color(argb)

/**
 * The lettering for screen titles in the top bar (Automation Studio, Overlay Studio, Settings...). It is one file,
 * res/font/title_font.ttf, so changing the font means replacing that file and nothing else. Today it is Poppins Medium (SIL OFL 1.1).
 */
val TitleFont = FontFamily(Font(R.font.title_font, FontWeight.Medium))

@Composable
fun SavahTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val t = Tokens.of(mode)
    val scheme = (if (t.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = Color(t.accent), onPrimary = Color(t.onAccent),
        // Tonal containers lean toward the accent, the way Material You tints them, instead of plain grey.
        primaryContainer = if (t.dark) lerp(Color(t.onAccent), Color(t.accent), 0.26f) else lerp(Color.White, Color(t.accent), 0.17f),
        onPrimaryContainer = if (t.dark) lerp(Color(t.accent), Color.White, 0.6f) else lerp(Color(t.accent), Color.Black, 0.55f),
        secondary = Color(t.accent), onSecondary = Color(t.onAccent),
        secondaryContainer = lerp(Color(t.raisedHigh), Color(t.accent), if (t.dark) 0.14f else 0.09f), onSecondaryContainer = Color(t.text),
        background = Color(t.bg), onBackground = Color(t.text),
        surface = Color(t.bg), onSurface = Color(t.text),
        surfaceVariant = lerp(Color(t.raised), Color(t.raisedHigh), 0.5f), onSurfaceVariant = Color(t.muted),
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = Color(t.bg), surfaceContainerLow = Color(t.surface),
        // Dark groups sit one step above the page so they read as surfaces; light groups are white on a grey page.
        surfaceContainer = if (t.dark) Color(t.raised) else Color(t.surface), surfaceContainerHigh = Color(t.raised),
        surfaceContainerHighest = Color(t.raisedHigh),
        outline = Color(t.stroke), outlineVariant = Color(t.stroke),
        error = Color(t.danger), onError = if (t.dark) Color(0xFF410002) else Color.White, errorContainer = lerp(Color(t.raised), Color(t.danger), if (t.dark) 0.20f else 0.12f), onErrorContainer = Color(t.danger),
        scrim = Color.Black
    )
    val base = FontFamily.Default
    val type = Typography(
        headlineMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Normal, fontSize = 28.sp, lineHeight = 36.sp),
        titleLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.Normal, fontSize = 22.sp, lineHeight = 28.sp),
        titleMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
        titleSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontFamily = base, fontSize = 16.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontFamily = base, fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontFamily = base, fontSize = 12.sp, lineHeight = 17.sp),
        labelLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
        labelMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
        labelSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp)
    )
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)
    )
    MaterialTheme(colorScheme = scheme, typography = type, shapes = shapes, content = content)
}

/** Semantic colours that Material's scheme has no slot for. */
/** A true red (not the theme's soft error tone): paused, recording. */
val AvoRed = Color(0xFFE5282F)

object Semantic {
    fun ok(mode: ThemeMode) = Color(Tokens.of(mode).ok)
    fun warn(mode: ThemeMode) = Color(Tokens.of(mode).warn)
    fun danger(mode: ThemeMode) = Color(Tokens.of(mode).danger)
}
