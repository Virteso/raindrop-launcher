package com.infesto.raindrop.data.models

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import com.infesto.raindrop.util.Data
import com.infesto.raindrop.util.Labeled

data class AppInfo(
	override val label: String,
	val packageName: String,
	val icon: Bitmap?
) : Data(), Labeled {
	val shader: BitmapShader? = icon?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
}
