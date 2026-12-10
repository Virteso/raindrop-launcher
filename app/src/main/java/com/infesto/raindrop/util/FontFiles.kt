package com.infesto.raindrop.util

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.Arrays

/*
 * User-added font files, copied into the app's private storage. The folder itself is the list of
 * fonts, so nothing else needs to be stored. These do file IO: call them off the main thread.
 */

fun fontsDir(context: Context): File = File(context.filesDir, "fonts")

fun listFontFiles(context: Context): List<String> {
	val names = fontsDir(context).list() ?: return emptyList()
	Arrays.sort(names)
	return names.asList()
}

/**
 * Copies the font at [uri] into the fonts' folder. Returns its file name, or null if it couldn't be
 * read or isn't a valid font (the copy is removed again in that case).
 */
@Suppress("ConvertTryFinallyToUseCall")
fun importFontFile(context: Context, uri: Uri): String? {
	val resolver = context.contentResolver
	// The file name has to be queried: picked URIs usually don't contain it (e.g. "msf:1234" from Downloads).
	// (size) plain try/finally instead of use {}: use pulls in Kotlin's exception helpers
	val cursor = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
	val displayName = try {
		if (cursor != null && cursor.moveToFirst()) cursor.getString(0) else null
	} finally {
		cursor?.close()
	}

	val baseName = (displayName?.takeIf { it.isNotBlank() } ?: "Unknown font").replace('/', '_')
		.replace('\u0000', '_').take(30)
	val dir = fontsDir(context).apply { mkdirs() }
	var name = baseName
	var n = 2
	while (File(dir, name).exists()) name = "$baseName #${n++}"
	val file = File(dir, name)
	try {
		val input = resolver.openInputStream(uri) ?: return null
		try {
			val output = file.outputStream()
			try {
				input.copyTo(output)
			} finally {
				output.close()
			}
		} finally {
			input.close()
		}
		if (Typeface.Builder(file).build() != null) {
			return name
		}
	} catch (_: Exception) {
	}
	file.delete()
	return null
}

fun deleteFontFile(context: Context, fileName: String) {
	File(fontsDir(context), fileName).delete()
}
