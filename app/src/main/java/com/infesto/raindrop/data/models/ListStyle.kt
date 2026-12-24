// (size) values(), not entries: entries pulls in Kotlin's EnumEntries list classes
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

	/** A file in the app's private fonts' folder. */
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
@Suppress("SpellCheckingInspection")
enum class DateStyle(val pattern: String, val localized: Boolean) {
	TEXT("EEEEMMMMd", true),
	SHORT_TEXT("EEEMMMd", true),
	DOTS("dd.MM.yyyy", false),
	SLASHES("dd/MM/yyyy", false),
	US_SLASHES("MM/dd/yyyy", false),
	ISO("yyyy-MM-dd", false)
}

/** Shape app icons are cut to (all icons are adaptive: non-adaptive ones are made so when loaded). */
enum class IconShape(val label: String) {
	SYSTEM("System"),
	SQUIRCLE("Squircle"),
	ROUNDED_SQUARE("Rounded square")
}

/** Side of the screen the favorites or the app list's rows are aligned to. */
enum class ListAlign(val label: String) {
	LEFT("Left"),
	CENTER("Center"),
	RIGHT("Right")
}

/** User-chosen look of the app list (also favorites and search results) and the alphabet index. */
data class ListStyle(
	/** App names. */
	val appFont: FontChoice = FontChoice.Default,
	/** The alphabet scroll bar and the letter headers in the app list. */
	val indexFont: FontChoice = FontChoice.Default,
	/** App icons in dp. */
	val iconSize: Int = DEFAULT_ICON_SIZE,
	/** App names and letter headers in sp. */
	val textSize: Int = DEFAULT_TEXT_SIZE,
	/** Space between apps in dp. */
	val rowSpacing: Int = DEFAULT_ROW_SPACING,
	/** Alphabet index letters in sp. */
	val indexSize: Int = DEFAULT_INDEX_SIZE,
	val iconShape: IconShape = IconShape.SYSTEM,
	/** How round [iconShape] is, from a square (0) to a circle (1). Not used by [IconShape.SYSTEM]. */
	val iconRoundness: Float = DEFAULT_ICON_ROUNDNESS,
	/** App icons on the right of their names. */
	val iconRight: Boolean = false,
	/** Alphabet on the left side of the screen. */
	val indexLeft: Boolean = false,
	val homeAlign: ListAlign = ListAlign.LEFT,
	val listAlign: ListAlign = ListAlign.LEFT,
	/** The home screen clock. */
	val clockFont: FontChoice = FontChoice.Default,
	/** The home screen clock's time in sp. */
	val clockSize: Int = DEFAULT_CLOCK_SIZE,
	/** Date under the clock. */
	val showDate: Boolean = true,
	val dateFormat: DateStyle = DateStyle.TEXT,
	val dateFont: FontChoice = FontChoice.Default,
	/** In sp. */
	val dateSize: Int = DEFAULT_DATE_SIZE
) {
	companion object {
		const val DEFAULT_ICON_SIZE = 32
		const val DEFAULT_TEXT_SIZE = 16
		const val DEFAULT_ROW_SPACING = 16
		const val DEFAULT_INDEX_SIZE = 11
		const val DEFAULT_CLOCK_SIZE = 56
		const val DEFAULT_DATE_SIZE = 16
		const val DEFAULT_ICON_ROUNDNESS = 0.45f
	}
}

/** Style of the status and navigation bars, named like themes: a light bar has dark icons. */
enum class SystemBarIcons(val label: String) {
	/** Like the device's theme: dark icons in light mode, light icons in dark mode. */
	DEVICE("Follow device"),
	LIGHT("Light (dark icons)"),
	DARK("Dark (light icons)")
}

/** Colors of the (always dark) theme, all derived from one color. */
data class ThemeSettings(
	// Dark (light icons) by default: matches the dark launcher, as before this setting existed
	val systemBarIcons: SystemBarIcons = SystemBarIcons.DARK,
	// The theme color as HSL
	val hue: Float = 210f,			// 0-360
	val saturation: Float = 0.6f,	// 0-1
	val lightness: Float = 0.5f,	// 0-1
	/** Opacity (0 = off) of the black layer behind the app list, search results and settings. */
	val listBackgroundOpacity: Float = 0.5f
) {
	companion object {
		const val LIST_BACKGROUND_MAX = 1.0f
	}
}
