package com.infesto.raindrop.ui.components

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.infesto.raindrop.data.models.FontChoice
import com.infesto.raindrop.data.models.ListFont
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.util.fontsDir
import java.io.File

/**
 * Style for launcher lists and the alphabet. Provided around the main screen only, so settings
 * screens keep the default look. Static: it changes rarely, and then everything below should update.
 */
val LocalListStyle = staticCompositionLocalOf { ListStyle() }

// Created once: a new FontFamily instance per recomposition would defeat text layout caching
private val builtInFamilies = ListFont.entries.associateWith { font ->
    when (font) {
        ListFont.DEFAULT -> FontFamily.Default
        ListFont.LIGHT -> FontFamily(Typeface.create("sans-serif-light", Typeface.NORMAL))
        ListFont.CONDENSED -> FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
        ListFont.SERIF -> FontFamily.Serif
        ListFont.MONOSPACE -> FontFamily.Monospace
        ListFont.CURSIVE -> FontFamily.Cursive
    }
}

/**
 * Loaded font files by file name. Imports never overwrite an existing file, so a name always means the
 * same font. Only touched during composition (main thread), so a plain map is fine.
 */
private val fileFamilies = HashMap<String, FontFamily>()

val ListFont.fontFamily: FontFamily get() = builtInFamilies.getValue(this)

/** The font family for this choice; falls back to the default if a font file is missing or broken. */
val FontChoice.fontFamily: FontFamily
    @Composable @ReadOnlyComposable
    get() = when (this) {
        is FontChoice.BuiltIn -> font.fontFamily
        is FontChoice.File -> {
            val context = LocalContext.current
            fileFamilies.getOrPut(fileName) {
                val file = File(fontsDir(context), fileName)
                Typeface.Builder(file).build()?.let { FontFamily(it) } ?: FontFamily.Default
            }
        }
    }
