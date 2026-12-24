package com.infesto.raindrop.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Process
import android.provider.Settings
import com.infesto.raindrop.data.models.AppInfo
import java.util.Collections

/**
 * Fetches all installed apps that have a launcher activity, sorted by label, with icons [iconSize] px
 * square. With a [packageName], only that app (an empty list if it has no launcher activity, e.g.
 * after uninstalling).
 */
fun getInstalledApps(context: Context, iconSize: Int, packageName: String? = null): List<AppInfo> {
	val pm = context.packageManager
	val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName)
	return pm.queryIntentActivities(intent, 0).distinctBy { it.activityInfo.packageName }
		.map {
			AppInfo(
				it.loadLabel(pm).toString(),
				it.activityInfo.packageName,
				it.loadIcon(pm).toUnmaskedBitmap(iconSize)
			)
		}.sortedByLabel()
}

/**
 * Draws the icon into a [size] square without the system mask, so it can be cut to any shape.
 * Adaptive icons' layers are 1.5x the visible icon (108dp vs 72dp), centered, so they overhang by a
 * quarter. Other icons are scaled so their drawn part fills the square: they usually have a
 * transparent margin (the old 48dp icon grid), which would make them look smaller than adaptive ones.
 */
private fun Drawable.toUnmaskedBitmap(size: Int): Bitmap {
	val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
	val canvas = Canvas(bitmap)
	if (this is AdaptiveIconDrawable) {
		val overhang = size / 4
		listOfNotNull(background, foreground).forEach { layer ->
			layer.setBounds(-overhang, -overhang, size + overhang, size + overhang)
			layer.draw(canvas)
		}
	} else {
		setBounds(0, 0, size, size)
		draw(canvas)
		// Draw it again from the source (sharp, unlike scaling these pixels up) with the drawn part
		// filling the square, centered
		val content = drawnBounds(bitmap)
		if (content != null) {
			val (left, top, side) = content
			if (side < size) {
				val scale = size.toFloat() / side
				bitmap.eraseColor(Color.TRANSPARENT)
				setBounds(
					(-left * scale).toInt(), (-top * scale).toInt(),
					((size - left) * scale).toInt(), ((size - top) * scale).toInt()
				)
				draw(canvas)
			}
		}
	}
	return bitmap
}

/**
 * The smallest square (left, top, side) around the clearly visible pixels, centered on them; null if
 * there are none. Faint pixels (soft shadows, antialiasing) don't count.
 */
private fun drawnBounds(bitmap: Bitmap): FloatArray? {
	val w = bitmap.width
	val h = bitmap.height
	val pixels = IntArray(w * h)
	bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
	var minX = w
	var minY = h
	var maxX = -1
	var maxY = -1
	for (y in 0 until h) {
		for (x in 0 until w) {
			if (pixels[y * w + x] ushr 24 > 0x40) {
				if (x < minX) minX = x
				if (x > maxX) maxX = x
				if (y < minY) minY = y
				if (y > maxY) maxY = y
			}
		}
	}
	if (maxX < 0) return null
	val side = maxOf(maxX - minX, maxY - minY) + 1
	// The shorter side is centered within the square
	return floatArrayOf(
		minX - (side - (maxX - minX + 1)) / 2f,
		minY - (side - (maxY - minY + 1)) / 2f,
		side.toFloat()
	)
}

/**
 * Whether an [Intent.ACTION_PACKAGE_CHANGED] touches the app list: the whole package, or one of its
 * launcher activities (apps switch their icon by enabling another activity-alias). Most changes are
 * other components (services, receivers), which would reload for nothing.
 */
fun isLauncherChange(context: Context, pkg: String, intent: Intent): Boolean {
	val changed = intent.getStringArrayExtra(Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST) ?: return true
	if (pkg in changed) return true
	val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
	// Disabled ones too: the alias just switched away from is disabled now
	return context.packageManager.queryIntentActivities(launcher, PackageManager.MATCH_DISABLED_COMPONENTS)
		.any { it.activityInfo.name in changed }
}

fun launchApp(context: Context, app: AppInfo) {
	val intent = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
	try {
		context.startActivity(intent)
	} catch (_: ActivityNotFoundException) {
		// Uninstalled in the meantime
	}
}

/** Up to four of the app's own shortcuts, in its order. Only the default home app gets them. */
fun appShortcuts(context: Context, packageName: String): List<ShortcutInfo> {
	val launcherApps = context.getSystemService(LauncherApps::class.java)
	if (!launcherApps.hasShortcutHostPermission()) return ArrayList()
	val query = LauncherApps.ShortcutQuery().setPackage(packageName).setQueryFlags(
		LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
	)
	val found = launcherApps.getShortcuts(query, Process.myUserHandle()) ?: return ArrayList()
	val shortcuts = found.filterTo(ArrayList()) { it.isEnabled }
	// Those from the manifest first, as in other launchers
	Collections.sort(shortcuts) { a, b ->
		if (a.isDeclaredInManifest != b.isDeclaredInManifest) (if (a.isDeclaredInManifest) -1 else 1)
		else a.rank - b.rank
	}
	return if (shortcuts.size > 4) shortcuts.subList(0, 4) else shortcuts
}

fun shortcutIcon(context: Context, shortcut: ShortcutInfo): Drawable? =
	context.getSystemService(LauncherApps::class.java)
		.getShortcutIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)

fun launchShortcut(context: Context, shortcut: ShortcutInfo) {
	try {
		context.getSystemService(LauncherApps::class.java).startShortcut(shortcut, null, null)
	} catch (_: ActivityNotFoundException) {
		// Removed in the meantime
	}
}

/** Opens the system settings page for [packageName]. */
fun openAppSettings(context: Context, packageName: String) =
	startForPackage(context, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageName)

/** Asks the system to uninstall [packageName]. */
fun uninstallApp(context: Context, packageName: String) =
	startForPackage(context, Intent.ACTION_DELETE, packageName)

private fun startForPackage(context: Context, action: String, packageName: String) {
	context.startActivity(
		Intent(action, Uri.fromParts("package", packageName, null)).addFlags(
			Intent.FLAG_ACTIVITY_NEW_TASK
		)
	)
}

/** Whether this app is currently the default home app. */
fun isDefaultLauncher(context: Context): Boolean {
	val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
	return context.packageManager.resolveActivity(
		intent,
		0
	)?.activityInfo?.packageName == context.packageName
}

/** Opens the system screen for choosing the home app. */
fun openHomeSettings(context: Context) {
	try {
		context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
	} catch (_: Exception) {
		context.startActivity(
			Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
				.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		)
	}
}
