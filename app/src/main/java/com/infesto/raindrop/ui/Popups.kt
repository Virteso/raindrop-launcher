package com.infesto.raindrop.ui

import android.app.Activity
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.infesto.raindrop.R
import com.infesto.raindrop.data.MAX_NAME_LENGTH
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.util.launchShortcut
import com.infesto.raindrop.util.shortcutIcon

/*
 * The launcher's menus and dialogs.
 */

/**
 * A sheet or dialog drawn over the launcher in the activity's own window. Unlike a Dialog this
 * creates no window, so it opens without a slow first frame, and it slides/fades in on the render
 * thread without relayouts.
 */
class Popup(
	private val holder: View,
	private val scrim: View,
	private val content: View,
	private val bottom: Boolean
) {
	var isShowing = false
		private set

	/** Adds it over everything in the activity. A dismissed dialog can be shown again. */
	fun show() {
		if (isShowing) return
		isShowing = true
		val context = content.context
		// Hides the search keyboard, as a dialog window taking the focus did
		context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(content.windowToken, 0)
		// Still closing when it's reopened right away
		scrim.animate().cancel()
		content.animate().cancel()
		(holder.parent as? ViewGroup)?.removeView(holder)
		holder.isEnabled = true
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
		Popups.opened(this)
	}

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
	}

	private companion object {
		const val ENTER_MS = 200L
		const val EXIT_MS = 150L
	}
}

/** Open popups, so back closes the top one, and they can all be closed (e.g. on the home button). */
object Popups {
	private val open = ArrayList<Popup>()
	/** Called when a popup opens or closes. */
	var onChange: () -> Unit = {}
	val isOpen get() = open.isNotEmpty()
	fun opened(popup: Popup) { open += popup; onChange() }
	fun closed(popup: Popup) { open -= popup; onChange() }
	fun dismissTop() = open.lastOrNull()?.dismiss()
	fun dismissAll() = ArrayList(open).forEach { it.dismiss() }
}

/** Shown when long-pressing empty space on the home screen. */
fun Ui.homeMenu(
	onEditPosition: () -> Unit,
	onAddWidget: () -> Unit,
	/** Removes the widget being shown, if it's another app's. */
	onRemoveWidget: (() -> Unit)?,
	onHomeSettings: () -> Unit,
	onLauncherSettings: () -> Unit
) {
	lateinit var dialog: Popup
	fun item(label: String, icon: Int, action: () -> Unit) = menuItem(label, icon, 12) { dialog.dismiss(); action() }
	val items = listOfNotNull(
		item("Edit home screen", R.drawable.ic_edit, onEditPosition),
		item("Add widget", R.drawable.ic_add, onAddWidget),
		onRemoveWidget?.let { item("Remove widget", R.drawable.ic_delete, it) },
		item("Home screen settings", R.drawable.ic_home, onHomeSettings),
		item("Raindrop settings", R.drawable.ic_settings, onLauncherSettings)
	)
	dialog = sheet(vertical(*items.toTypedArray()))
}

/**
 * An icon in an app or folder long-press menu. With a [badge], the icon is a folder with that small
 * icon (e.g. plus or cross) in its corner.
 */
class SheetAction(val icon: Int, val description: String, val badge: Int = 0, val run: () -> Unit)

/** Filled star when [isFavorite], outlined otherwise. */
fun favoriteAction(isFavorite: Boolean, run: () -> Unit) = SheetAction(
	if (isFavorite) R.drawable.ic_star else R.drawable.ic_star_border,
	if (isFavorite) "Remove from favorites" else "Add to favorites", run = run
)

/**
 * Long-press menu of an app or folder: its name, its [actions] as a row of evenly spread icons, the
 * app's own [shortcuts], and the launcher settings below. Any choice closes the sheet first.
 */
fun Ui.actionSheet(title: String, actions: List<SheetAction>, shortcuts: List<ShortcutInfo> = ArrayList(), onLauncherSettings: () -> Unit) {
	lateinit var dialog: Popup
	val row = horizontal().apply { pad(16, 0, 16, 0) }
	actions.forEach { action ->
		val button = if (action.badge == 0) {
			iconButton(action.icon, action.description) { dialog.dismiss(); action.run() }
		} else {
			folderButton(action.badge, action.description).apply { setOnClickListener { dialog.dismiss(); action.run() } }
		}
		row.addView(FrameLayout(context).apply {
			addView(button, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
		}, LinearLayout.LayoutParams(0, dp(48), 1f))
	}
	val titleView = text(title, 16f, typeface = Fonts.medium, singleLine = true).apply { gravity = Gravity.CENTER_HORIZONTAL; pad(24, 4, 24, 4) }
	val content = vertical(titleView, row, divider())
	shortcuts.forEach { shortcut ->
		val icon = ImageView(context).apply { setImageDrawable(shortcutIcon(context, shortcut)); layoutParams = lp(dp(24), dp(24)) }
		content.addView(menuItem((shortcut.longLabel ?: shortcut.shortLabel).toString(), icon, 12) { dialog.dismiss(); launchShortcut(context, shortcut) })
	}
	if (shortcuts.isNotEmpty()) content.addView(divider())
	content.addView(menuItem("Raindrop Settings", R.drawable.ic_list, 12) { dialog.dismiss(); onLauncherSettings() })
	dialog = sheet(content)
}

/** Folder icon with a small [badge] (e.g. plus or cross) in its bottom-right corner. */
private fun Ui.folderButton(badge: Int, description: String): View {
	val frame = FrameLayout(context)
	frame.addView(icon(R.drawable.ic_folder), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
	frame.addView(icon(badge, sizeDp = 14).apply {
		// Cut-out behind the badge so it reads clearly over the folder outline
		background = oval(colors.surfaceContainerLow)
		translationX = dpf(10f)
		translationY = dpf(10f)
	}, FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER))
	frame.contentDescription = description
	frame.background = circleRipple()
	return frame
}

/** An opened folder's [popup], which can be shown again. [refresh] updates its contents while it's open (null closes it). */
class FolderPopup(private val popup: Popup, private val scroll: View, val refresh: (LauncherItem.Folder?) -> Unit) {
	fun show() {
		scroll.scrollY = 0
		popup.show()
	}
}

/** Opens a folder: its apps in a popup card. */
fun Ui.folderDialog(
	folder: LauncherItem.Folder,
	look: Look,
	onAppClick: (AppInfo) -> Unit,
	onAppLongClick: (AppInfo) -> Unit
): FolderPopup {
	val list = vertical()
	val scroll = MaxHeightScrollView(context, dp(420)).apply { addView(list) }
	lateinit var dialog: Popup
	fun fill(folder: LauncherItem.Folder) {
		list.removeAllViews()
		if (folder.apps.isEmpty()) {
			list.addView(text("This folder is empty. Long-press an app and choose \"Add to folder\".", 14f, colors.onSurfaceVariant).apply { pad(24, 8, 24, 8) })
		}
		folder.apps.forEach { app ->
			list.addView(ItemRow(context).apply {
				bindItem(LauncherItem.App(app), look)
				background = ripple()
				setOnClickListener { dialog.dismiss(); onAppClick(app) }
				setOnLongClickListener { onAppLongClick(app); true }
			}, lp().apply { setMargins(dp(8), 0, dp(8), 0) })
		}
	}
	fill(folder)
	dialog = this.dialog(folder.label, scroll)
	return FolderPopup(dialog, scroll) { updated -> if (updated == null) dialog.dismiss() else if (dialog.isShowing) fill(updated) }
}

/**
 * Lets the user pick a folder for [app] (or start creating a new one), and asks whether the app
 * should also be hidden from the A-Z list.
 */
fun Ui.folderPicker(
	app: AppInfo,
	folders: List<LauncherItem.Folder>,
	isAppHidden: Boolean,
	style: ListStyle,
	onFolderSelected: (folderId: Int, hideFromList: Boolean) -> Unit,
	onNewFolder: (hideFromList: Boolean) -> Unit
) {
	lateinit var dialog: Popup
	var hide = false
	fun pickerRow(label: String, icon: View, onClick: () -> Unit) =
		horizontal(icon, space(16), text(label, singleLine = true)).apply { pad(24, 10, 24, 10); clickable { dialog.dismiss(); onClick() } }

	val list = vertical()
	folders.forEach { folder ->
		list.addView(pickerRow(folder.label, IconView(context, dp(32), folder, style, colors)) { onFolderSelected(folder.folder.id, hide) })
	}
	list.addView(pickerRow("New folder…", FrameLayout(context).apply {
		addView(icon(R.drawable.ic_add), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
		layoutParams = lp(dp(32), dp(32))
	}) { onNewFolder(hide) })
	val body = vertical(MaxHeightScrollView(context, dp(320)).apply { addView(list) })
	// Already-hidden apps stay hidden; only ask when it would change something
	if (!isAppHidden) {
		val box = checkBox(false)
		body.addView(divider())
		body.addView(horizontal(box, space(8), text("Hide app from app list")).apply { pad(16, 0, 24, 0); clickable { box.toggle(); hide = box.isChecked } })
	}
	dialog = this.dialog("Add \"${app.label}\" to folder", body, textButton("Cancel") { dialog.dismiss() })
}

/** Text input dialog for naming folders (create/rename) and renaming apps. */
fun Ui.nameDialog(
	title: String,
	initialName: String,
	confirmLabel: String,
	onConfirm: (String) -> Unit,
	placeholder: String = "Folder name",
	/** Whether an empty name can be confirmed (e.g. to restore an app's own name). */
	allowBlank: Boolean = false
) {
	lateinit var dialog: Popup
	val counter = text("", 12f, colors.onSurfaceVariant).apply { pad(16, 4, 0, 0) }
	val field = textField(initialName.take(MAX_NAME_LENGTH), placeholder).apply {
		filters = arrayOf(InputFilter.LengthFilter(MAX_NAME_LENGTH))
		inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
		imeOptions = EditorInfo.IME_ACTION_DONE
	}
	lateinit var confirm: View
	fun canConfirm() = allowBlank || field.text.isNotBlank()
	fun update() {
		counter.text = "%d / %d".format(field.text.length, MAX_NAME_LENGTH)
		confirm.isEnabled = canConfirm()
		confirm.alpha = if (canConfirm()) 1f else 0.38f
	}

	fun done() {
		if (!canConfirm()) return
		dialog.dismiss()
		onConfirm(field.text.toString())
	}
	confirm = textButton(confirmLabel) { done() }
	field.setOnEditorActionListener { _, _, _ -> done(); true }
	field.afterTextChanged { update() }
	update()
	val body = vertical(field, counter).apply { pad(24, 0, 24, 0) }
	dialog = this.dialog(title, body, textButton("Cancel") { dialog.dismiss() }, confirm)
	field.setSelection(field.text.length)
	field.requestFocus()
	// Once the field is attached and focused
	field.post { context.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0) }
}

/** Outlined single-line text field in the theme's colors. */
fun Ui.textField(value: String, hint: String) = EditText(context).apply {
	setText(value)
	this.hint = hint
	setSingleLine()
	setTextColor(colors.onBackground)
	setHintTextColor(colors.onSurfaceVariant)
	background = roundRect(Color.TRANSPARENT, dpf(4f), colors.outline, dp(1))
	pad(16, 14, 16, 14)
	setCursorColor(colors.primary)
}

fun Ui.defaultLauncherDialog(onSettings: () -> Unit) = confirmDialog(
	"Set as Default Launcher",
	"Raindrop Launcher is not currently set as your default home app. Would you like to set it now?",
	"Later", "Settings", onSettings
)

/** Explains why the media controls need notification access; [onAllow] turns them on and opens the system screen. */
fun Ui.mediaAccessDialog(onAllow: () -> Unit) = confirmDialog(
	"Media Controls",
	"Raindrop can show controls for music and other playing media on the home screen. Android only " +
		"shares what's playing with apps that have notification access. Raindrop doesn't read or store " +
		"your notifications.",
	"Not now", "Allow", onAllow
)

/** A dialog with a [message] and two buttons: [cancel] just closes it, [confirm] closes it and runs [onConfirm]. */
private fun Ui.confirmDialog(title: String, message: String, cancel: String, confirm: String, onConfirm: () -> Unit) {
	lateinit var dialog: Popup
	val body = text(message, 14f, colors.onSurfaceVariant).apply { pad(24, 0, 24, 0) }
	dialog = this.dialog(title, body, textButton(cancel) { dialog.dismiss() }, textButton(confirm) { dialog.dismiss(); onConfirm() })
}
