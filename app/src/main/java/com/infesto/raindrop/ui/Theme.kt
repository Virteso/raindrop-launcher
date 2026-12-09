package com.infesto.raindrop.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.view.View
import com.infesto.raindrop.data.models.FontChoice
import com.infesto.raindrop.data.models.ListFont
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.ThemeColor
import com.infesto.raindrop.data.models.ThemeSettings
import com.infesto.raindrop.util.fontsDir
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** Whether wallpaper (Material You) colors are available on this device. */
val supportsWallpaperColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The (always dark) color roles used by the UI, named like Material's. ARGB ints. */
class Colors(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val onBackground: Int,
    val surface: Int,
    val surfaceVariant: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val surfaceContainerLow: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    /** Drawn behind the app list, search results and settings; transparent when turned off. */
    val listBackground: Int
)

fun withAlpha(color: Int, alpha: Float): Int = ((alpha * 255).roundToInt() shl 24) or (color and 0xFFFFFF)

fun colorsFor(context: Context, settings: ThemeSettings): Colors {
    val listBackground = withAlpha(Color.BLACK, settings.listBackground)
    return when (settings.color) {
        ThemeColor.WALLPAPER -> wallpaperColors(context, listBackground)
        ThemeColor.CUSTOM -> customColors(settings.hue, settings.saturation, settings.lightness, listBackground)
        ThemeColor.DEFAULT -> defaultColors(listBackground)
    }
}

/** Material's baseline dark scheme. */
private fun defaultColors(listBackground: Int) = Colors(
    primary = 0xFFD0BCFF.toInt(), onPrimary = 0xFF381E72.toInt(),
    primaryContainer = 0xFF4F378B.toInt(), onPrimaryContainer = 0xFFEADDFF.toInt(),
    secondary = 0xFFCCC2DC.toInt(), secondaryContainer = 0xFF4A4458.toInt(),
    onSecondaryContainer = 0xFFE8DEF8.toInt(),
    onBackground = 0xFFE6E0E9.toInt(), surface = 0xFF141218.toInt(),
    surfaceVariant = 0xFF49454F.toInt(), onSurfaceVariant = 0xFFCAC4D0.toInt(), outline = 0xFF938F99.toInt(),
    surfaceContainerLow = 0xFF1D1B20.toInt(), surfaceContainer = 0xFF211F26.toInt(),
    surfaceContainerHigh = 0xFF2B2930.toInt(),
    listBackground = listBackground
)

/** Material You colors from the system's wallpaper-based palettes (Android 12+; the default colors before). */
private fun wallpaperColors(context: Context, listBackground: Int): Colors {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return defaultColors(listBackground)
    fun c(id: Int) = context.getColor(id)
    return Colors(
        primary = c(android.R.color.system_accent1_200), onPrimary = c(android.R.color.system_accent1_800),
        primaryContainer = c(android.R.color.system_accent1_700),
        onPrimaryContainer = c(android.R.color.system_accent1_100),
        secondary = c(android.R.color.system_accent2_200),
        secondaryContainer = c(android.R.color.system_accent2_700),
        onSecondaryContainer = c(android.R.color.system_accent2_100),
        onBackground = c(android.R.color.system_neutral1_100), surface = c(android.R.color.system_neutral1_900),
        surfaceVariant = c(android.R.color.system_neutral2_700),
        onSurfaceVariant = c(android.R.color.system_neutral2_200), outline = c(android.R.color.system_neutral2_400),
        surfaceContainerLow = c(android.R.color.system_neutral1_900),
        surfaceContainer = c(android.R.color.system_neutral1_900),
        surfaceContainerHigh = c(android.R.color.system_neutral1_800),
        listBackground = listBackground
    )
}

/**
 * A dark scheme around a single HSL color, built from lightness steps that roughly follow
 * Material's tonal roles. The accent follows the chosen lightness but is kept light enough to read;
 * neutrals get a faint tint of the hue, like Material You.
 */
private fun customColors(hue: Float, saturation: Float, lightness: Float, listBackground: Int): Colors {
    fun accent(l: Float) = hsl(hue, saturation, l)
    fun muted(l: Float) = hsl(hue, saturation * 0.4f, l)
    fun neutral(l: Float) = hsl(hue, saturation * 0.12f, l)
    return Colors(
        primary = accent(lightness.coerceIn(0.65f, 0.9f)), onPrimary = accent(0.15f),
        primaryContainer = accent(0.28f), onPrimaryContainer = accent(0.90f),
        secondary = muted(0.80f), secondaryContainer = muted(0.30f), onSecondaryContainer = muted(0.90f),
        onBackground = neutral(0.92f), surface = neutral(0.06f),
        surfaceVariant = neutral(0.30f), onSurfaceVariant = neutral(0.80f), outline = neutral(0.55f),
        surfaceContainerLow = neutral(0.10f), surfaceContainer = neutral(0.12f),
        surfaceContainerHigh = neutral(0.17f),
        listBackground = listBackground
    )
}

/** ARGB color of hue (0-360), saturation and lightness (0-1). */
fun hsl(hue: Float, saturation: Float, lightness: Float): Int {
    val c = (1 - abs(2 * lightness - 1)) * saturation
    val h = (hue % 360f) / 60f
    val x = c * (1 - abs(h % 2 - 1))
    val m = lightness - c / 2
    val sector = h.toInt()
    // Per sector: red is c/x/0/0/x/c, green x/c/c/x/0/0, blue 0/0/x/c/c/x
    val r = when (sector) { 0, 5 -> c; 1, 4 -> x; else -> 0f }
    val g = when (sector) { 1, 2 -> c; 0, 3 -> x; else -> 0f }
    val b = when (sector) { 3, 4 -> c; 2, 5 -> x; else -> 0f }
    fun channel(v: Float) = ((v + m) * 255).roundToInt().coerceIn(0, 255)
    return Color.rgb(channel(r), channel(g), channel(b))
}

/** "#RRGGBB" for an HSL color. */
fun hslToHex(hue: Float, saturation: Float, lightness: Float): String =
    "#%06X".format(hsl(hue, saturation, lightness) and 0xFFFFFF)

/** HSL (hue, saturation, lightness) of a "#RRGGBB" / "RRGGBB" string, or null if it isn't one. */
fun hexToHsl(hex: String): FloatArray? {
    val digits = hex.trim().removePrefix("#")
    if (digits.length != 6) return null
    val rgb = digits.toIntOrNull(16) ?: return null
    val r = (rgb shr 16 and 0xFF) / 255f
    val g = (rgb shr 8 and 0xFF) / 255f
    val b = (rgb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2
    val d = max - min
    if (d == 0f) return floatArrayOf(0f, 0f, l)
    val s = d / (1 - abs(2 * l - 1))
    val h = when (max) {
        r -> 60 * (((g - b) / d) % 6)
        g -> 60 * ((b - r) / d + 2)
        else -> 60 * ((r - g) / d + 4)
    }
    return floatArrayOf((h + 360) % 360, s.coerceIn(0f, 1f), l)
}

/** Loaded fonts. Imported files never overwrite each other, so a file name always means the same font. */
object Fonts {
    private val files = HashMap<String, Typeface>()

    // The object is only created on first use, so no lazy is needed
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /** The typeface for this choice; falls back to the default if a font file is missing or broken. */
    fun get(context: Context, choice: FontChoice): Typeface = when (choice) {
        // The system caches these, so the same font always gives the same Typeface
        is FontChoice.BuiltIn -> when (choice.font) {
            ListFont.DEFAULT -> Typeface.DEFAULT
            ListFont.LIGHT -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            ListFont.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            ListFont.SERIF -> Typeface.SERIF
            ListFont.MONOSPACE -> Typeface.MONOSPACE
            ListFont.CURSIVE -> Typeface.create("cursive", Typeface.NORMAL)
        }
        is FontChoice.File -> files.getOrPut(choice.fileName) {
            Typeface.Builder(File(fontsDir(context), choice.fileName)).build() ?: Typeface.DEFAULT
        }
    }
}

/** Mirroring = laying the launcher views out right-to-left: alphabet on the left, icons on the right. */
val ListStyle.layoutDirection: Int
    get() = if (mirrored) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR

/** Everything the launcher's lists, alphabet and clock are drawn with. */
class Look(context: Context, val style: ListStyle, val colors: Colors) {
    val appFont = Fonts.get(context, style.appFont)
    val indexFont = Fonts.get(context, style.indexFont)
    val indexFontBold: Typeface = Typeface.create(indexFont, Typeface.BOLD)
    val clockFont = Fonts.get(context, style.clockFont)
    val dateFont = Fonts.get(context, style.dateFont)
}
