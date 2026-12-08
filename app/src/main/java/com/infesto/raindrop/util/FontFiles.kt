package com.infesto.raindrop.util

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/*
 * User-added font files, copied into the app's private storage. The folder itself is the list of
 * fonts, so nothing else needs to be stored. These do file IO: call them off the main thread.
 */

fun fontsDir(context: Context): File = File(context.filesDir, "fonts")

fun listFontFiles(context: Context): List<String> = fontsDir(context).list()?.sorted().orEmpty()

/**
 * Copies the font at [uri] into the fonts folder. Returns its file name, or null if it couldn't be
 * read or isn't a valid font (the copy is removed again in that case).
 */
fun importFontFile(context: Context, uri: Uri): String? {
    val resolver = context.contentResolver
    val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    // Keep only safe file name characters; the name is shown in the font list
    val baseName = (displayName ?: "font.ttf").replace(Regex("[^\\w .()-]"), "_").take(60)
    val dir = fontsDir(context).apply { mkdirs() }
    // Never overwrite: a file name must always refer to the same font (the UI caches loaded fonts by name)
    val name = generateSequence(1) { it + 1 }
        .map { if (it == 1) baseName else "$it-$baseName" }
        .first { !File(dir, it).exists() }
    val file = File(dir, name)
    return try {
        resolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
            ?: return null
        // Typeface.Builder returns null for files that aren't valid fonts
        if (Typeface.Builder(file).build() == null) {
            file.delete()
            null
        } else {
            name
        }
    } catch (e: Exception) {
        file.delete()
        null
    }
}

fun deleteFontFile(context: Context, fileName: String) {
    File(fontsDir(context), fileName).delete()
}
