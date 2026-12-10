package com.infesto.raindrop.ui

import android.graphics.Color
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.infesto.raindrop.R
import com.infesto.raindrop.data.MAX_NAME_LENGTH
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.LauncherItem

/*
 * The launcher's menus and dialogs.
 */

/** Shown when long-pressing empty space on the home screen. */
fun Ui.homeMenu(onEditPosition: () -> Unit, onHomeSettings: () -> Unit, onLauncherSettings: () -> Unit) {
    lateinit var dialog: Popup
    fun item(label: String, icon: Int, action: () -> Unit) = menuItem(label, icon, 12) { dialog.dismiss(); action() }
    dialog = sheet(vertical(
        item("Edit favorites position", R.drawable.ic_edit, onEditPosition),
        item("Home screen settings", R.drawable.ic_home, onHomeSettings),
        item("Raindrop settings", R.drawable.ic_settings, onLauncherSettings)
    ))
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
 * Long-press menu of an app or folder: its name, its [actions] as a row of evenly spread icons, and
 * the launcher settings below. Any choice closes the sheet first.
 */
fun Ui.actionSheet(title: String, actions: List<SheetAction>, onLauncherSettings: () -> Unit) {
    lateinit var dialog: Popup
    val row = horizontal().apply { setPadding(dp(16), 0, dp(16), 0) }
    actions.forEach { action ->
        val button = if (action.badge == 0) {
            iconButton(action.icon, action.description) { dialog.dismiss(); action.run() }
        } else {
            folderButton(action.badge, action.description).apply {
                setOnClickListener { dialog.dismiss(); action.run() }
            }
        }
        row.addView(FrameLayout(context).apply {
            addView(button, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
    }
    val titleView = text(title, 16f, typeface = Fonts.medium, singleLine = true).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24), dp(4), dp(24), dp(4))
    }
    dialog = sheet(vertical(
        titleView, row, divider(),
        menuItem("Raindrop Settings", R.drawable.ic_list, 12) { dialog.dismiss(); onLauncherSettings() }
    ))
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

/**
 * Opened folder: its apps in a popup card. Returns a function that refreshes it with the folder's
 * current contents (null closes it).
 */
fun Ui.folderDialog(
    folder: LauncherItem.Folder,
    look: Look,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit,
    onDismiss: () -> Unit
): (LauncherItem.Folder?) -> Unit {
    val list = vertical()
    val scroll = MaxHeightScrollView(context, dp(420)).apply { addView(list) }
    lateinit var dialog: Popup
    fun fill(folder: LauncherItem.Folder) {
        list.removeAllViews()
        if (folder.apps.isEmpty()) {
            list.addView(text("This folder is empty. Long-press an app and choose \"Add to folder\".", 14f, colors.onSurfaceVariant).apply {
                setPadding(dp(24), dp(8), dp(24), dp(8))
            })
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
    dialog = this.dialog(folder.label, scroll, onDismiss = onDismiss)
    return { updated -> if (updated == null) dialog.dismiss() else if (dialog.isShowing) fill(updated) }
}

/**
 * Lets the user pick a folder for [app] (or start creating a new one), and asks whether the app
 * should also be hidden from the A-Z list.
 */
fun Ui.folderPicker(
    app: AppInfo,
    folders: List<AppFolder>,
    appsByPackage: Map<String, AppInfo>,
    isAppHidden: Boolean,
    style: ListStyle,
    onFolderSelected: (folderId: Int, hideFromList: Boolean) -> Unit,
    onNewFolder: (hideFromList: Boolean) -> Unit
) {
    lateinit var dialog: Popup
    var hide = false
    fun pickerRow(label: String, icon: View, onClick: () -> Unit) =
        horizontal(icon, space(16), text(label, singleLine = true)).apply {
            setPadding(dp(24), dp(10), dp(24), dp(10))
            clickable { dialog.dismiss(); onClick() }
        }

    val list = vertical()
    folders.forEach { folder ->
        val icon = IconView(context, dp(32)).apply {
            folderApps = folder.packageNames.mapNotNull { appsByPackage[it] }
            this.style = style
            folderColor = folderBackground(colors)
        }
        list.addView(pickerRow(folder.label, icon) { onFolderSelected(folder.id, hide) })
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
        body.addView(horizontal(box, space(8), text("Hide app from app list")).apply {
            setPadding(dp(16), 0, dp(24), 0)
            clickable {
                box.toggle()
                hide = box.isChecked
            }
        })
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
    val counter = text("", 12f, colors.onSurfaceVariant).apply { setPadding(dp(16), dp(4), 0, 0) }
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
    val body = vertical(field, counter).apply { setPadding(dp(24), 0, dp(24), 0) }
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
    setPadding(dp(16), dp(14), dp(16), dp(14))
    setCursorColor(colors.primary)
}

fun Ui.defaultLauncherDialog(onSettings: () -> Unit) {
    lateinit var dialog: Popup
    val body = text(
        "Raindrop Launcher is not currently set as your default home app. Would you like to set it now?",
        14f, colors.onSurfaceVariant
    ).apply { setPadding(dp(24), 0, dp(24), 0) }
    dialog = this.dialog(
        "Set as Default Launcher", body,
        textButton("Later") { dialog.dismiss() },
        textButton("Settings") { dialog.dismiss(); onSettings() }
    )
}

/** Explains why the media controls need notification access; [onAllow] turns them on and opens the system screen. */
fun Ui.mediaAccessDialog(onAllow: () -> Unit) {
    lateinit var dialog: Popup
    val body = text(
        "Raindrop can show controls for music and other playing media on the home screen. Android only " +
            "shares what's playing with apps that have notification access. Raindrop doesn't read or store " +
            "your notifications.",
        14f, colors.onSurfaceVariant
    ).apply { setPadding(dp(24), 0, dp(24), 0) }
    dialog = this.dialog(
        "Media Controls", body,
        textButton("Not now") { dialog.dismiss() },
        textButton("Allow") { dialog.dismiss(); onAllow() }
    )
}
