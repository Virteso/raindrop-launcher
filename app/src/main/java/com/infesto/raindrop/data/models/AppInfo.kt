package com.infesto.raindrop.data.models

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader

data class AppInfo(
    val label: String,
    val packageName: String,
    val icon: Bitmap?,
    /** Adaptive icons are stored unmasked (full square) and cut to the chosen [IconShape] when drawn. */
    val adaptiveIcon: Boolean = false
) {
    /** Paints the icon into any shape (antialiased, unlike clipping). Not part of equality. */
    val shader: BitmapShader? = icon?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
}
