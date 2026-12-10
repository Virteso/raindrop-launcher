package com.infesto.raindrop.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.IconShape
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.ListStyle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/** Height of an app/folder row in dp (times the app scale): 32dp icon + 2 x 8dp padding. */
const val ITEM_ROW_HEIGHT = 48

/** Fixed height of letter headers in dp (times the app scale), so scroll positions need no measuring. */
const val LETTER_HEADER_HEIGHT = 40

interface ItemCallbacks {
    fun onApp(app: AppInfo)
    fun onAppLong(app: AppInfo)
    fun onFolder(folder: LauncherItem.Folder)
    fun onFolderLong(folder: LauncherItem.Folder)
}

/** Draws app icons (all unmasked adaptive icons, cut to an [IconShape]) and folder tiles. Main thread only. */
object IconDraw {
    private const val SQUIRCLE_POINTS = 64

    /** The device's own icon mask in a 100x100 box. */
    private var systemMask: Path? = null
    /** The last built other shape (in a 100x100 box), rebuilt when the shape or roundness changes. */
    private val shapePath = Path()
    private var builtShape: IconShape? = null
    private var builtRoundness = 0f
    private val path = Path()
    private val matrix = Matrix()
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun shape(style: ListStyle): Path {
        val shape = style.iconShape
        // The device's own icon mask (as used by the system launcher), from a throwaway adaptive icon
        if (shape == IconShape.SYSTEM) {
            return systemMask ?: Path(AdaptiveIconDrawable(ColorDrawable(), ColorDrawable()).iconMask).also { systemMask = it }
        }
        val roundness = style.iconRoundness
        if (shape == builtShape && roundness == builtRoundness) return shapePath
        builtShape = shape
        builtRoundness = roundness
        shapePath.reset()
        if (shape == IconShape.SQUIRCLE) {
            // Superellipse |x|^n + |y|^n = 1, drawn with exponent 2/n: near 0 almost a square, 1 a
            // circle (0.5, i.e. n = 4, at the default roundness)
            val exponent = 0.1 + 0.9 * roundness
            for (i in 0 until SQUIRCLE_POINTS) {
                val t = 2 * Math.PI * i / SQUIRCLE_POINTS
                val c = cos(t)
                val s = sin(t)
                val x = (50 + 50 * sign(c) * abs(c).pow(exponent)).toFloat()
                val y = (50 + 50 * sign(s) * abs(s).pow(exponent)).toFloat()
                if (i == 0) shapePath.moveTo(x, y) else shapePath.lineTo(x, y)
            }
            shapePath.close()
        } else {
            // Corner radius from 0 (square) to half the side (circle)
            val radius = 50 * roundness
            shapePath.addRoundRect(0f, 0f, 100f, 100f, radius, radius, Path.Direction.CW)
        }
        return shapePath
    }

    /** Sets [path] to the style's icon shape at the given square. */
    private fun shapeAt(style: ListStyle, left: Float, top: Float, size: Float) {
        matrix.setScale(size / 100f, size / 100f)
        matrix.postTranslate(left, top)
        shape(style).transform(matrix, path)
    }

    fun drawApp(canvas: Canvas, app: AppInfo, left: Float, top: Float, size: Float, style: ListStyle) {
        val bitmap = app.icon ?: return
        val shader = app.shader ?: return
        matrix.setScale(size / bitmap.width, size / bitmap.height)
        matrix.postTranslate(left, top)
        shader.setLocalMatrix(matrix)
        shaderPaint.shader = shader
        shapeAt(style, left, top, size)
        canvas.drawPath(path, shaderPaint)
        shaderPaint.shader = null
    }

    /** A tile in the style's icon shape showing up to the first four app icons in a 2x2 grid. */
    fun drawFolder(canvas: Canvas, apps: List<AppInfo>, left: Float, top: Float, size: Float, style: ListStyle, background: Int) {
        shapeAt(style, left, top, size)
        fillPaint.color = background
        canvas.drawPath(path, fillPaint)
        // As in a 32 unit tile: 12 unit icons, 2 apart
        val cell = size * 12 / 32
        val gap = size * 2 / 32
        val start = (size - 2 * cell - gap) / 2
        for (i in 0 until minOf(4, apps.size)) {
            drawApp(canvas, apps[i], left + start + (i % 2) * (cell + gap), top + start + (i / 2) * (cell + gap), cell, style)
        }
    }
}

fun folderBackground(colors: Colors) = withAlpha(colors.surfaceVariant, 0.6f)

/** A fixed-size app icon or folder tile. */
@SuppressLint("ViewConstructor")
class IconView(context: Context, private val sizePx: Int) : View(context) {
    var app: AppInfo? = null
    var folderApps: List<AppInfo>? = null
    /** Gives the icon shape. */
    var style = ListStyle()
    var folderColor = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(sizePx, sizePx)

    override fun onDraw(canvas: Canvas) {
        val size = sizePx.toFloat()
        folderApps?.let { IconDraw.drawFolder(canvas, it, 0f, 0f, size, style, folderColor); return }
        app?.let { IconDraw.drawApp(canvas, it, 0f, 0f, size, style) }
    }
}

/**
 * One launcher list row, drawn directly (no child views): an app or folder (icon + label), a letter
 * header, or an action with a [Drawable] icon. Sized by the [Look]'s app scale. Mirrors itself in a
 * right-to-left layout.
 */
class ItemRow(context: Context) : View(context) {
    private var look: Look? = null
    var item: LauncherItem? = null
        private set
    private var label: String? = null
    private var drawable: Drawable? = null
    private var header = false
    private var showLabel = true
    /** Letter group of this row (alpha while scrubbing). */
    var letter: String? = null

    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    /** Label cut to the available width, cached until the label, look or width changes. */
    private var shownLabel: CharSequence? = null

    fun bindItem(item: LauncherItem, look: Look, showLabel: Boolean = true) {
        set(look, item.label, header = false)
        this.item = item
        this.showLabel = showLabel
        drawable = null
        contentDescription = item.label
    }

    fun bindHeader(text: String, look: Look) {
        set(look, text, header = true)
        item = null
        drawable = null
    }

    fun bindAction(text: String, icon: Drawable, look: Look) {
        set(look, text, header = false)
        item = null
        showLabel = true
        drawable = icon
    }

    private fun set(look: Look, label: String, header: Boolean) {
        val resize = this.look?.style?.appScale != look.style.appScale || this.header != header
        this.look = look
        this.label = label
        this.header = header
        shownLabel = null
        if (resize) requestLayout()
        invalidate()
    }

    override fun hasOverlappingRendering() = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val scale = look?.style?.appScale ?: 1f
        val height = density * (if (header) LETTER_HEADER_HEIGHT else ITEM_ROW_HEIGHT) * scale
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height.roundToInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        shownLabel = null
    }

    override fun onDraw(canvas: Canvas) {
        val look = look ?: return
        val colors = look.colors
        val scale = look.style.appScale
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val pad = 16 * density
        // x of something [w] wide placed [start] from the start edge
        fun x(start: Float, w: Float = 0f) = if (rtl) width - start - w else start

        if (header) {
            drawLabel(canvas, label ?: return, pad, look.indexFont, 16 * scale, colors.primary, rtl)
            return
        }
        val iconSize = 32 * density * scale
        val top = (height - iconSize) / 2
        val left = x(pad, iconSize)
        when (val item = item) {
            is LauncherItem.App -> IconDraw.drawApp(canvas, item.app, left, top, iconSize, look.style)
            is LauncherItem.Folder ->
                IconDraw.drawFolder(canvas, item.apps, left, top, iconSize, look.style, folderBackground(colors))
            null -> drawable?.let {
                val size = (24 * density).roundToInt()
                val l = (left + (iconSize - size) / 2).roundToInt()
                val t = (top + (iconSize - size) / 2).roundToInt()
                it.setBounds(l, t, l + size, t + size)
                it.setTint(colors.onBackground)
                it.draw(canvas)
            }
        }
        if (showLabel) {
            drawLabel(canvas, label ?: return, pad + iconSize + 16 * density * scale, look.appFont, 16 * scale, colors.onBackground, rtl)
        }
    }

    private fun drawLabel(canvas: Canvas, text: String, start: Float, typeface: Typeface, sizeSp: Float, color: Int, rtl: Boolean) {
        paint.typeface = typeface
        paint.textSize = context.spf(sizeSp)
        paint.color = color
        paint.textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        // Long names are cut to one line instead of growing the row
        val shown = shownLabel ?: TextUtils.ellipsize(text, paint, width - start - 16 * density, TextUtils.TruncateAt.END)
            .also { shownLabel = it }
        val baseline = height / 2f - (paint.ascent() + paint.descent()) / 2
        canvas.drawText(shown, 0, shown.length, if (rtl) width - start else start, baseline, paint)
    }
}
