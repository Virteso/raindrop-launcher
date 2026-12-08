package com.infesto.raindrop.ui.theme

import android.os.Build
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import com.infesto.raindrop.data.models.ThemeColor
import com.infesto.raindrop.data.models.ThemeSettings

/** Whether wallpaper (Material You) colors are available on this device. */
val supportsWallpaperColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Launcher-specific colors on top of the Material color scheme. */
@Immutable
data class LauncherColors(
    /** Drawn behind the app list, search results and settings; transparent when turned off. */
    val listBackground: Color
)

val LocalLauncherColors = staticCompositionLocalOf { LauncherColors(listBackground = Color.Transparent) }

/** The launcher is always dark; [settings] only pick its colors. */
@Composable
fun LauncherTheme(settings: ThemeSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colorScheme = when (settings.color) {
        // Wallpaper colors need Android 12; older versions fall back to the default colors.
        // The version check is inline (not via supportsWallpaperColors) so lint sees the API guard.
        ThemeColor.WALLPAPER ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(context)
            else darkColorScheme()
        ThemeColor.CUSTOM -> remember(settings.hue, settings.saturation, settings.lightness) {
            customColorScheme(settings.hue, settings.saturation, settings.lightness)
        }
        ThemeColor.DEFAULT -> darkColorScheme()
    }
    val launcherColors = remember(settings.listBackground) {
        LauncherColors(listBackground = Color.Black.copy(alpha = settings.listBackground))
    }
    MaterialTheme(colorScheme = colorScheme) {
        // Everything is drawn on transparent surfaces (over the wallpaper), which don't set a content
        // color themselves: set the theme's (whitish) text color here so all text uses it
        CompositionLocalProvider(
            LocalLauncherColors provides launcherColors,
            LocalContentColor provides colorScheme.onBackground,
            content = content
        )
    }
}

/**
 * A dark color scheme around a single HSL color, built from lightness steps that roughly follow
 * Material's tonal roles (no color library needed). The accent follows the chosen lightness but is
 * kept light enough to read; neutrals get a faint tint of the hue, like Material You.
 */
private fun customColorScheme(hue: Float, saturation: Float, lightness: Float): ColorScheme {
    fun accent(l: Float) = Color.hsl(hue, saturation, l)
    fun muted(l: Float) = Color.hsl(hue, saturation * 0.4f, l)
    fun neutral(l: Float) = Color.hsl(hue, saturation * 0.12f, l)

    val primary = lightness.coerceIn(0.65f, 0.9f)
    return darkColorScheme(
        primary = accent(primary), onPrimary = accent(0.15f),
        primaryContainer = accent(0.28f), onPrimaryContainer = accent(0.90f),
        secondary = muted(0.80f), onSecondary = muted(0.20f),
        secondaryContainer = muted(0.30f), onSecondaryContainer = muted(0.90f),
        background = neutral(0.06f), onBackground = neutral(0.92f),
        surface = neutral(0.06f), onSurface = neutral(0.92f),
        surfaceVariant = neutral(0.30f), onSurfaceVariant = neutral(0.80f),
        surfaceContainerLowest = neutral(0.04f), surfaceContainerLow = neutral(0.10f),
        surfaceContainer = neutral(0.12f), surfaceContainerHigh = neutral(0.17f),
        surfaceContainerHighest = neutral(0.22f),
        outline = neutral(0.55f), outlineVariant = neutral(0.30f)
    )
}

/** "#RRGGBB" for an HSL color. */
fun hslToHex(hue: Float, saturation: Float, lightness: Float): String =
    "#%06X".format(Color.hsl(hue, saturation, lightness).toArgb() and 0xFFFFFF)

/** HSL (hue, saturation, lightness) of a "#RRGGBB" / "RRGGBB" string, or null if it isn't one. */
fun hexToHsl(hex: String): FloatArray? {
    val digits = hex.trim().removePrefix("#")
    if (digits.length != 6) return null
    val rgb = digits.toIntOrNull(16) ?: return null
    return FloatArray(3).also { ColorUtils.colorToHSL(rgb or 0xFF000000.toInt(), it) }
}
