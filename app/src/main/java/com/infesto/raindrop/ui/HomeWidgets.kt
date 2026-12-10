package com.infesto.raindrop.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.infesto.raindrop.data.models.DateStyle
import com.infesto.raindrop.util.hasMediaAccess
import com.infesto.raindrop.util.mediaListenerComponent
import java.util.Date
import java.util.Locale

fun DateStyle.format(date: Date, locale: Locale): String {
    val pattern = if (localized) DateFormat.getBestDateTimePattern(locale, pattern) else pattern
    return DateFormat.format(pattern, date).toString()
}

/**
 * Time in the system's 12/24-hour format and the optional date, each with its own font and size
 * from the [Look]. Tapping opens the system clock app, unless it's a non-[interactive] preview.
 */
@SuppressLint("ViewConstructor")
class ClockView(context: Context, interactive: Boolean) : LinearLayout(context) {
    private val time = TextView(context).apply { includeFontPadding = false }
    private val date = TextView(context).apply { includeFontPadding = false }
    private var look: Look? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = update()
    }

    init {
        orientation = VERTICAL
        // To the layout's start (right when mirrored), not by each text's own direction
        textAlignment = TEXT_ALIGNMENT_VIEW_START
        setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        addView(time)
        addView(date)
        if (interactive) {
            background = ripple()
            setOnClickListener { openClockApp(context) }
        }
    }

    fun setLook(look: Look) {
        this.look = look
        val style = look.style
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 56 * style.clockScale)
        time.typeface = look.clockFont
        time.setTextColor(look.colors.onBackground)
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * style.dateScale)
        date.typeface = look.dateFont
        date.setTextColor(look.colors.onBackground)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            time.lineHeight = context.spf(64 * style.clockScale).toInt()
            date.lineHeight = context.spf(24 * style.dateScale).toInt()
        }
        date.visibility = if (style.showDate) VISIBLE else GONE
        update()
    }

    private fun update() {
        val now = Date()
        time.text = DateFormat.getTimeFormat(context).format(now)
        look?.let { date.text = it.style.dateFormat.format(now, resources.configuration.locales[0]) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        context.registerReceiver(receiver, filter)
        update()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        context.unregisterReceiver(receiver)
    }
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

/**
 * Controls for the media that's playing (a paused session stays so it can be resumed). Hidden
 * without notification access or media. Tapping the title opens the playing app. Follows the
 * sessions only while its window is visible.
 */
class MediaView(context: Context) : LinearLayout(context) {
    private val art = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToRoundRect(context.dpf(8f))
    }
    private val title = TextView(context)
    private val artist = TextView(context)
    private val playPause = ImageView(context)
    private val buttons = ArrayList<ImageView>()
    private var colors: Colors? = null
    private val watcher = MediaWatcher(context) { update() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
        val d = context.dp(8)
        setPadding(d, d, d, d)
        layoutParams = lp().apply { setMargins(d, context.dp(4), d, context.dp(4)) }
        addView(art, lp(context.dp(48), context.dp(48)).apply { marginEnd = context.dp(12) })
        listOf(title, artist).forEach {
            it.maxLines = 1
            it.ellipsize = TextUtils.TruncateAt.END
        }
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        artist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            textAlignment = TEXT_ALIGNMENT_VIEW_START
            addView(title)
            addView(artist)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        // Platform icons: no extra icon files
        addButton(android.R.drawable.ic_media_previous, "Previous") { it.transportControls.skipToPrevious() }
        addButton(android.R.drawable.ic_media_play, "Play", playPause) {
            if (watcher.isPlaying) it.transportControls.pause() else it.transportControls.play()
        }
        addButton(android.R.drawable.ic_media_next, "Next") { it.transportControls.skipToNext() }
        setOnClickListener {
            val controller = watcher.controller ?: return@setOnClickListener
            context.packageManager.getLaunchIntentForPackage(controller.packageName)?.let { context.startActivity(it) }
        }
    }

    private fun addButton(icon: Int, description: String, view: ImageView = ImageView(context), action: (MediaController) -> Unit) {
        view.setImageResource(icon)
        view.contentDescription = description
        view.scaleType = ImageView.ScaleType.CENTER
        view.background = circleRipple()
        view.setOnClickListener { watcher.controller?.let(action) }
        buttons += view
        addView(view, lp(context.dp(48), context.dp(48)))
    }

    fun setLook(look: Look) {
        val colors = look.colors
        this.colors = colors
        background = ripple(roundRect(withAlpha(colors.surface, 0.6f), context.dpf(16f)))
        title.setTextColor(colors.onBackground)
        artist.setTextColor(colors.onSurfaceVariant)
        title.typeface = look.appFont
        artist.typeface = look.appFont
        buttons.forEach { it.imageTintList = ColorStateList.valueOf(colors.onBackground) }
    }

    private fun update() {
        val controller = watcher.controller
        visibility = if (controller == null) GONE else VISIBLE
        if (controller == null) return
        val metadata = watcher.metadata
        val bitmap = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        art.setImageBitmap(bitmap)
        art.visibility = if (bitmap == null) GONE else VISIBLE
        title.text = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
        val artistName = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        artist.text = artistName
        artist.visibility = if (artistName == null) GONE else VISIBLE
        playPause.setImageResource(if (watcher.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
        playPause.contentDescription = if (watcher.isPlaying) "Pause" else "Play"
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) watcher.start() else watcher.stop()
    }
}

/** Follows the active media sessions and picks the one to show. Needs notification access. */
private class MediaWatcher(private val context: Context, private val onChange: () -> Unit) {
    var controller: MediaController? = null
        private set
    var metadata: MediaMetadata? = null
        private set
    var isPlaying = false
        private set

    private val sessionManager = context.getSystemService(MediaSessionManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var controllers: List<MediaController> = emptyList()
    private var listening = false

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = update()
        override fun onMetadataChanged(metadata: MediaMetadata?) = update()
        override fun onSessionDestroyed() = update()
    }
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        setControllers(list.orEmpty())
    }

    fun start() {
        if (listening) return
        if (!hasMediaAccess(context)) {
            controller = null
            onChange()
            return
        }
        try {
            val component = mediaListenerComponent(context)
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            listening = true
            setControllers(sessionManager.getActiveSessions(component))
        } catch (_: SecurityException) {
            // Access was revoked in the meantime
            controller = null
            onChange()
        }
    }

    /** Stops listening but keeps showing the current session, so a paused one is still there on return. */
    fun stop() {
        if (listening) sessionManager.removeOnActiveSessionsChangedListener(sessionsListener)
        listening = false
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = emptyList()
    }

    private fun setControllers(list: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = list
        list.forEach { it.registerCallback(callback, handler) }
        update()
    }

    private fun update() {
        val state = { c: MediaController -> c.playbackState?.state }
        val playing = controllers.firstOrNull { state(it) == PlaybackState.STATE_PLAYING }
        // Otherwise keep the shown session while it's paused or loading, so it can be resumed
        val kept = controller?.let { shown ->
            controllers.firstOrNull { it.sessionToken == shown.sessionToken }
        }?.takeIf { isKept(state(it)) }
        val current = playing ?: kept
        controller = current
        metadata = current?.metadata
        isPlaying = current != null && state(current) == PlaybackState.STATE_PLAYING
        onChange()
    }

    private fun isKept(state: Int?) = when (state) {
        PlaybackState.STATE_PAUSED,
        PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_CONNECTING,
        PlaybackState.STATE_SKIPPING_TO_NEXT,
        PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> true
        else -> false
    }
}
