package com.infesto.raindrop.data.models

import androidx.compose.ui.graphics.ImageBitmap

data class AppInfo(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap?,
    /** Adaptive icons are stored unmasked (full square) and cut to the chosen [IconShape] when drawn. */
    val adaptiveIcon: Boolean = false
)
