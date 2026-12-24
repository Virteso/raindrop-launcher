package com.infesto.raindrop

import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.ui.SettingsScreen
import com.infesto.raindrop.ui.SheetAction
import com.infesto.raindrop.ui.actionSheet
import com.infesto.raindrop.ui.favoriteAction
import com.infesto.raindrop.ui.folderPicker
import com.infesto.raindrop.ui.nameDialog
import com.infesto.raindrop.util.appShortcuts
import com.infesto.raindrop.util.items
import com.infesto.raindrop.util.openAppSettings
import com.infesto.raindrop.util.uninstallApp

/*
 * The long-press menus of apps and folders.
 */

/** Stateful icons show the current state (filled star = favorite, crossed-out eye = hidden). */
fun MainActivity.showAppMenu(app: AppInfo) {
	val pkg = app.packageName
	val folder = model.folders.firstOrNull { pkg in it.packageNames }
	val hidden = pkg in model.hidden
	val ui = ui()

	val rename = SheetAction(R.drawable.ic_edit, "Rename") {
		ui.nameDialog(
			"Rename app", app.label, "Rename", { model.renameApp(pkg, it) },
			// Clearing the field restores the app's own name, shown as the hint
			placeholder = model.originalLabel(pkg) ?: app.label,
			allowBlank = true
		)
	}
	val folderAction = if (folder != null) {
		SheetAction(0, "Remove from \"${folder.label}\"", R.drawable.ic_clear) { model.removeFromFolder(pkg) }
	} else {
		SheetAction(0, "Add to folder", R.drawable.ic_add) {
			ui.folderPicker(
				app,
				model.alphabeticalItems.filterIsInstance<LauncherItem.Folder>(),
				hidden,
				look.style,
				onFolderSelected = { id, hide -> model.addToFolder(id, pkg, hide) },
				onNewFolder = { hide -> ui.nameDialog("New folder", "", "Create", { model.createFolder(it, pkg, hide) }) }
			)
		}
	}
	val hide = SheetAction(
		if (hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
		if (hidden) "Unhide app" else "Hide app"
	) { model.toggleHidden(pkg) }

	ui.actionSheet(
		app.label, items(
			SheetAction(R.drawable.ic_delete, "Uninstall") { uninstallApp(this, pkg) },
			rename,
			folderAction,
			hide,
			favoriteAction(pkg in model.favorites) { model.toggleFavorite(pkg) },
			SheetAction(R.drawable.ic_info, "App info") { openAppSettings(this, pkg) }
		), appShortcuts(this, pkg)
	) { settings.open(SettingsScreen(this)) }
}

fun MainActivity.showFolderMenu(folder: LauncherItem.Folder) {
	val ui = ui()
	val id = folder.folder.id
	ui.actionSheet(
		folder.label, items(
			SheetAction(R.drawable.ic_delete, "Delete folder") { model.deleteFolder(id) },
			SheetAction(R.drawable.ic_edit, "Rename folder") {
				ui.nameDialog("Rename folder", folder.label, "Rename", { model.renameFolder(id, it) })
			},
			favoriteAction(folder.key in model.favorites) { model.toggleFavorite(folder.key) }
		)
	) { settings.open(SettingsScreen(this)) }
}
