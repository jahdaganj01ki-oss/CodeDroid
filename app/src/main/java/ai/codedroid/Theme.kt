package ai.codedroid

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.codedroid.data.AppSettings
import ai.codedroid.data.ThemeMode

private fun schemeFromAccent(accent: Color, dark: Boolean, amoled: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val onAccent = if (accent.luminance() > 0.5f) Color.Black else Color.White
    val background = when {
        amoled -> Color.Black
        dark -> lerp(Color(0xFF0B0B10), accent, 0.06f)
        else -> lerp(Color(0xFFFAFAFC), accent, 0.04f)
    }
    val surface = when {
        amoled -> Color(0xFF0A0A0A)
        dark -> lerp(Color(0xFF17171F), accent, 0.08f)
        else -> Color.White
    }
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = lerp(surface, accent, if (dark) 0.35f else 0.22f),
        onPrimaryContainer = if (dark) Color.White else lerp(Color.Black, accent, 0.35f),
        secondary = lerp(accent, if (dark) Color.White else Color.Black, 0.25f),
        tertiary = lerp(accent, Color(0xFF00E5FF), 0.45f),
        background = background,
        onBackground = if (dark) Color(0xFFF2F2F7) else Color(0xFF14141A),
        surface = surface,
        onSurface = if (dark) Color(0xFFF2F2F7) else Color(0xFF14141A),
        surfaceVariant = lerp(surface, accent, if (dark) 0.14f else 0.08f),
        onSurfaceVariant = if (dark) Color(0xFFB9B9C7) else Color(0xFF4A4A55),
        outline = lerp(surface, accent, 0.35f)
    )
}

private fun Color.luminance(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
fun CodeDroidTheme(
    settings: AppSettings = AppSettings(),
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val context = LocalContext.current
    val colorScheme = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (settings.themeMode == ThemeMode.AMOLED) {
            dynamic.copy(background = Color.Black, surface = Color(0xFF0A0A0A))
        } else dynamic
    } else {
        schemeFromAccent(
            accent = Color(settings.accentArgb.toInt()),
            dark = dark,
            amoled = settings.themeMode == ThemeMode.AMOLED
        )
    }
    val corner = settings.cornerDp.coerceIn(0, 36).dp
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(corner / 3),
        small = RoundedCornerShape(corner / 2),
        medium = RoundedCornerShape(corner),
        large = RoundedCornerShape(corner + 6.dp),
        extraLarge = RoundedCornerShape(corner + 14.dp)
    )
    val scale = settings.fontScalePct.coerceIn(80, 130) / 100f
    val base = Typography()
    val typography = Typography(
        headlineMedium = base.headlineMedium.copy(fontSize = 28.sp * scale),
        titleLarge = base.titleLarge.copy(fontSize = 22.sp * scale),
        titleMedium = base.titleMedium.copy(fontSize = 16.sp * scale),
        titleSmall = base.titleSmall.copy(fontSize = 14.sp * scale),
        bodyLarge = base.bodyLarge.copy(fontSize = 16.sp * scale),
        bodyMedium = base.bodyMedium.copy(fontSize = 14.sp * scale),
        bodySmall = base.bodySmall.copy(fontSize = 12.sp * scale),
        labelLarge = base.labelLarge.copy(fontSize = 14.sp * scale)
    )
    MaterialTheme(
        colorScheme = colorScheme,
        shapes = shapes,
        typography = typography,
        content = content
    )
}
