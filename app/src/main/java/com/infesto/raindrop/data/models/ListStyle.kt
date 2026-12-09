// values(), not entries: entries pulls in Kotlin's EnumEntries list classes (size)
@file:Suppress("EnumValuesSoftDeprecate")

package com.infesto.raindrop.data.models

/** Fonts built into Android (no bundled font files). */
enum class ListFont(val label: String) {
    DEFAULT("Default"),
    LIGHT("Light"),
    CONDENSED("Condensed"),
    SERIF("Serif"),
    MONOSPACE("Monospace"),
    CURSIVE("Cursive")
}

/** Font for the app list and alphabet: a built-in one or a font file the user added. */
sealed interface FontChoice {
    data class BuiltIn(val font: ListFont) : FontChoice
    /** A file in the app's private fonts folder. */
    data class File(val fileName: String) : FontChoice

    /** Stored form: the built-in font's name, or "file:<file name>". */
    val id: String
        get() = when (this) {
            is BuiltIn -> font.name
            is File -> FILE_PREFIX + fileName
        }

    companion object {
        private const val FILE_PREFIX = "file:"
        val Default: FontChoice = BuiltIn(ListFont.DEFAULT)

        fun fromId(id: String?): FontChoice = when {
            id == null -> Default
            id.startsWith(FILE_PREFIX) -> File(id.removePrefix(FILE_PREFIX))
            else -> ListFont.values().firstOrNull { it.name == id }?.let { BuiltIn(it) } ?: Default
        }
    }
}

/**
 * Date format of the home screen clock. [localized] patterns are skeletons that are ordered and
 * spelled for the user's locale; the others are used as they are.
 */
enum class DateStyle(val pattern: String, val localized: Boolean) {
    TEXT("EEEEMMMMd", true),
    SHORT_TEXT("EEEMMMd", true),
    DOTS("dd.MM.yyyy", false),
    SLASHES("dd/MM/yyyy", false),
    US_SLASHES("MM/dd/yyyy", false),
    ISO("yyyy-MM-dd", false)
}

/** Shape app icons are cut to. Only applies to adaptive icons; legacy icons are shown as they are. */
enum class IconShape(val label: String) {
    SYSTEM("System"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded square")
}

/** User-chosen look of the app list (also favorites and search results) and the alphabet index. */
data class ListStyle(
    /** App names. */
    val appFont: FontChoice = FontChoice.Default,
    /** The alphabet scroll bar and the letter headers in the app list. */
    val indexFont: FontChoice = FontChoice.Default,
    /** Multiplier for app rows: icon, label and letter headers. */
    val appScale: Float = 1f,
    /** Multiplier for the alphabet index letters. */
    val indexScale: Float = 1f,
    val iconShape: IconShape = IconShape.SYSTEM,
    /** Alphabet on the left and app icons on the right. */
    val mirrored: Boolean = false,
    /** The home screen clock. */
    val clockFont: FontChoice = FontChoice.Default,
    /** Multiplier for the home screen clock's time. */
    val clockScale: Float = 1f,
    /** Date under the clock. */
    val showDate: Boolean = true,
    val dateFormat: DateStyle = DateStyle.TEXT,
    val dateFont: FontChoice = FontChoice.Default,
    val dateScale: Float = 1f
) {
    companion object {
        // Ranges as plain min/max floats: no range objects
        const val SCALE_MIN = 0.75f
        const val SCALE_MAX = 1.5f
        const val CLOCK_SCALE_MIN = 0.5f
        const val CLOCK_SCALE_MAX = 2f
    }
}

enum class ThemeColor(val label: String) {
    DEFAULT("Default"),
    /** Material You colors from the wallpaper (Android 12+). */
    WALLPAPER("Wallpaper"),
    /** Generated from the HSL color in [ThemeSettings]. */
    CUSTOM("Custom")
}

/** Style of the status and navigation bars, named like themes: a light bar has dark icons. */
enum class SystemBarIcons(val label: String) {
    /** Like the device's theme: dark icons in light mode, light icons in dark mode. */
    DEVICE("Follow device"),
    LIGHT("Light (dark icons)"),
    DARK("Dark (light icons)")
}

/** Colors of the (always dark) theme. */
data class ThemeSettings(
    val color: ThemeColor = ThemeColor.DEFAULT,
    // Dark (light icons) by default: matches the dark launcher, as before this setting existed
    val systemBarIcons: SystemBarIcons = SystemBarIcons.DARK,
    // The custom color as HSL (kept when another color is chosen). Stored as HSL rather than RGB
    // so the sliders don't drift (e.g. hue isn't lost when saturation is 0).
    /** 0-360 */
    val hue: Float = 210f,
    /** 0-1 */
    val saturation: Float = 0.6f,
    /** 0-1 */
    val lightness: Float = 0.5f,
    /** Opacity (0 = off) of the black layer behind the app list, search results and settings. */
    val listBackground: Float = 0f
) {
    companion object {
        const val LIST_BACKGROUND_MAX = 0.9f
    }
}
