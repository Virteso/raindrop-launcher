package com.infesto.raindrop.ui.components

import android.graphics.Matrix
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import com.infesto.raindrop.data.models.IconShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** The device's own icon mask (as used by the system launcher), from a throwaway adaptive icon. */
/** Defined in a 100x100 box. */
private val systemIconMask by lazy { AdaptiveIconDrawable(ColorDrawable(), ColorDrawable()).iconMask }

private val SystemIconShape = GenericShape { size, _ ->
    val path = android.graphics.Path(systemIconMask)
    path.transform(Matrix().apply { setScale(size.width / 100f, size.height / 100f) })
    addPath(path.asComposePath())
}

private const val SQUIRCLE_POINTS = 64

/** Superellipse |x|^4 + |y|^4 = 1: a square with smoothly rounded sides. */
private val SquircleShape = GenericShape { size, _ ->
    val rx = size.width / 2
    val ry = size.height / 2
    for (i in 0 until SQUIRCLE_POINTS) {
        val t = 2 * Math.PI * i / SQUIRCLE_POINTS
        val c = cos(t)
        val s = sin(t)
        // Exponent 2/n with n = 4
        val x = (rx + rx * sign(c) * abs(c).pow(0.5)).toFloat()
        val y = (ry + ry * sign(s) * abs(s).pow(0.5)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private val RoundedSquareShape = RoundedCornerShape(percent = 22)

val IconShape.shape: Shape
    get() = when (this) {
        IconShape.SYSTEM -> SystemIconShape
        IconShape.SQUIRCLE -> SquircleShape
        IconShape.ROUNDED_SQUARE -> RoundedSquareShape
    }
