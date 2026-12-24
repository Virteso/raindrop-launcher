// (size) values(), not entries: entries pulls in Kotlin's EnumEntries list classes
@file:Suppress("EnumValuesSoftDeprecate")

package com.infesto.raindrop.ui

import android.graphics.Color
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast
import com.infesto.raindrop.MainActivity
import com.infesto.raindrop.R
import com.infesto.raindrop.data.models.DateStyle
import com.infesto.raindrop.data.models.FontChoice
import com.infesto.raindrop.data.models.IconShape
import com.infesto.raindrop.data.models.ListFont
import com.infesto.raindrop.data.models.ListAlign
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.SystemBarIcons
import com.infesto.raindrop.data.models.ThemeSettings
import java.util.Date

/*
 * Look settings, split into Theme, Alphabet, Apps and Clock screens. Each shows a live preview and
 * saves its changes when left (back or home). The whole screen uses the draft theme.
 */

abstract class StyleScreen(activity: MainActivity, private val title: String) : Screen(activity) {
	protected var style: ListStyle = model.listStyle
	protected var theme: ThemeSettings = model.theme
	protected lateinit var ui: Ui
	private val previewHolder = FrameLayout(activity)
	private var reset: View? = null

	/** The saved theme [theme] started from, to tell whether it was edited. */
	private var savedTheme = model.theme

	private val changed get() = style != model.listStyle || theme != model.theme

	override fun onModelChanged() {
		// An unedited draft follows outside changes (e.g. a new wallpaper color); otherwise leaving
		// would save the old wallpaper color as a chosen one
		if (theme == savedTheme) theme = model.theme
		savedTheme = model.theme
		render()
	}

	override fun onLeave() {
		if (changed) model.setLook(style, theme)
	}

	override fun render() {
		ui = Ui(activity, colorsFor(theme))
		val items = ArrayList<View>()
		(previewHolder.parent as? ViewGroup)?.removeView(previewHolder)
		content(items)
		reset = resetButton(ui, changed) {
			style = model.listStyle
			theme = model.theme
			render()
		}
		updatePreview()
		scaffold(ui, title, scrollList(ui, items), reset, previewHolder)
	}

	/** Redraws only the preview (cheap enough for every slider step). */
	protected fun updatePreview() {
		previewHolder.removeAllViews()
		val look = Look(activity, style, colorsFor(theme))
		// The darkened background is the screen's own (the preview is drawn over it, not darkened twice)
		background?.setBackgroundColor(look.colors.listBackground)
		previewHolder.addView(preview(look))
		reset?.visibility = if (changed) View.VISIBLE else View.INVISIBLE
	}

	protected abstract fun content(items: MutableList<View>)

	/** By default, a few rows of the real app list and a piece of the alphabet. */
	protected open fun preview(look: Look): View {
		val frame = previewFrame(look)
		frame.layoutDirection = direction(style.indexLeft)
		val rows = ui.vertical()
		model.letterGroups.firstOrNull()?.let { (letter, groupItems) ->
			rows.addView(ItemRow(activity).apply { bindHeader(letter.toString(), look) })
			for (i in 0 until minOf(3, groupItems.size)) {
				rows.addView(ItemRow(activity).apply { bindItem(groupItems[i], look) })
			}
		}
		frame.addView(rows, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
		val letters = ui.vertical().apply {
			gravity = Gravity.CENTER_HORIZONTAL
			setPaddingRelative(0, 0, dp(8), 0)
		}
		"ABCDE".forEachIndexed { index, letter ->
			val active = index == 1
			letters.addView(
				ui.text(
					letter.toString(), look.style.indexSize * (if (active) ACTIVE_LETTER_SCALE else 1f),
					if (active) look.colors.primary else withAlpha(look.colors.onBackground, 0.7f),
					if (active) look.indexFontBold else look.indexFont
				).apply { pad(0, 2, 0, 2) })
		}
		frame.addView(letters, lp(dp(40), LinearLayout.LayoutParams.WRAP_CONTENT))
		return frame
	}

	protected fun previewFrame(look: Look) = LinearLayout(activity).apply {
		orientation = LinearLayout.HORIZONTAL
		gravity = Gravity.CENTER_VERTICAL
		background = roundRect(Color.TRANSPARENT, dpf(12f), look.colors.outline, dp(1))
		pad(0, 8, 0, 8)
		layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
			.apply { setMargins(dp(16), dp(16), dp(16), dp(16)) }
	}

	/** Slider for a size in whole [unit]s (dp or sp). */
	protected fun sizeSlider(label: String, value: Int, min: Int, max: Int, unit: String, onChange: (Int) -> Unit) =
		ui.slider(label, value.toFloat(), min.toFloat(), max.toFloat(), steps = max - min - 1, format = { "${Math.round(it)} $unit" }, onChange = { onChange(Math.round(it)); updatePreview() }, onDone = { render() })

	/** Built-in fonts, the user's font files (deletable) and an "add font" entry, each drawn in its font. */
	protected fun fontChoices(items: MutableList<View>, selected: FontChoice, onSelect: (FontChoice) -> Unit) {
		fun select(choice: FontChoice) {
			onSelect(choice)
			render()
		}
		ListFont.values().forEach { font ->
			val choice = FontChoice.BuiltIn(font)
			items += ui.choiceRow(font.label, selected == choice, Fonts.get(activity, choice)) { select(choice) }
		}
		model.fontFiles.forEach { fileName ->
			val choice = FontChoice.File(fileName)
			val delete = ui.iconButton(R.drawable.ic_delete, "Delete font") { deleteFont(fileName) }
			items += ui.choiceRow(fileName.substringBeforeLast('.'), selected == choice, Fonts.get(activity, choice), delete) {
				select(choice)
			}
		}
		items += ui.menuItem("Add font file (.ttf, .otf)", R.drawable.ic_add) {
			activity.pickFont { uri ->
				model.importFont(uri) { name ->
					if (name != null) select(FontChoice.File(name))
					else Toast.makeText(activity, "Not a usable font file", Toast.LENGTH_SHORT).show()
				}
			}
		}
	}

	/** Deletes a font file; drafts using it switch to the default font (saved settings do so too). */
	private fun deleteFont(fileName: String) {
		val deleted = FontChoice.File(fileName)
		fun FontChoice.orDefault() = if (this == deleted) FontChoice.Default else this
		style = style.copy(
			appFont = style.appFont.orDefault(), indexFont = style.indexFont.orDefault(),
			clockFont = style.clockFont.orDefault(), dateFont = style.dateFont.orDefault()
		)
		model.deleteFont(fileName)
	}
}

/** Colors, the darkened background and the status bar icons. */
class ThemeScreen(activity: MainActivity) : StyleScreen(activity, "Theme") {
	override fun content(items: MutableList<View>) {
		items += ui.sectionTitle("Color")
		items += colorPicker()
		items += ui.slider("Darken background (app list & settings)", theme.listBackgroundOpacity, 0f, ThemeSettings.LIST_BACKGROUND_MAX, steps = 19, format = { if (it == 0f) "Off" else "${Math.round(it * 100)}%" }, onChange = { theme = theme.copy(listBackgroundOpacity = it); updatePreview() }, onDone = { render() } )
		items += ui.sectionTitle("Status bar")
		SystemBarIcons.values().forEach { icons ->
			items += ui.choiceRow(icons.label, theme.systemBarIcons == icons) {
				theme = theme.copy(systemBarIcons = icons)
				render()
			}
		}
	}

	/**
	 * Custom color picker (HSL): hue/saturation/lightness sliders, a hex field and the user's saved
	 * colors. The swatch shows the exact color; theme accents use readable variants of it.
	 */
	private fun colorPicker(): View {
		val hex = { hslToHex(theme.hue, theme.saturation, theme.lightness) }
		val swatch = View(activity).apply { layoutParams = lp(dp(48), dp(48)) }
		val field = ui.textField(hex(), "Hex").apply {
			filters = arrayOf(InputFilter.LengthFilter(7))
			inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
			layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(16) }
		}
		val save = ui.iconButton(R.drawable.ic_add, "Save color") { model.saveColor(hex()) }
		val sliders = ArrayList<Pair<SeekBar, () -> Float>>()
		var updating = false

		fun refresh(fromField: Boolean) {
			swatch.background = oval(hsl(theme.hue, theme.saturation, theme.lightness), ui.colors.outline, dp(1))
			save.isEnabled = hex() !in model.savedColors
			save.alpha = if (save.isEnabled) 1f else 0.38f
			updating = true
			if (!fromField) field.setText(hex())
			sliders.forEach { (bar, value) -> bar.progress = Math.round(value() * bar.max) }
			updating = false
			updatePreview()
		}

		fun slider(label: String, format: () -> String, max: Float, get: () -> Float, set: (Float) -> Unit): View {
			val valueText = ui.text(format(), 12f, ui.colors.onSurfaceVariant)
			val bar = ui.seekBar(get() / max, 0f, 1f, 0, onChange = {
				if (!updating) {
					set(it * max)
					valueText.text = format()
					refresh(fromField = false)
				}
			}, onDone = { render() })
			sliders += bar to { get() / max }
			return ui.horizontal(
				ui.text(label, 14f).apply { layoutParams = lp(dp(88), LinearLayout.LayoutParams.WRAP_CONTENT) },
				bar.weighted(),
				valueText.apply {
					layoutParams = lp(dp(44), LinearLayout.LayoutParams.WRAP_CONTENT)
					pad(8, 0, 0, 0)
				}
			).apply { minimumHeight = dp(48) }
		}

		field.afterTextChanged { text ->
			if (updating) return@afterTextChanged
			val hsl = hexToHsl(text)
			field.background = roundRect(Color.TRANSPARENT, dpf(4f), if (hsl == null) ERROR_COLOR else ui.colors.outline, dp(1))
			if (hsl != null) { theme = theme.copy(hue = hsl[0], saturation = hsl[1], lightness = hsl[2]); refresh(fromField = true) }
		}

		val column = ui.vertical(ui.horizontal(swatch, field, save))
		column.pad(24, 8, 24, 8)
		column.addView(slider("Hue", { "${Math.round(theme.hue)}°" }, 360f, { theme.hue }) { theme = theme.copy(hue = it) })
		column.addView(slider("Saturation", { "${Math.round(theme.saturation * 100)}%" }, 1f, { theme.saturation }) { theme = theme.copy(saturation = it) })
		column.addView(slider("Lightness", { "${Math.round(theme.lightness * 100)}%" }, 1f, { theme.lightness }) { theme = theme.copy(lightness = it) })

		// The wallpaper's color first (choosing it makes the theme follow the wallpaper again)
		val wallpaper = model.wallpaperColor
		val wallpaperHex = wallpaper?.let { hslToHex(it[0], it[1], it[2]) }
		val swatches = LinkedHashSet<String>()
		if (wallpaperHex != null) swatches += wallpaperHex
		swatches.addAll(model.savedColors)
		if (swatches.isNotEmpty()) {
			val caption = if (model.savedColors.isEmpty()) "Wallpaper color" else "Wallpaper and saved colors (long-press to remove)"
			column.addView(ui.text(caption, 14f, ui.colors.onSurfaceVariant).apply {
				pad(0, 8, 0, 8)
			})
			val row = ui.horizontal()
			swatches.forEach { saved ->
				// The exact wallpaper values (not rounded via hex), so it counts as following the wallpaper
				val hsl = (if (saved == wallpaperHex) wallpaper else hexToHsl(saved)) ?: return@forEach
				val selected = saved == hex()
				row.addView(View(activity).apply {
					background = ripple(oval( hsl(hsl[0], hsl[1], hsl[2]), if (selected) ui.colors.primary else ui.colors.outline, dp(if (selected) 3 else 1)))
					contentDescription = "Use color $saved"
					setOnClickListener { theme = theme.copy(hue = hsl[0], saturation = hsl[1], lightness = hsl[2]); render() }
					if (saved in model.savedColors) setOnLongClickListener { model.removeSavedColor(saved); true }
					layoutParams = lp(dp(40), dp(40)).apply { marginEnd = dp(12) }
				})
			}
			column.addView(HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false; addView(row) })
		}
		refresh(fromField = false)
		return column
	}

	private companion object {
		const val ERROR_COLOR = 0xFFF2B8B5.toInt()
	}
}

/** The alphabet scroll bar and the app list's letter headers. */
class AlphabetScreen(activity: MainActivity) : StyleScreen(activity, "Alphabet") {
	override fun content(items: MutableList<View>) {
		items += sizeSlider("Alphabet size", style.indexSize, 8, 17, "sp") { style = style.copy(indexSize = it) }
		items += ui.sectionTitle("Font (alphabet and letter headers)")
		fontChoices(items, style.indexFont) { style = style.copy(indexFont = it) }
	}
}

/** App rows: sizes, sides, alignment, icon shape and the font of app names. */
class AppsScreen(activity: MainActivity) : StyleScreen(activity, "Apps") {
	override fun content(items: MutableList<View>) {
		items += ui.switchRow("Icons on the right", style.iconRight) { style = style.copy(iconRight = it); render() }
		items += ui.switchRow("Alphabet on the left", style.indexLeft) { style = style.copy(indexLeft = it); render() }
		items += ui.sectionTitle("App list alignment")
		ListAlign.values().forEach { align ->
			items += ui.choiceRow(align.label, style.listAlign == align) {
				style = style.copy(listAlign = align)
				render()
			}
		}
		items += sizeSlider("Icon size", style.iconSize, 24, 48, "dp") { style = style.copy(iconSize = it) }
		items += sizeSlider("Text size", style.textSize, 10, 32, "sp") { style = style.copy(textSize = it) }
		items += sizeSlider("Spacing between apps", style.rowSpacing, 0, 48, "dp") { style = style.copy(rowSpacing = it) }
		items += ui.sectionTitle("Icon shape")
		IconShape.values().forEach { shape ->
			items += ui.choiceRow(shape.label, style.iconShape == shape) {
				style = style.copy(iconShape = shape)
				render()
			}
		}
		if (style.iconShape != IconShape.SYSTEM) {
			items += ui.slider("Rounding", style.iconRoundness, 0f, 1f, steps = 19, onChange = { style = style.copy(iconRoundness = it); updatePreview() }, onDone = { render() })
		}
		items += ui.sectionTitle("Font (app names)")
		fontChoices(items, style.appFont) { style = style.copy(appFont = it) }
	}
}

/**
 * The home screen clock: the time's size and font, and the date's visibility, format, size and font.
 * The clock itself is shown or hidden in the home screen settings.
 */
class ClockScreen(activity: MainActivity) : StyleScreen(activity, "Clock") {
	private val today = Date()

	override fun preview(look: Look): View = previewFrame(look).apply {
		layoutDirection = direction(style.homeAlign == ListAlign.RIGHT)
		addView(ClockView(activity, interactive = false).apply { setLook(look) }.weighted())
	}

	override fun content(items: MutableList<View>) {
		items += sizeSlider("Clock size", style.clockSize, 28, 112, "sp") { style = style.copy(clockSize = it) }
		items += ui.sectionTitle("Clock font")
		fontChoices(items, style.clockFont) { style = style.copy(clockFont = it) }

		items += ui.sectionTitle("Date")
		items += ui.switchRow("Show date", style.showDate) { style = style.copy(showDate = it); render() }
		if (style.showDate) {
			items += sizeSlider("Date size", style.dateSize, 8, 32, "sp") { style = style.copy(dateSize = it) }
			items += ui.sectionTitle("Date format")
			val locale = activity.resources.configuration.locales[0]
			DateStyle.values().forEach { format ->
				items += ui.choiceRow(format.format(today, locale), style.dateFormat == format) { style = style.copy(dateFormat = format); render() }
			}
			items += ui.sectionTitle("Date font")
			fontChoices(items, style.dateFont) { style = style.copy(dateFont = it) }
		}
	}
}
