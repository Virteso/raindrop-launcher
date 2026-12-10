package com.infesto.raindrop.data.models

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader

data class AppInfo(
	val label: String,
	val packageName: String,
	val icon: Bitmap?
) {
	val shader: BitmapShader? = icon?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
}
