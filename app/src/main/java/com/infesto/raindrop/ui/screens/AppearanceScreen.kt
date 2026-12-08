package com.infesto.raindrop.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.infesto.raindrop.data.models.ThemeSettings
import com.infesto.raindrop.ui.theme.LocalLauncherColors
import com.infesto.raindrop.ui.theme.hexToHsl
import com.infesto.raindrop.ui.theme.hslToHex
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.data.models.FontChoice
import com.infesto.raindrop.data.models.IconShape
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.data.models.ListFont
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.SystemBarIcons
import com.infesto.raindrop.data.models.ThemeColor
import com.infesto.raindrop.ui.theme.LauncherTheme
import com.infesto.raindrop.ui.theme.supportsWallpaperColors
import com.infesto.raindrop.ui.components.HomeClock
import com.infesto.raindrop.ui.components.format
import com.infesto.raindrop.data.models.DateStyle
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Date
import com.infesto.raindrop.ui.components.IndexLetter
import com.infesto.raindrop.ui.components.LauncherListItem
import com.infesto.raindrop.ui.components.LetterHeaderHeight
import com.infesto.raindrop.ui.components.LocalListStyle
import com.infesto.raindrop.ui.components.fontFamily
import com.infesto.raindrop.ui.components.groupByLetter
import com.infesto.raindrop.viewmodel.LauncherViewModel
import kotlin.math.roundToInt

/*
 * Look settings, split into Theme, Alphabet, Apps and Clock screens. Each shows a live preview and
 * only saves its changes when accepted.
 */

/** Colors and the darkened background. */
@Composable
fun ThemeSettingsScreen(viewModel: LauncherViewModel) {
    val drafts = rememberStyleDrafts(viewModel)
    val savedColors by viewModel.savedColors.collectAsStateWithLifecycle()

    StyleSettingsScaffold(viewModel, "Theme", drafts) {
        item { SectionTitle("Color") }
        ThemeColor.entries
            .filter { it != ThemeColor.WALLPAPER || supportsWallpaperColors }
            .forEach { color ->
                item(key = "color_$color") {
                    ChoiceRow(color.label, drafts.theme.color == color) {
                        drafts.theme = drafts.theme.copy(color = color)
                    }
                }
            }
        if (drafts.theme.color == ThemeColor.CUSTOM) {
            item(key = "color_picker") {
                ColorPicker(
                    theme = drafts.theme,
                    savedColors = savedColors,
                    onColorChange = { h, s, l ->
                        drafts.theme = drafts.theme.copy(hue = h, saturation = s, lightness = l)
                    },
                    onSaveColor = viewModel::saveColor,
                    onRemoveSavedColor = viewModel::removeSavedColor
                )
            }
        }
        item(key = "list_background") {
            PercentSlider(
                label = "Darken background (app list & settings)",
                value = drafts.theme.listBackground,
                range = ThemeSettings.ListBackgroundRange,
                offText = "Off",
                // 5% steps: 0..90% is 18 intervals
                steps = 17
            ) { drafts.theme = drafts.theme.copy(listBackground = it) }
        }
        item { SectionTitle("Status bar") }
        SystemBarIcons.entries.forEach { icons ->
            item(key = "bar_icons_$icons") {
                ChoiceRow(icons.label, drafts.theme.systemBarIcons == icons) {
                    drafts.theme = drafts.theme.copy(systemBarIcons = icons)
                }
            }
        }
    }
}

/** The alphabet scroll bar and the app list's letter headers. */
@Composable
fun AlphabetSettingsScreen(viewModel: LauncherViewModel) {
    val drafts = rememberStyleDrafts(viewModel)
    val fontFiles by viewModel.fontFiles.collectAsStateWithLifecycle()
    val setFont: (FontChoice) -> Unit = { drafts.style = drafts.style.copy(indexFont = it) }
    val pickFont = rememberFontPicker(viewModel, setFont)

    StyleSettingsScaffold(viewModel, "Alphabet", drafts) {
        item {
            ScaleSlider("Alphabet size", drafts.style.indexScale) {
                drafts.style = drafts.style.copy(indexScale = it)
            }
        }
        item { SectionTitle("Font (alphabet and letter headers)") }
        fontChoices(fontFiles, drafts.style.indexFont, setFont, { drafts.deleteFont(viewModel, it) }, pickFont)
    }
}

/** App rows: size, layout side, icon shape and the font of app names. */
@Composable
fun AppSettingsScreen(viewModel: LauncherViewModel) {
    val drafts = rememberStyleDrafts(viewModel)
    val fontFiles by viewModel.fontFiles.collectAsStateWithLifecycle()
    val setFont: (FontChoice) -> Unit = { drafts.style = drafts.style.copy(appFont = it) }
    val pickFont = rememberFontPicker(viewModel, setFont)

    StyleSettingsScaffold(viewModel, "Apps", drafts) {
        item {
            ScaleSlider("App size", drafts.style.appScale) { drafts.style = drafts.style.copy(appScale = it) }
        }
        item {
            SwitchRow("Mirror (alphabet left, icons right)", drafts.style.mirrored) {
                drafts.style = drafts.style.copy(mirrored = it)
            }
        }
        item { SectionTitle("Icon shape") }
        IconShape.entries.forEach { shape ->
            item(key = "shape_$shape") {
                ChoiceRow(shape.label, drafts.style.iconShape == shape) {
                    drafts.style = drafts.style.copy(iconShape = shape)
                }
            }
        }
        item { SectionTitle("Font (app names)") }
        fontChoices(fontFiles, drafts.style.appFont, setFont, { drafts.deleteFont(viewModel, it) }, pickFont)
    }
}

/**
 * The home screen clock: the time's size and font, and the date's visibility, format, size and font.
 * The clock itself is shown or hidden in the home screen settings.
 */
@Composable
fun ClockSettingsScreen(viewModel: LauncherViewModel) {
    val drafts = rememberStyleDrafts(viewModel)
    val fontFiles by viewModel.fontFiles.collectAsStateWithLifecycle()
    val setClockFont: (FontChoice) -> Unit = { drafts.style = drafts.style.copy(clockFont = it) }
    val setDateFont: (FontChoice) -> Unit = { drafts.style = drafts.style.copy(dateFont = it) }
    val pickClockFont = rememberFontPicker(viewModel, setClockFont)
    val pickDateFont = rememberFontPicker(viewModel, setDateFont)
    val deleteFont: (String) -> Unit = { drafts.deleteFont(viewModel, it) }
    val locale = LocalConfiguration.current.locales[0]
    val today = remember { Date() }

    StyleSettingsScaffold(
        viewModel, "Clock", drafts,
        preview = { ClockPreview() },
        returnTo = viewModel.clockSettingsParent
    ) {
        item {
            // 5% steps: 50%...200% is 30 intervals
            ScaleSlider("Clock size", drafts.style.clockScale, ListStyle.ClockScaleRange, steps = 29) {
                drafts.style = drafts.style.copy(clockScale = it)
            }
        }
        item { SectionTitle("Clock font") }
        fontChoices(fontFiles, drafts.style.clockFont, setClockFont, deleteFont, pickClockFont, keyPrefix = "clock_")

        item { SectionTitle("Date") }
        item(key = "show_date") {
            SwitchRow("Show date", drafts.style.showDate) { drafts.style = drafts.style.copy(showDate = it) }
        }
        if (drafts.style.showDate) {
            item(key = "date_size") {
                ScaleSlider("Date size", drafts.style.dateScale, ListStyle.ClockScaleRange, steps = 29) {
                    drafts.style = drafts.style.copy(dateScale = it)
                }
            }
            item { SectionTitle("Date format") }
            DateStyle.entries.forEach { format ->
                item(key = "date_format_$format") {
                    ChoiceRow(format.format(today, locale), drafts.style.dateFormat == format) {
                        drafts.style = drafts.style.copy(dateFormat = format)
                    }
                }
            }
            item { SectionTitle("Date font") }
            fontChoices(fontFiles, drafts.style.dateFont, setDateFont, deleteFont, pickDateFont, keyPrefix = "date_")
        }
    }
}

/** Editable copies of the saved style and theme; shown live, saved only when accepted. */
private class StyleDrafts(
    val savedStyle: ListStyle,
    val savedTheme: ThemeSettings,
    style: MutableState<ListStyle>,
    theme: MutableState<ThemeSettings>
) {
    var style by style
    var theme by theme
    val changed get() = style != savedStyle || theme != savedTheme

    fun reset() {
        style = savedStyle
        theme = savedTheme
    }

    /** Deletes a font file; drafts using it switch to the default font (saved settings do so too). */
    fun deleteFont(viewModel: LauncherViewModel, fileName: String) {
        val deleted = FontChoice.File(fileName)
        if (style.appFont == deleted) style = style.copy(appFont = FontChoice.Default)
        if (style.indexFont == deleted) style = style.copy(indexFont = FontChoice.Default)
        if (style.clockFont == deleted) style = style.copy(clockFont = FontChoice.Default)
        if (style.dateFont == deleted) style = style.copy(dateFont = FontChoice.Default)
        viewModel.deleteFont(fileName)
    }
}

@Composable
private fun rememberStyleDrafts(viewModel: LauncherViewModel): StyleDrafts {
    val savedStyle by viewModel.listStyle.collectAsStateWithLifecycle()
    val savedTheme by viewModel.theme.collectAsStateWithLifecycle()
    return remember(savedStyle, savedTheme) {
        StyleDrafts(savedStyle, savedTheme, mutableStateOf(savedStyle), mutableStateOf(savedTheme))
    }
}

/**
 * Settings scaffold with a preview on top (by default the app list) and reset/accept buttons at the
 * bottom. The preview is drawn with the draft style.
 */
@Composable
private fun StyleSettingsScaffold(
    viewModel: LauncherViewModel,
    title: String,
    drafts: StyleDrafts,
    preview: @Composable () -> Unit = { AppListPreview(viewModel) },
    /** Screen shown after accepting. */
    returnTo: LauncherState = LauncherState.SETTINGS,
    content: LazyListScope.() -> Unit
) {
    // The whole screen uses the draft theme, so color changes are previewed everywhere
    LauncherTheme(drafts.theme) {
        SettingsScaffold(
            title = title,
            // Same layout as the home screen settings: reset on the left, accept on the right
            bottomBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    if (drafts.changed) {
                        FilledTonalIconButton(onClick = drafts::reset) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reset changes")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    FilledIconButton(onClick = {
                        viewModel.setListStyle(drafts.style)
                        viewModel.setTheme(drafts.theme)
                        viewModel.setLauncherState(returnTo)
                    }) {
                        Icon(Icons.Default.Check, contentDescription = "Accept")
                    }
                }
            }
        ) {
            item {
                val direction = if (drafts.style.mirrored) LayoutDirection.Rtl else LocalLayoutDirection.current
                CompositionLocalProvider(
                    LocalListStyle provides drafts.style,
                    LocalLayoutDirection provides direction
                ) {
                    preview()
                }
            }
            content()
        }
    }
}

/** Opens the file picker and imports the chosen font; [onImported] gets it if it's a usable font. */
@Composable
private fun rememberFontPicker(viewModel: LauncherViewModel, onImported: (FontChoice) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnImported by rememberUpdatedState(onImported)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importFont(uri) { name ->
                if (name != null) currentOnImported(FontChoice.File(name))
                else Toast.makeText(context, "Not a usable font file", Toast.LENGTH_SHORT).show()
            }
        }
    }
    // Font files have no reliable MIME type across file managers, so allow any file;
    // importing checks that it really is a font
    return { launcher.launch(arrayOf("*/*")) }
}

/** Built-in fonts, the user's font files (deletable) and an "add font" entry, each drawn in its font. */
private fun LazyListScope.fontChoices(
    fontFiles: List<String>,
    selected: FontChoice,
    onSelect: (FontChoice) -> Unit,
    onDelete: (fileName: String) -> Unit,
    onAdd: () -> Unit,
    /** Keeps item keys unique when a screen has several font lists. */
    keyPrefix: String = ""
) {
    ListFont.entries.forEach { font ->
        val choice = FontChoice.BuiltIn(font)
        item(key = "${keyPrefix}font_${choice.id}") {
            ChoiceRow(font.label, selected == choice, choice.fontFamily) { onSelect(choice) }
        }
    }
    fontFiles.forEach { fileName ->
        val choice = FontChoice.File(fileName)
        item(key = "${keyPrefix}font_${choice.id}") {
            ChoiceRow(
                label = fileName.substringBeforeLast('.'),
                selected = selected == choice,
                fontFamily = choice.fontFamily,
                trailing = {
                    IconButton(onClick = { onDelete(fileName) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete font")
                    }
                }
            ) { onSelect(choice) }
        }
    }
    item(key = "${keyPrefix}add_font") {
        SettingsMenuItem(Icons.Default.Add, "Add font file (.ttf, .otf)", onAdd)
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    selected: Boolean,
    fontFamily: FontFamily? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontFamily = fontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/**
 * Custom color picker (HSL): hue/saturation/lightness sliders, a hex field and the user's saved
 * colors. The swatch shows the exact color; theme accents use readable variants of it.
 */
@Composable
private fun ColorPicker(
    theme: ThemeSettings,
    savedColors: List<String>,
    onColorChange: (hue: Float, saturation: Float, lightness: Float) -> Unit,
    onSaveColor: (String) -> Unit,
    onRemoveSavedColor: (String) -> Unit
) {
    val hex = hslToHex(theme.hue, theme.saturation, theme.lightness)
    fun applyHex(value: String) = hexToHsl(value)?.let { onColorChange(it[0], it[1], it[2]) }

    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    // The exact color of the sliders
                    .background(Color.hsl(theme.hue, theme.saturation, theme.lightness), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
            Spacer(Modifier.width(16.dp))
            // Local text so partial input isn't overwritten; follows the sliders when they move
            var hexText by remember { mutableStateOf(hex) }
            LaunchedEffect(hex) {
                val typed = hexToHsl(hexText)?.let { hslToHex(it[0], it[1], it[2]) }
                if (typed != hex) hexText = hex
            }
            OutlinedTextField(
                value = hexText,
                onValueChange = { text ->
                    hexText = text.take(7)
                    applyHex(hexText)
                },
                label = { Text("Hex") },
                singleLine = true,
                isError = hexToHsl(hexText) == null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Ascii
                ),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onSaveColor(hex) }, enabled = hex !in savedColors) {
                Icon(Icons.Default.Add, contentDescription = "Save color")
            }
        }

        ColorSlider("Hue", "${theme.hue.roundToInt()}°", theme.hue, 0f..360f) {
            onColorChange(it, theme.saturation, theme.lightness)
        }
        ColorSlider("Saturation", "${(theme.saturation * 100).roundToInt()}%", theme.saturation, 0f..1f) {
            onColorChange(theme.hue, it, theme.lightness)
        }
        ColorSlider("Lightness", "${(theme.lightness * 100).roundToInt()}%", theme.lightness, 0f..1f) {
            onColorChange(theme.hue, theme.saturation, it)
        }

        if (savedColors.isNotEmpty()) {
            Text(
                "Saved colors (long-press to remove)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                savedColors.forEach { saved ->
                    val hsl = hexToHsl(saved) ?: return@forEach
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.hsl(hsl[0], hsl[1], hsl[2]))
                            .border(
                                width = if (saved == hex) 3.dp else 1.dp,
                                color = if (saved == hex) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                            .combinedClickable(
                                onClick = { applyHex(saved) },
                                onLongClick = { onRemoveSavedColor(saved) },
                                onClickLabel = "Use color $saved",
                                onLongClickLabel = "Remove saved color"
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(88.dp))
        val sliderState = remember { SliderState(value = value, trackRange = range) }
        LaunchedEffect(value) { sliderState.value = value } // follows reset, hex input and saved colors
        Slider(
            sliderState,
            onValueChange = { sliderState.value = it; onValueChange(it) },
            modifier = Modifier.weight(1f)
        )
        Text(
            valueText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp).padding(start = 8.dp)
        )
    }
}

/** Frame of the style previews. */
@Composable
private fun Modifier.previewFrame(): Modifier {
    val shape = RoundedCornerShape(12.dp)
    return fillMaxWidth()
        .padding(16.dp)
        .background(LocalLauncherColors.current.listBackground, shape)
        .border(1.dp, MaterialTheme.colorScheme.outline, shape)
        .padding(vertical = 8.dp)
}

/** The home screen clock, drawn with [LocalListStyle]. */
@Composable
private fun ClockPreview() {
    Box(Modifier.previewFrame()) {
        HomeClock(onLongClick = {}, interactive = false)
    }
}

/** A few rows of the real app list and a piece of the alphabet, drawn with [LocalListStyle]. */
@Composable
private fun AppListPreview(viewModel: LauncherViewModel) {
    val alphabeticalItems by viewModel.alphabeticalItems.collectAsStateWithLifecycle()
    val group = remember(alphabeticalItems) {
        groupByLetter(alphabeticalItems) { it.label }.firstOrNull()?.let { [letter, items] -> letter to items.take(3) }
    }
    val style = LocalListStyle.current
    Row(
        modifier = Modifier.previewFrame(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (group != null) {
                val headerStyle = MaterialTheme.typography.titleMedium
                Text(
                    text = group.first,
                    style = headerStyle.copy(
                        fontSize = headerStyle.fontSize * style.appScale,
                        fontFamily = style.indexFont.fontFamily
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .height(LetterHeaderHeight * style.appScale)
                        .wrapContentHeight(Alignment.CenterVertically)
                        .padding(horizontal = 16.dp)
                )
                group.second.forEach { item ->
                    LauncherListItem(item, {}, {}, {}, {})
                }
            }
        }
        Column(
            modifier = Modifier.width(40.dp).padding(end = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("A", "B", "C", "D", "E").forEachIndexed { index, letter ->
                IndexLetter(letter, isActive = index == 1)
            }
        }
    }
}

@Composable
private fun ScaleSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float> = ListStyle.ScaleRange,
    // 5% steps: 75%...150% is 15 intervals, i.e. 14 steps between the ends
    steps: Int = 14,
    onValueChange: (Float) -> Unit
) = PercentSlider(label, value, range, steps = steps, onValueChange = onValueChange)

@Composable
private fun PercentSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    /** Shown instead of "0%". */
    offText: String? = null,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        val percent = (value * 100).roundToInt()
        Text(
            if (percent == 0 && offText != null) offText else "$percent%",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val sliderState = remember { SliderState(value = value, steps = steps, trackRange = range) }
        LaunchedEffect(value) { sliderState.value = value } // follows reset
        Slider(sliderState, onValueChange = { sliderState.value = it; onValueChange(it) })
    }
}
