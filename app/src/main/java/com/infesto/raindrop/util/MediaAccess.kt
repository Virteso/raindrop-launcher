package com.infesto.raindrop.util

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.service.notification.NotificationListenerService

/**
 * Does nothing itself: Android only lets apps read other apps' media sessions (for the home screen
 * media controls) when the user has given one of their notification listeners notification access.
 * That needs the access only, not a bound listener, so it unbinds right away: otherwise the system
 * keeps waking the launcher with every update to an ongoing notification. The access stays granted
 * (the system binds it again after a reboot or an update, and it unbinds again).
 */
class MediaListener : NotificationListenerService() {
	override fun onListenerConnected() {
		// After an app update the system retries the binding regardless of an earlier unbind, while
		// still counting the listener as unbound, so a plain requestUnbind would do nothing. Marking it
		// bound first (no rebind: it's bound already) makes the unbind always take effect.
		requestRebind(mediaListenerComponent(this))
		requestUnbind()
	}
}

fun mediaListenerComponent(context: Context) = ComponentName(context, MediaListener::class.java)

/** Whether the user has given the launcher notification access. */
fun hasMediaAccess(context: Context): Boolean {
	val enabled =
		Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
	val own = mediaListenerComponent(context)
	return TextUtils.split(enabled.orEmpty(), ":")
		.any { ComponentName.unflattenFromString(it) == own }
}

/** Opens the system screen where notification access is granted (the launcher's own entry where possible). */
fun openMediaAccessSettings(context: Context) {
	val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
		Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
		mediaListenerComponent(context).flattenToString()
	)
	try {
		context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
	} catch (_: ActivityNotFoundException) {
		// Some devices lack the detail screen: fall back to the list
		context.startActivity(
			Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		)
	}
}
