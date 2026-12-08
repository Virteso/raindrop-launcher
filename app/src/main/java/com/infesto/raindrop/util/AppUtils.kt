package com.infesto.raindrop.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import com.infesto.raindrop.data.models.AppInfo

/**
 * Fetches all installed apps that have a launcher activity, sorted by label.
 * Loads labels and icons, so call it off the main thread.
 */
fun getInstalledApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    // distinctBy: some packages (e.g. the Google app) have several launcher activities. Apps are
    // launched via getLaunchIntentForPackage and keyed by package, so keep one entry per package.
    return pm.queryIntentActivities(intent, 0)
        .distinctBy { it.activityInfo.packageName }
        .map {
            // Rendered once here (off the main thread) rather than every time a row is composed
            val drawable = it.loadIcon(pm)
            val adaptive = drawable is AdaptiveIconDrawable
            val bitmap = if (drawable is AdaptiveIconDrawable) drawable.toUnmaskedBitmap() else drawable.toBitmap()
            AppInfo(it.loadLabel(pm).toString(), it.activityInfo.packageName, bitmap.asImageBitmap(), adaptive)
        }
        .sortedBy { it.label.lowercase() }
}

/**
 * Draws the icon's layers without the system mask (a full square), so it can be cut to any shape.
 * The layers are 1.5x the visible icon (108dp vs 72dp), centered, so they overhang by a quarter.
 */
private fun AdaptiveIconDrawable.toUnmaskedBitmap(): Bitmap {
    val size = intrinsicWidth.coerceAtLeast(1)
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val overhang = size / 4
    listOfNotNull(background, foreground).forEach { layer ->
        layer.setBounds(-overhang, -overhang, size + overhang, size + overhang)
        layer.draw(canvas)
    }
    return bitmap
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
