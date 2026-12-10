package com.infesto.raindrop.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

/*
 * Small helpers for building the UI in code with framework views (no layout XML, no libraries).
 */

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
fun Context.dpf(value: Float): Float = value * resources.displayMetrics.density
fun Context.spf(value: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

fun roundRect(color: Int, radius: Float, strokeColor: Int = 0, strokeWidth: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
}

fun oval(color: Int, strokeColor: Int = 0, strokeWidth: Int = 0) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
    if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
}

/** Touch feedback over [content], bounded by it (or by the view when there's no content). */
fun ripple(content: Drawable? = null): Drawable =
    RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, if (content == null) ColorDrawable(Color.WHITE) else null)

/** Unbounded circular feedback, for icon buttons without a background. */
fun circleRipple(): Drawable = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, null)

/** [on] when checked, [off] otherwise. */
fun checkedTint(on: Int, off: Int) = ColorStateList(
    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(on, off)
)

fun lp(width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT) = LinearLayout.LayoutParams(width, height)

/** Fills the remaining width of a horizontal layout. */
fun View.weighted(): View = apply { layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f) }

fun View.clickable(onClick: () -> Unit): View = apply {
    background = ripple()
    setOnClickListener { onClick() }
}

/** Clips the view (and its content) to a rounded rectangle. */
fun View.clipToRoundRect(radius: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
    }
    clipToOutline = true
}

fun EditText.afterTextChanged(block: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
    override fun afterTextChanged(s: Editable?) = block(s.toString())
})

/** A 2dp text cursor in [color] (the theme's accent is used before Android 10). */
fun EditText.setCursorColor(color: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        textCursorDrawable = roundRect(color, 0f).apply { setSize(context.dp(2), 0) }
    }
}

/**
 * A sheet or dialog drawn over the launcher in the activity's own window. Unlike a Dialog this
 * creates no window, so it opens without a slow first frame, and it slides/fades in on the render
 * thread without relayouts.
 */
class Popup(
    private val holder: View,
    private val scrim: View,
    private val content: View,
    private val bottom: Boolean,
    private val onDismiss: () -> Unit
) {
    var isShowing = true
        private set

    fun dismiss() {
        if (!isShowing) return
        isShowing = false
        Popups.closed(this)
        content.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(holder.windowToken, 0)
        holder.isEnabled = false
        scrim.animate().alpha(0f).setDuration(EXIT_MS)
        val out = content.animate().setDuration(EXIT_MS)
        if (bottom) out.translationY(content.height.toFloat()) else out.alpha(0f)
        out.withEndAction { (holder.parent as? ViewGroup)?.removeView(holder) }
        onDismiss()
    }

    private companion object {
        const val EXIT_MS = 150L
    }
}

/** Open popups, so back closes the top one and they can all be closed (e.g. on the home button). */
object Popups {
    private val open = ArrayList<Popup>()
    /** Called when a popup opens or closes. */
    var onChange: () -> Unit = {}

    val isOpen get() = open.isNotEmpty()

    fun opened(popup: Popup) {
        open += popup
        onChange()
    }

    fun closed(popup: Popup) {
        open -= popup
        onChange()
    }

    fun dismissTop() = open.lastOrNull()?.dismiss()

    fun dismissAll() = open.toList().forEach { it.dismiss() }
}

/** A ScrollView no taller than [maxHeight] px. */
@SuppressLint("ViewConstructor")
class MaxHeightScrollView(context: Context, private val maxHeight: Int) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.getSize(heightMeasureSpec)
        val limit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxHeight
        else minOf(size, maxHeight)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
    }
}

/** View builders in the given [colors]. */
class Ui(val context: Context, val colors: Colors) {
    fun dp(value: Int) = context.dp(value)
    fun dpf(value: Float) = context.dpf(value)

    fun text(
        value: CharSequence,
        sizeSp: Float = 16f,
        color: Int = colors.onBackground,
        typeface: Typeface? = null,
        singleLine: Boolean = false
    ) = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        if (typeface != null) this.typeface = typeface
        if (singleLine) {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    fun icon(res: Int, color: Int = colors.onBackground, sizeDp: Int = 24) = ImageView(context).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color)
        layoutParams = lp(dp(sizeDp), dp(sizeDp))
    }

    fun vertical(vararg children: View) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        children.forEach { addView(it) }
    }

    fun horizontal(vararg children: View) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        children.forEach { addView(it) }
    }

    fun space(widthDp: Int = 0, heightDp: Int = 0) = View(context).apply { layoutParams = lp(dp(widthDp), dp(heightDp)) }

    /** Icon, label, click: settings and popup menu entries. */
    fun menuItem(label: String, icon: View, verticalPaddingDp: Int = 16, onClick: () -> Unit): View =
        horizontal(icon, space(16), text(label)).apply {
            setPadding(dp(24), dp(verticalPaddingDp), dp(24), dp(verticalPaddingDp))
            clickable(onClick)
        }

    fun menuItem(label: String, iconRes: Int, verticalPaddingDp: Int = 16, onClick: () -> Unit) =
        menuItem(label, icon(iconRes), verticalPaddingDp, onClick)

    fun sectionTitle(value: String) = text(value, 16f, colors.primary, Fonts.medium).apply {
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    fun divider() = View(context).apply {
        setBackgroundColor(withAlpha(colors.outline, 0.35f))
        layoutParams = lp(MATCH_PARENT, dp(1)).apply { setMargins(0, dp(8), 0, dp(8)) }
    }

    fun switchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        @Suppress("UseSwitchCompatOrMaterialCode") // framework widget: no library
        val switch = Switch(context).apply {
            isChecked = checked
            thumbTintList = checkedTint(colors.primary, colors.outline)
            trackTintList = checkedTint(withAlpha(colors.primary, 0.5f), colors.surfaceVariant)
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        return horizontal(text(label).weighted(), switch).apply {
            setPadding(dp(24), dp(12), dp(24), dp(12))
            clickable { switch.toggle() }
        }
    }

    fun radio(selected: Boolean) = RadioButton(context).apply {
        isChecked = selected
        buttonTintList = checkedTint(colors.primary, colors.onSurfaceVariant)
        isClickable = false
        isFocusable = false
    }

    fun checkBox(checked: Boolean) = CheckBox(context).apply {
        isChecked = checked
        buttonTintList = checkedTint(colors.primary, colors.onSurfaceVariant)
        isClickable = false
        isFocusable = false
    }

    fun choiceRow(
        label: String,
        selected: Boolean,
        typeface: Typeface? = null,
        trailing: View? = null,
        onClick: () -> Unit
    ): View = horizontal(radio(selected), space(8), text(label, typeface = typeface, singleLine = true).weighted()).apply {
        if (trailing != null) addView(trailing)
        setPadding(dp(24), dp(4), dp(24), dp(4))
        minimumHeight = dp(48)
        clickable(onClick)
    }

    /**
     * A slider from [min] to [maxValue]. With [steps] > 0 it snaps to that many values between the ends.
     * [onChange] follows the drag; [onDone] is called when it's let go.
     */
    fun seekBar(
        value: Float,
        min: Float,
        maxValue: Float,
        steps: Int,
        onChange: (Float) -> Unit,
        onDone: () -> Unit
    ) = SeekBar(context).apply {
        max = if (steps > 0) steps + 1 else 1000
        val span = maxValue - min
        progress = ((value - min) / span * max).roundToInt()
        progressTintList = ColorStateList.valueOf(colors.primary)
        thumbTintList = ColorStateList.valueOf(colors.primary)
        progressBackgroundTintList = ColorStateList.valueOf(colors.surfaceVariant)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) onChange(min + span * progress / max)
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) = onDone()
        })
    }

    /** Label, value as a percentage (or [offText] at 0) and a slider. */
    fun percentSlider(
        label: String,
        value: Float,
        min: Float,
        max: Float,
        steps: Int,
        offText: String? = null,
        onChange: (Float) -> Unit,
        onDone: () -> Unit
    ): View {
        fun format(v: Float) = (v * 100).roundToInt().let { if (it == 0 && offText != null) offText else "$it%" }
        val valueText = text(format(value), 14f, colors.onSurfaceVariant)
        val bar = seekBar(value, min, max, steps, { valueText.text = format(it); onChange(it) }, onDone)
        return vertical(text(label), valueText, bar).apply { setPadding(dp(24), dp(8), dp(24), dp(8)) }
    }

    enum class ButtonStyle { FILLED, TONAL, PLAIN }

    /** Round icon button: 40dp filled/tonal, or a 48dp plain one. */
    fun iconButton(res: Int, description: String, style: ButtonStyle = ButtonStyle.PLAIN, onClick: () -> Unit) =
        ImageView(context).apply {
            setImageResource(res)
            contentDescription = description
            scaleType = ImageView.ScaleType.CENTER
            val (bg, fg) = when (style) {
                ButtonStyle.FILLED -> colors.primary to colors.onPrimary
                ButtonStyle.TONAL -> colors.secondaryContainer to colors.onSecondaryContainer
                ButtonStyle.PLAIN -> 0 to colors.onBackground
            }
            imageTintList = ColorStateList.valueOf(fg)
            background = if (style == ButtonStyle.PLAIN) circleRipple() else ripple(oval(bg))
            val size = dp(if (style == ButtonStyle.PLAIN) 48 else 40)
            layoutParams = lp(size, size)
            setOnClickListener { onClick() }
        }

    fun textButton(label: String, onClick: () -> Unit) =
        text(label, 14f, colors.primary, Fonts.medium).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = ripple()
            setOnClickListener { onClick() }
        }

    /** Bottom sheet with a drag handle look; dismissed by tapping outside or back. */
    fun sheet(content: View): Popup {
        val handle = View(context).apply {
            background = roundRect(withAlpha(colors.onSurfaceVariant, 0.4f), dpf(2f))
            layoutParams = lp(dp(32), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, dp(16), 0, dp(16))
            }
        }
        val root = vertical(handle, content).apply { setPadding(0, 0, 0, dp(32)) }
        val radius = dpf(28f)
        return showPopup(root, GradientDrawable().apply {
            setColor(this@Ui.colors.surfaceContainerLow)
            cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
        }, bottom = true)
    }

    /** Centered dialog with an optional title and buttons at the end. */
    fun dialog(title: String?, body: View?, vararg buttons: View, onDismiss: () -> Unit = {}): Popup {
        val root = vertical().apply { setPadding(0, dp(24), 0, dp(16)) }
        if (title != null) {
            root.addView(text(title, 22f, colors.onBackground, singleLine = true).apply {
                setPadding(dp(24), 0, dp(24), dp(16))
            })
        }
        if (body != null) root.addView(body)
        if (buttons.isNotEmpty()) {
            root.addView(horizontal(*buttons).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(16), 0)
            })
        }
        return showPopup(root, roundRect(colors.surfaceContainerHigh, dpf(28f)), bottom = false, onDismiss)
    }

    /**
     * Adds [content] over everything in the activity: a dimming scrim (tap to dismiss) under a frame
     * padded clear of the system bars and keyboard, holding the content at the bottom or centered.
     */
    @Suppress("DEPRECATION") // system window insets, before Android 11
    private fun showPopup(content: View, background: Drawable, bottom: Boolean, onDismiss: () -> Unit = {}): Popup {
        val holder = FrameLayout(context)
        val scrim = View(context).apply {
            setBackgroundColor(withAlpha(Color.BLACK, 0.5f))
            alpha = 0f
        }
        // Not clickable, so taps beside the content fall through to the scrim
        val frame = FrameLayout(context)
        content.background = background
        content.isClickable = true // taps on the content don't reach the scrim
        frame.addView(content, if (bottom) {
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM)
        } else {
            val width = minOf(context.resources.displayMetrics.widthPixels - dp(48), dp(560))
            FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.CENTER)
        })
        holder.addView(scrim)
        holder.addView(frame)
        holder.setOnApplyWindowInsetsListener { _, insets ->
            val (top, bottomInset) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                bars.top to maxOf(bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom)
            } else {
                insets.systemWindowInsetTop to insets.systemWindowInsetBottom
            }
            frame.setPadding(0, top, 0, bottomInset)
            insets
        }

        val popup = Popup(holder, scrim, content, bottom, onDismiss)
        scrim.setOnClickListener { popup.dismiss() }
        // Hides the search keyboard, as a dialog window taking the focus did
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(content.windowToken, 0)
        (context as Activity).findViewById<ViewGroup>(android.R.id.content).addView(holder)
        holder.requestApplyInsets()

        scrim.animate().alpha(1f).setDuration(ENTER_MS)
        if (bottom) {
            // Slides up by its own height, known once laid out (before the first draw). The tag marks
            // that it started, so later relayouts (e.g. the keyboard) don't restart it.
            content.addOnLayoutChangeListener { view, _, top, _, bottomEdge, _, _, _, _ ->
                if (view.tag == null) {
                    view.tag = true
                    view.translationY = (bottomEdge - top).toFloat()
                    view.animate().translationY(0f).setDuration(ENTER_MS)
                }
            }
        } else {
            content.alpha = 0f
            content.scaleX = 0.9f
            content.scaleY = 0.9f
            content.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ENTER_MS)
        }
        Popups.opened(popup)
        return popup
    }

    private companion object {
        const val ENTER_MS = 200L
    }
}
