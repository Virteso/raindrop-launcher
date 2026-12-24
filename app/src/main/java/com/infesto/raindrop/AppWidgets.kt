package com.infesto.raindrop

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.ui.MaxHeightScrollView
import com.infesto.raindrop.ui.Popup
import com.infesto.raindrop.ui.Popups
import com.infesto.raindrop.ui.WidgetHostView
import com.infesto.raindrop.ui.lp
import com.infesto.raindrop.ui.pad
import java.util.Collections

/**
 * Other apps' widgets in the home screen's widget section: hosting them, adding one (pick, get the
 * permission to bind it, let it configure itself) and removing one.
 */
class AppWidgets(private val activity: MainActivity) {
	private val manager = AppWidgetManager.getInstance(activity)
	private val host = object : AppWidgetHost(activity, HOST_ID) {
		override fun onCreateView(context: Context, id: Int, info: AppWidgetProviderInfo?) =
			WidgetHostView(context)
	}

	/** The widget being added while the bind permission or its configure screen is open. */
	private var pending = AppWidgetManager.INVALID_APPWIDGET_ID

	/** Keeps [pending] if the activity is recreated while the widget's configure screen is open. */
	fun saveState(state: Bundle) = state.putInt(PENDING, pending)

	/** Before [startListening], which drops widgets that are neither pending nor on the home screen. */
	fun restoreState(state: Bundle?) {
		if (state != null) pending = state.getInt(PENDING, pending)
	}

	fun startListening() {
		host.startListening()
		// Drops widgets that never made it to the home screen (e.g. their configure screen crashed):
		// the system keeps them bound, and their app keeps updating them, at no size (VLC crashes)
		val kept = activity.model.homeWidgets
		host.appWidgetIds.forEach { if (it !in kept && it != pending) host.deleteAppWidgetId(it) }
	}

	fun stopListening() = host.stopListening()

	/** The widget [id] at its smallest height (until it's resized), or null if its app is gone. */
	fun createView(id: Int): WidgetHostView? {
		val info = manager.getAppWidgetInfo(id) ?: return null
		return (host.createView(activity, id, info) as WidgetHostView).apply {
			layoutParams = lp(height = info.minHeight + paddingTop + paddingBottom)
		}
	}

	/**
	 * A sheet with every app's widgets; picking one adds it. Their names and icons are slow to load, so
	 * that's done in the background; the sheet isn't opened if the user has moved on by then.
	 */
	fun pick() = Thread {
		val pm = activity.packageManager
		val density = activity.resources.displayMetrics.densityDpi
		// (size) Collections.sort, not sortedBy: see Small.kt
		val widgets = manager.installedProviders
			.mapTo(ArrayList()) { info ->
				val label = info.loadLabel(pm)
				// Android 11 can't tell the widget's app: just the widget's name then
				val app = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) label
				else info.activityInfo.applicationInfo.loadLabel(pm).toString()
				WidgetChoice(if (label == app) app else "$app: $label", info.loadIcon(activity, density), info)
			}
		Collections.sort(widgets) { a, b -> a.label.lowercase().compareTo(b.label.lowercase()) }
		activity.runOnUiThread {
			if (!activity.isDestroyed && activity.state == LauncherState.MAIN && !activity.settings.isOpen &&
				!Popups.isOpen && !activity.home.isEditing && !activity.home.isResizing
			) showChoices(widgets)
		}
	}.start()

	private class WidgetChoice(val label: String, val icon: Drawable?, val info: AppWidgetProviderInfo)

	private fun showChoices(widgets: List<WidgetChoice>) {
		val ui = activity.ui()
		lateinit var sheet: Popup
		val list = ui.vertical()
		widgets.forEach { choice ->
			val icon = ImageView(activity).apply {
				setImageDrawable(choice.icon)
				layoutParams = LinearLayout.LayoutParams(ui.dp(32), ui.dp(32))
			}
			list.addView(ui.menuItem(choice.label, icon, 12) { sheet.dismiss(); add(choice.info) })
		}
		if (list.childCount == 0) list.addView(ui.text("No widgets installed").apply {
			pad(24, 16, 24, 16)
		})
		sheet = ui.sheet(ui.vertical(
			ui.sectionTitle("Add widget"),
			MaxHeightScrollView(activity, ui.dp(420)).apply { addView(list) }
		))
	}

	private fun add(info: AppWidgetProviderInfo) {
		val id = host.allocateAppWidgetId()
		pending = id
		val options = sizeOptions(info)
		if (manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, options)) {
			configure(id, info)
		} else {
			// Asks the user to allow the launcher to add widgets
			activity.startActivityForResult(
				Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
					.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
					.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
					.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
					.putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options),
				REQUEST_BIND
			)
		}
	}

	/**
	 * The size it will be shown at (full width, smallest height), in dp. Given when binding, as some
	 * widgets lay themselves out right away (and in their configure screen): with no size they get
	 * 0 and crash (VLC). The real size follows once it's laid out (see [WidgetHostView]).
	 */
	private fun sizeOptions(info: AppWidgetProviderInfo): Bundle {
		val density = activity.resources.displayMetrics.density
		val width = (activity.resources.displayMetrics.widthPixels / density).toInt()
		val height = (info.minHeight / density).toInt()
		return Bundle().apply {
			putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
			putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
			putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
			putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
		}
	}

	@SuppressLint("InlinedApi") // Before API 31 the flag is just never set
	private fun configure(id: Int, info: AppWidgetProviderInfo) {
		val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
		if (info.configure == null || optional) return added(id)
		try {
			host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_CONFIGURE, null)
		} catch (_: ActivityNotFoundException) {
			added(id)
		} catch (_: SecurityException) {
			// Its configure screen can't be opened from here: add it unconfigured
			added(id)
		}
	}

	private fun added(id: Int) {
		pending = AppWidgetManager.INVALID_APPWIDGET_ID
		activity.model.addHomeWidget(id)
	}

	/**
	 * The sizes widget [id] shown in [view] can be resized to, as the widget editor takes them: min and
	 * max width, min and max height (at most [maxHeight] unless it says), then its padding across and
	 * down, in px. An axis it can't be resized in keeps its size.
	 */
	fun sizeLimits(id: Int, view: View, maxHeight: Int): IntArray {
		val padX = view.paddingLeft + view.paddingRight
		val padY = view.paddingTop + view.paddingBottom
		val info = manager.getAppWidgetInfo(id)
			?: return intArrayOf(view.width, view.width, view.height, view.height, padX, padY)
		val s = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
		val minWidth = (if (info.minResizeWidth in 1 until info.minWidth) info.minResizeWidth else info.minWidth) + padX
		val minHeight = (if (info.minResizeHeight in 1 until info.minHeight) info.minResizeHeight else info.minHeight) + padY
		val maxWidth = if (s && info.maxResizeWidth > 0) maxOf(minWidth, info.maxResizeWidth + padX) else Int.MAX_VALUE
		val maxH = maxOf(minHeight, if (s && info.maxResizeHeight > 0) info.maxResizeHeight + padY else maxHeight)
		val across = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
		val down = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
		return intArrayOf(
			if (across) minWidth else view.width, if (across) maxWidth else view.width,
			if (down) minHeight else view.height, if (down) maxH else view.height,
			padX, padY
		)
	}

	fun remove(id: Int) {
		host.deleteAppWidgetId(id)
		activity.model.removeHomeWidget(id)
	}

	/** Handles the bind and configure results; false for other requests. */
	fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
		if (requestCode != REQUEST_BIND && requestCode != REQUEST_CONFIGURE) return false
		val id = pending
		pending = AppWidgetManager.INVALID_APPWIDGET_ID
		if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return true
		val info = manager.getAppWidgetInfo(id)
		when {
			resultCode != Activity.RESULT_OK || info == null -> host.deleteAppWidgetId(id)
			requestCode == REQUEST_BIND -> {
				pending = id
				configure(id, info)
			}

			else -> added(id)
		}
		return true
	}

	private companion object {
		const val HOST_ID = 1
		const val PENDING = "pending_widget"
		const val REQUEST_BIND = 101
		const val REQUEST_CONFIGURE = 102
	}
}
