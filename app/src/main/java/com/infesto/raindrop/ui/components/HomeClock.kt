package com.infesto.raindrop.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.infesto.raindrop.data.models.DateStyle
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

/**
 * Time in the system's 12/24-hour format and the optional date, each with its own font and size from
 * [LocalListStyle]. Tapping opens the system clock app, unless it's a non-[interactive] preview.
 */
@Composable
fun HomeClock(onLongClick: () -> Unit, modifier: Modifier = Modifier, interactive: Boolean = true) {
    val context = LocalContext.current
    val style = LocalListStyle.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            // Wake up right after the next minute starts
            delay((60_000 - now % 60_000).milliseconds)
        }
    }
    val date = Date(now)
    val locale = LocalConfiguration.current.locales[0]

    Column(
        modifier = modifier
            .combinedClickable(
                enabled = interactive,
                onClick = { openClockApp(context) },
                onLongClick = onLongClick,
                onClickLabel = "Open clock"
            )
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            DateFormat.getTimeFormat(context).format(date),
            style = MaterialTheme.typography.displayLarge,
            fontSize = 56.sp * style.clockScale,
            lineHeight = 64.sp * style.clockScale,
            fontFamily = style.clockFont.fontFamily,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (style.showDate) {
            Text(
                style.dateFormat.format(date, locale),
                style = MaterialTheme.typography.titleMedium,
                fontSize = 16.sp * style.dateScale,
                lineHeight = 24.sp * style.dateScale,
                fontFamily = style.dateFont.fontFamily,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

fun DateStyle.format(date: Date, locale: Locale): String {
    val pattern = if (localized) DateFormat.getBestDateTimePattern(locale, pattern) else pattern
    return DateFormat.format(pattern, date).toString()
}

/**
 * Opens the app that handles alarms (the clock app) at its normal start screen. Starting
 * ACTION_SHOW_ALARMS directly needs the SET_ALARM permission on some clock apps (e.g. AOSP DeskClock),
 * so it's only used to find the app.
 */
private fun openClockApp(context: Context) {
    val pm = context.packageManager
    val clockPackage = pm.resolveActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)?.activityInfo?.packageName
    val intent = clockPackage?.let { pm.getLaunchIntentForPackage(it) } ?: return
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // Uninstalled in the meantime
    } catch (_: SecurityException) {
        // Not allowed to start it
    }
}
