package com.infesto.raindrop.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import com.infesto.raindrop.data.models.AppInfo

/**
 * Fetches all installed apps that have a launcher activity, sorted by label.
 * Loads labels and icons, so call it off the main thread.
 */
fun getInstalledApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    // The largest size icons are drawn at (32dp rows at the maximum 1.5x app scale). Their own size is
    // often far bigger (adaptive icons are 108dp), which would waste memory and GPU texture space.
    val iconSize = (48 * context.resources.displayMetrics.density).toInt()
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    // distinctBy: some packages (e.g. the Google app) have several launcher activities. Apps are
    // launched via getLaunchIntentForPackage and keyed by package, so keep one entry per package.
    return pm.queryIntentActivities(intent, 0)
        .distinctBy { it.activityInfo.packageName }
        .map {
            // Rendered once here (off the main thread) rather than every time a row is drawn
            val drawable = it.loadIcon(pm)
            val adaptive = drawable is AdaptiveIconDrawable
            val bitmap = if (drawable is AdaptiveIconDrawable) drawable.toUnmaskedBitmap(iconSize) else drawable.toBitmap(iconSize)
            AppInfo(it.loadLabel(pm).toString(), it.activityInfo.packageName, bitmap, adaptive)
        }
        .sortedBy { it.label.lowercase() }
}

/** The drawable as a bitmap no larger than [maxSize] px (smaller ones keep their size). */
private fun Drawable.toBitmap(maxSize: Int): Bitmap {
    val width = intrinsicWidth.coerceAtLeast(1)
    val height = intrinsicHeight.coerceAtLeast(1)
    val scale = minOf(1f, maxSize.toFloat() / maxOf(width, height))
    if (this is BitmapDrawable && bitmap != null && scale == 1f) return bitmap
    val bitmap = Bitmap.createBitmap(
        (width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888
    )
    setBounds(0, 0, bitmap.width, bitmap.height)
    draw(Canvas(bitmap))
    return bitmap
}

/**
 * Draws the icon's layers without the system mask (a full square), so it can be cut to any shape.
 * The layers are 1.5x the visible icon (108dp vs 72dp), centered, so they overhang by a quarter.
 */
private fun AdaptiveIconDrawable.toUnmaskedBitmap(maxSize: Int): Bitmap {
    val size = intrinsicWidth.coerceIn(1, maxSize)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val overhang = size / 4
    listOfNotNull(background, foreground).forEach { layer ->
        layer.setBounds(-overhang, -overhang, size + overhang, size + overhang)
        layer.draw(canvas)
    }
    return bitmap
}

fun launchApp(context: Context, app: AppInfo) {
    val intent = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Uninstalled in the meantime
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
        Intent(action, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

/** Whether this app is currently the default home app. */
fun isDefaultLauncher(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName == context.packageName
}

/** Opens the system screen for choosing the home app. */
fun openHomeSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        context.startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
