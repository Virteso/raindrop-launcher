package com.infesto.raindrop.ui.components

import android.graphics.Matrix
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.infesto.raindrop.data.models.IconShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** The device's own icon mask (as used by the system launcher), from a throwaway adaptive icon. */
private object SystemIconShape : Shape {
    /** Defined in a 100x100 box. */
    private val mask = AdaptiveIconDrawable(ColorDrawable(), ColorDrawable()).iconMask

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = android.graphics.Path(mask)
        path.transform(Matrix().apply { setScale(size.width / 100f, size.height / 100f) })
        return Outline.Generic(path.asComposePath())
    }
}

/** Superellipse |x|^4 + |y|^4 = 1: a square with smoothly rounded sides. */
private object SquircleShape : Shape {
    private const val POINTS = 64

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val rx = size.width / 2
        val ry = size.height / 2
        val path = Path()
        for (i in 0 until POINTS) {
            val t = 2 * Math.PI * i / POINTS
            val c = cos(t)
            val s = sin(t)
            // Exponent 2/n with n = 4
            val x = (rx + rx * sign(c) * abs(c).pow(0.5)).toFloat()
            val y = (ry + ry * sign(s) * abs(s).pow(0.5)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

private val RoundedSquareShape = RoundedCornerShape(percent = 22)

val IconShape.shape: Shape
    get() = when (this) {
        IconShape.SYSTEM -> SystemIconShape
        IconShape.SQUIRCLE -> SquircleShape
        IconShape.ROUNDED_SQUARE -> RoundedSquareShape
    }
