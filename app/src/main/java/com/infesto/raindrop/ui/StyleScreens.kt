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
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.SystemBarIcons
import com.infesto.raindrop.data.models.ThemeSettings
import java.util.Date
import kotlin.math.roundToInt

/*
 * Look settings, split into Theme, Alphabet, Apps and Clock screens. Each shows a live preview and
 * only saves its changes when accepted. The whole screen uses the draft theme.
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
        // An unedited draft follows outside changes (e.g. a new wallpaper color); otherwise accepting
        // would save the old wallpaper color as a chosen one
        if (theme == savedTheme) theme = model.theme
        savedTheme = model.theme
        render()
    }

    override fun render() {
        ui = Ui(activity, colorsFor(theme))
        val items = ArrayList<View>()
        (previewHolder.parent as? ViewGroup)?.removeView(previewHolder)
        items += previewHolder
        content(items)
        val (bar, reset) = bottomBar(ui, changed, onReset = {
            style = model.listStyle
            theme = model.theme
            render()
        }, onAccept = {
            model.setLook(style, theme)
            activity.pop()
        })
        this.reset = reset
        updatePreview()
        scaffold(ui, title, scrollList(ui, items), bar)
    }

    /** Redraws only the preview (cheap enough for every slider step). */
    protected fun updatePreview() {
        previewHolder.removeAllViews()
        val look = Look(activity, style, colorsFor(theme))
        // The darkened background is the screen's own (the preview is drawn over it, not darkened twice)
        background?.setBackgroundColor(look.colors.listBackground)
        val preview = preview(look)
        preview.layoutDirection = style.layoutDirection
        previewHolder.addView(preview)
        reset?.visibility = if (changed) View.VISIBLE else View.INVISIBLE
    }

    protected abstract fun content(items: MutableList<View>)

    /** By default a few rows of the real app list and a piece of the alphabet. */
    protected open fun preview(look: Look): View {
        val frame = previewFrame(look)
        val rows = ui.vertical()
        model.letterGroups.firstOrNull()?.let { (letter, groupItems) ->
            rows.addView(ItemRow(activity).apply { bindHeader(letter, look) })
            groupItems.take(3).forEach { item -> rows.addView(ItemRow(activity).apply { bindItem(item, look) }) }
        }
        frame.addView(rows, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val letters = ui.vertical().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPaddingRelative(0, 0, dp(8), 0)
        }
        listOf("A", "B", "C", "D", "E").forEachIndexed { index, letter ->
            val active = index == 1
            letters.addView(ui.text(
                letter, (if (active) 16f else 11f) * look.style.indexScale,
                if (active) look.colors.primary else withAlpha(look.colors.onBackground, 0.7f),
                if (active) look.indexFontBold else look.indexFont
            ).apply { setPadding(0, dp(2), 0, dp(2)) })
        }
        frame.addView(letters, lp(dp(40), LinearLayout.LayoutParams.WRAP_CONTENT))
        return frame
    }

    protected fun previewFrame(look: Look) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = roundRect(Color.TRANSPARENT, dpf(12f), look.colors.outline, dp(1))
        setPadding(0, dp(8), 0, dp(8))
        layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(16), dp(16), dp(16), dp(16)) }
    }

    /** Slider for a size multiplier, in 5% steps. */
    protected fun scaleSlider(
        label: String,
        value: Float,
        min: Float = ListStyle.SCALE_MIN,
        max: Float = ListStyle.SCALE_MAX,
        // 75%...150% is 15 intervals, i.e. 14 steps between the ends
        steps: Int = 14,
        onChange: (Float) -> Unit
    ) = ui.percentSlider(label, value, min, max, steps, onChange = { onChange(it); updatePreview() }, onDone = { render() })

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
        // 5% steps: 0..90% is 18 intervals
        items += ui.percentSlider(
            "Darken background (app list & settings)", theme.listBackground, 0f, ThemeSettings.LIST_BACKGROUND_MAX,
            steps = 17, offText = "Off",
            onChange = { theme = theme.copy(listBackground = it); updatePreview() },
            onDone = { render() }
        )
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
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(16)
            }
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
            sliders.forEach { (bar, value) -> bar.progress = (value() * bar.max).roundToInt() }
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
                    setPadding(dp(8), 0, 0, 0)
                }
            ).apply { minimumHeight = dp(48) }
        }

        field.afterTextChanged { text ->
            if (updating) return@afterTextChanged
            val hsl = hexToHsl(text)
            field.background = roundRect(
                Color.TRANSPARENT, dpf(4f), if (hsl == null) ERROR_COLOR else ui.colors.outline, dp(1)
            )
            if (hsl != null) {
                theme = theme.copy(hue = hsl[0], saturation = hsl[1], lightness = hsl[2])
                refresh(fromField = true)
            }
        }

        val column = ui.vertical(ui.horizontal(swatch, field, save))
        column.setPadding(dp(24), dp(8), dp(24), dp(8))
        column.addView(slider("Hue", { "${theme.hue.roundToInt()}°" }, 360f, { theme.hue }) { theme = theme.copy(hue = it) })
        column.addView(slider("Saturation", { "${(theme.saturation * 100).roundToInt()}%" }, 1f, { theme.saturation }) {
            theme = theme.copy(saturation = it)
        })
        column.addView(slider("Lightness", { "${(theme.lightness * 100).roundToInt()}%" }, 1f, { theme.lightness }) {
            theme = theme.copy(lightness = it)
        })

        // The wallpaper's color first (choosing it makes the theme follow the wallpaper again)
        val wallpaper = model.wallpaperColor
        val wallpaperHex = wallpaper?.let { hslToHex(it[0], it[1], it[2]) }
        val swatches = (listOfNotNull(wallpaperHex) + model.savedColors).distinct()
        if (swatches.isNotEmpty()) {
            val caption = if (model.savedColors.isEmpty()) "Wallpaper color" else "Wallpaper and saved colors (long-press to remove)"
            column.addView(ui.text(caption, 14f, ui.colors.onSurfaceVariant).apply {
                setPadding(0, dp(8), 0, dp(8))
            })
            val row = ui.horizontal()
            swatches.forEach { saved ->
                // The exact wallpaper values (not rounded via hex), so it counts as following the wallpaper
                val hsl = (if (saved == wallpaperHex) wallpaper else hexToHsl(saved)) ?: return@forEach
                val selected = saved == hex()
                row.addView(View(activity).apply {
                    background = ripple(oval(
                        hsl(hsl[0], hsl[1], hsl[2]),
                        if (selected) ui.colors.primary else ui.colors.outline, dp(if (selected) 3 else 1)
                    ))
                    contentDescription = "Use color $saved"
                    setOnClickListener {
                        theme = theme.copy(hue = hsl[0], saturation = hsl[1], lightness = hsl[2])
                        render()
                    }
                    if (saved in model.savedColors) setOnLongClickListener { model.removeSavedColor(saved); true }
                    layoutParams = lp(dp(40), dp(40)).apply { marginEnd = dp(12) }
                })
            }
            column.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            })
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
        items += scaleSlider("Alphabet size", style.indexScale) { style = style.copy(indexScale = it) }
        items += ui.sectionTitle("Font (alphabet and letter headers)")
        fontChoices(items, style.indexFont) { style = style.copy(indexFont = it) }
    }
}

/** App rows: size, layout side, icon shape and the font of app names. */
class AppsScreen(activity: MainActivity) : StyleScreen(activity, "Apps") {
    override fun content(items: MutableList<View>) {
        items += scaleSlider("App size", style.appScale) { style = style.copy(appScale = it) }
        items += ui.switchRow("Mirror (alphabet left, icons right)", style.mirrored) {
            style = style.copy(mirrored = it)
            render()
        }
        items += ui.sectionTitle("Icon shape")
        IconShape.values().forEach { shape ->
            items += ui.choiceRow(shape.label, style.iconShape == shape) {
                style = style.copy(iconShape = shape)
                render()
            }
        }
        if (style.iconShape != IconShape.SYSTEM) {
            // 5% steps: 0..100% is 20 intervals
            items += ui.percentSlider(
                "Rounding", style.iconRoundness, 0f, 1f, steps = 19,
                onChange = { style = style.copy(iconRoundness = it); updatePreview() },
                onDone = { render() }
            )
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
        addView(ClockView(activity, interactive = false).apply { setLook(look) })
    }

    override fun content(items: MutableList<View>) {
        // 5% steps: 50%...200% is 30 intervals
        items += scaleSlider("Clock size", style.clockScale, ListStyle.CLOCK_SCALE_MIN, ListStyle.CLOCK_SCALE_MAX, 29) {
            style = style.copy(clockScale = it)
        }
        items += ui.sectionTitle("Clock font")
        fontChoices(items, style.clockFont) { style = style.copy(clockFont = it) }

        items += ui.sectionTitle("Date")
        items += ui.switchRow("Show date", style.showDate) {
            style = style.copy(showDate = it)
            render()
        }
        if (style.showDate) {
            items += scaleSlider("Date size", style.dateScale, ListStyle.CLOCK_SCALE_MIN, ListStyle.CLOCK_SCALE_MAX, 29) {
                style = style.copy(dateScale = it)
            }
            items += ui.sectionTitle("Date format")
            val locale = activity.resources.configuration.locales[0]
            DateStyle.values().forEach { format ->
                items += ui.choiceRow(format.format(today, locale), style.dateFormat == format) {
                    style = style.copy(dateFormat = format)
                    render()
                }
            }
            items += ui.sectionTitle("Date font")
            fontChoices(items, style.dateFont) { style = style.copy(dateFont = it) }
        }
    }
}

