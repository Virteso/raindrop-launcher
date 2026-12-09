package com.infesto.raindrop.ui

import android.app.Dialog
import android.graphics.Color
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.infesto.raindrop.R
import com.infesto.raindrop.data.MAX_NAME_LENGTH
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.IconShape
import com.infesto.raindrop.data.models.LauncherItem

/*
 * The launcher's menus and dialogs.
 */

/** Shown when long-pressing empty space on the home screen. */
fun Ui.homeMenu(onEditPosition: () -> Unit, onHomeSettings: () -> Unit, onLauncherSettings: () -> Unit) {
    lateinit var dialog: Dialog
    fun item(label: String, icon: Int, action: () -> Unit) = menuItem(label, icon, 12) { dialog.dismiss(); action() }
    dialog = sheet(vertical(
        item("Edit favorites position", R.drawable.ic_edit, onEditPosition),
        item("Home screen settings", R.drawable.ic_home, onHomeSettings),
        item("Raindrop settings", R.drawable.ic_settings, onLauncherSettings)
    ))
}

class AppMenuActions(
    val onSettings: () -> Unit,
    val onUninstall: () -> Unit,
    val onToggleFavorite: () -> Unit,
    val onToggleHidden: () -> Unit,
    val onAddToFolder: () -> Unit,
    val onRemoveFromFolder: () -> Unit,
    val onRename: () -> Unit,
    val onLauncherSettings: () -> Unit
)

/** Builds the click handler of a sheet action: closes the sheet, then runs the action. */
private typealias CloseThen = (() -> Unit) -> () -> Unit

/**
 * Long-press menu of an app or folder: its name, its actions as a row of evenly spread icons, and
 * the launcher settings below.
 */
private fun Ui.actionSheet(title: String, onLauncherSettings: () -> Unit, actions: Ui.(CloseThen) -> List<View>) {
    lateinit var dialog: Dialog
    val closeThen: CloseThen = { block -> { dialog.dismiss(); block() } }
    val row = horizontal().apply { setPadding(dp(16), 0, dp(16), 0) }
    actions(closeThen).forEach { view ->
        row.addView(FrameLayout(context).apply {
            addView(view, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
    }
    val titleView = text(title, 16f, typeface = Fonts.medium, singleLine = true).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24), dp(4), dp(24), dp(4))
    }
    dialog = sheet(vertical(
        titleView, row, divider(),
        menuItem("Raindrop Settings", R.drawable.ic_list, 12, closeThen(onLauncherSettings))
    ))
}

/** App long-press menu. Stateful icons show the current state (filled star = favorite, crossed-out eye = hidden). */
fun Ui.appMenu(app: AppInfo, isFavorite: Boolean, isHidden: Boolean, folderName: String?, actions: AppMenuActions) =
    actionSheet(app.label, actions.onLauncherSettings) { closeThen ->
        listOf(
            iconButton(R.drawable.ic_delete, "Uninstall", onClick = closeThen(actions.onUninstall)),
            iconButton(R.drawable.ic_edit, "Rename", onClick = closeThen(actions.onRename)),
            if (folderName != null) {
                folderButton(R.drawable.ic_clear, "Remove from \"$folderName\"", closeThen(actions.onRemoveFromFolder))
            } else {
                folderButton(R.drawable.ic_add, "Add to folder", closeThen(actions.onAddToFolder))
            },
            iconButton(
                if (isHidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                if (isHidden) "Unhide app" else "Hide app", onClick = closeThen(actions.onToggleHidden)
            ),
            favoriteButton(isFavorite, closeThen(actions.onToggleFavorite)),
            iconButton(R.drawable.ic_info, "App info", onClick = closeThen(actions.onSettings))
        )
    }

private fun Ui.favoriteButton(isFavorite: Boolean, onClick: () -> Unit) = iconButton(
    if (isFavorite) R.drawable.ic_star else R.drawable.ic_star_border,
    if (isFavorite) "Remove from favorites" else "Add to favorites", onClick = onClick
)

/** Folder icon with a small [badge] (e.g. plus or cross) in its bottom-right corner. */
private fun Ui.folderButton(badge: Int, description: String, onClick: () -> Unit): View {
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
    frame.setOnClickListener { onClick() }
    return frame
}

/** Long-press menu for a folder. */
fun Ui.folderMenu(
    folder: LauncherItem.Folder,
    isFavorite: Boolean,
    onRename: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onLauncherSettings: () -> Unit
) = actionSheet(folder.label, onLauncherSettings) { closeThen ->
    listOf(
        iconButton(R.drawable.ic_delete, "Delete folder", onClick = closeThen(onDelete)),
        iconButton(R.drawable.ic_edit, "Rename folder", onClick = closeThen(onRename)),
        favoriteButton(isFavorite, closeThen(onToggleFavorite))
    )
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
    lateinit var dialog: Dialog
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
    shape: IconShape,
    onFolderSelected: (folderId: String, hideFromList: Boolean) -> Unit,
    onNewFolder: (hideFromList: Boolean) -> Unit
) {
    lateinit var dialog: Dialog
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
            this.shape = shape
            folderColor = folderBackground(colors)
        }
        list.addView(pickerRow(folder.name, icon) { onFolderSelected(folder.id, hide) })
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
    lateinit var dialog: Dialog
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
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    field.setSelection(field.text.length)
    field.requestFocus()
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
    lateinit var dialog: Dialog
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
