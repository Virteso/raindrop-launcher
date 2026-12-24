package com.infesto.raindrop.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.IconShape
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.ListAlign
import com.infesto.raindrop.data.models.ListStyle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Height (px) of an app/folder row, or of a letter [header], including the space between rows.
 * Fixed, so scroll positions need no measuring.
 */
fun rowHeight(context: Context, style: ListStyle, header: Boolean = false): Int {
	val text = context.spf(style.textSize * 1.5f)
	val content = if (header) text else maxOf(text, context.dpf(style.iconSize.toFloat()))
	return Math.round(content + context.dpf(style.rowSpacing.toFloat()))
}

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

/** A fixed-size app icon or folder tile, in [style]'s icon shape. */
@SuppressLint("ViewConstructor")
class IconView(
	context: Context,
	private val sizePx: Int,
	private val item: LauncherItem,
	private val style: ListStyle,
	colors: Colors
) : View(context) {
	private val folderColor = folderBackground(colors)

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(sizePx, sizePx)

	override fun onDraw(canvas: Canvas) {
		val size = sizePx.toFloat()
		when (item) {
			is LauncherItem.App -> IconDraw.drawApp(canvas, item.app, 0f, 0f, size, style)
			is LauncherItem.Folder -> IconDraw.drawFolder(canvas, item.apps, 0f, 0f, size, style, folderColor)
		}
	}
}

/**
 * One launcher list row, drawn directly (no child views): an app or folder (icon + label), a letter
 * header, or an action with a [Drawable] icon. Sizes, icon side and alignment come from the [Look].
 */
class ItemRow(context: Context) : View(context) {
	private var look: Look? = null
	var item: LauncherItem? = null
		private set
	private var label: String? = null
	private var drawable: Drawable? = null
	private var header = false
	private var showLabel = true

	/** Null: aligned like the app list. */
	var align: ListAlign? = null

	/** Letter group of this row (alpha while scrubbing). */
	var letter: Char? = null

	private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
	private val density = resources.displayMetrics.density

	/** Label cut to the available width, cached until the label, look or width changes. */
	private var shownLabel: CharSequence? = null

	fun bindItem(item: LauncherItem, look: Look, showLabel: Boolean = true) {
		set(look, item.label, header = false)
		this.item = item
		this.showLabel = showLabel
		drawable = null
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
		val resize = this.look !== look || this.header != header
		this.look = look
		this.label = label
		contentDescription = label
		this.header = header
		shownLabel = null
		if (resize) requestLayout()
		invalidate()
	}

	override fun hasOverlappingRendering() = false

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), look?.let { rowHeight(context, it.style, header) } ?: 0)
	}

	override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
		shownLabel = null
	}

	override fun onDraw(canvas: Canvas) {
		val look = look ?: return
		val style = look.style
		val colors = look.colors
		val pad = 16 * density
		// The room the icon takes beside the label; headers have no icon
		val iconSize = if (header) 0f else style.iconSize * density
		val gap = if (header || !showLabel) 0f else pad

		var labelWidth = 0f
		var shown: CharSequence = ""
		if (header || showLabel) {
			paint.typeface = if (header) look.indexFont else look.appFont
			paint.textSize = context.spf(style.textSize.toFloat())
			paint.color = if (header) colors.primary else colors.onBackground
			// Long names are cut to one line instead of growing the row
			shown = shownLabel ?: TextUtils.ellipsize(
				label ?: return,
				paint,
				width - 2 * pad - iconSize - gap,
				TextUtils.TruncateAt.END
			).also { shownLabel = it }
			labelWidth = paint.measureText(shown, 0, shown.length)
		}

		// Icon and label are aligned together
		val total = iconSize + gap + labelWidth
		val start = when (align ?: style.listAlign) {
			ListAlign.LEFT -> pad
			ListAlign.CENTER -> (width - total) / 2
			ListAlign.RIGHT -> width - pad - total
		}
		val left = if (style.iconRight) start + labelWidth + gap else start
		val top = (height - iconSize) / 2
		when (val item = item) {
			is LauncherItem.App -> IconDraw.drawApp(canvas, item.app, left, top, iconSize, style)

			is LauncherItem.Folder ->
				IconDraw.drawFolder(canvas, item.apps, left, top, iconSize, style, folderBackground(colors))

			null -> drawable?.let {
				val size = Math.round(24 * density)
				val l = Math.round(left + (iconSize - size) / 2)
				val t = Math.round(top + (iconSize - size) / 2)
				it.setBounds(l, t, l + size, t + size)
				it.setTint(colors.onBackground)
				it.draw(canvas)
			}
		}
		val textX = if (style.iconRight) start else start + iconSize + gap
		val baseline = height / 2f - (paint.ascent() + paint.descent()) / 2
		canvas.drawText(shown, 0, shown.length, textX, baseline, paint)
	}
}
