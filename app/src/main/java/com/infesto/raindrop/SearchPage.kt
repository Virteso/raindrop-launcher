package com.infesto.raindrop

import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.ui.AppListView
import com.infesto.raindrop.ui.Colors
import com.infesto.raindrop.ui.ItemCallbacks
import com.infesto.raindrop.ui.Look
import com.infesto.raindrop.ui.afterTextChanged
import com.infesto.raindrop.ui.circleRipple
import com.infesto.raindrop.ui.dp
import com.infesto.raindrop.ui.dpf
import com.infesto.raindrop.ui.layoutDirection
import com.infesto.raindrop.ui.pad
import com.infesto.raindrop.ui.roundRect
import com.infesto.raindrop.ui.setCursorColor
import com.infesto.raindrop.ui.withAlpha

/** Search: the search box over the list of matching apps. Opened by the home button. */
class SearchPage(private val activity: MainActivity, callbacks: ItemCallbacks) {
	val list = AppListView(activity, withHeaders = false).apply { this.callbacks = callbacks }

	private val field = EditText(activity).apply {
		hint = "Search apps..."
		setSingleLine()
		background = null
		pad(52, 0, 52, 0)
		gravity = Gravity.CENTER_VERTICAL
		afterTextChanged { update() }
		imeOptions = EditorInfo.IME_ACTION_GO
		setOnEditorActionListener { _, _, _ -> activity.model.search(text.toString()).firstOrNull()?.let { callbacks.onApp(it) }
		true }
	}
	private val icon = ImageView(activity).apply { setImageResource(R.drawable.ic_search) }
	private val clear = ImageView(activity).apply {
		setImageResource(R.drawable.ic_clear)
		contentDescription = "Clear search"
		scaleType = ImageView.ScaleType.CENTER
		background = circleRipple()
		setOnClickListener { field.setText("") }
	}

	/** The search field with a search icon and a clear button, shown over the results. */
	val box = FrameLayout(activity).apply {
		addView(field, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
		addView(icon, FrameLayout.LayoutParams(activity.dp(24), activity.dp(24), Gravity.CENTER_VERTICAL or Gravity.START).apply {
			marginStart = activity.dp(16)
		})
		addView(clear, FrameLayout.LayoutParams(activity.dp(48), activity.dp(48), Gravity.CENTER_VERTICAL or Gravity.END).apply {
			marginEnd = activity.dp(4)
		})
		visibility = View.GONE
		z = 4f
	}

	fun applyLook(look: Look, colors: Colors) {
		list.layoutDirection = look.style.layoutDirection
		list.look = look
		list.setBackgroundColor(colors.listBackground)
		// Translucent theme surface so the wallpaper shows through; text follows the theme
		box.background = roundRect(withAlpha(colors.surfaceContainer, 0.8f), activity.dpf(12f), colors.outline, activity.dp(1))
		field.setTextColor(colors.onBackground)
		field.setHintTextColor(colors.onSurfaceVariant)
		field.setCursorColor(colors.primary)
		val tint = ColorStateList.valueOf(colors.onBackground)
		icon.imageTintList = tint
		clear.imageTintList = tint
	}

	/** Shows the apps matching the current query. */
	fun update() {
		val query = field.text.toString()
		list.setItems(activity.model.search(query).map { LauncherItem.App(it) })
		clear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
	}

	fun layout(insetTop: Int, insetBottom: Int) {
		list.setPadding(0, insetTop + activity.dp(60), 0, insetBottom + activity.dp(16))
		box.layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, activity.dp(56)).apply {
			setMargins(activity.dp(16), insetTop, activity.dp(16), 0)
		}
	}

	fun open() {
		field.setText("")
		box.visibility = View.VISIBLE
		box.alpha = 0f
		box.animate().alpha(1f).setDuration(150)
		focus()
	}

	fun focus() {
		field.requestFocus()
		field.postDelayed({ keyboard().showSoftInput(field, 0) }, 100)
	}

	fun close() {
		keyboard().hideSoftInputFromWindow(field.windowToken, 0)
		field.clearFocus()
		box.animate().cancel()
		box.visibility = View.GONE
		field.setText("")
	}

	private fun keyboard() = activity.getSystemService(InputMethodManager::class.java)
}
