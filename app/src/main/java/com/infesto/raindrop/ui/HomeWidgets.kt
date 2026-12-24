package com.infesto.raindrop.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.WallpaperColors
import android.appwidget.AppWidgetHostView
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.text.TextUtils
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.SeekBar
import android.widget.TextView
import com.infesto.raindrop.R
import com.infesto.raindrop.data.models.DateStyle
import com.infesto.raindrop.data.models.ListAlign
import com.infesto.raindrop.util.clamp
import com.infesto.raindrop.util.hasMediaAccess
import com.infesto.raindrop.util.items
import com.infesto.raindrop.util.mediaListenerComponent
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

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
	private var listening = false

	private val receiver = object : BroadcastReceiver() {
		override fun onReceive(context: Context, intent: Intent) = update()
	}

	init {
		orientation = VERTICAL
		pad(16, 8, 16, 8)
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
		// Like the favorites: to the layout's start (the side they're on), or centered
		val alignment = if (style.homeAlign == ListAlign.CENTER) TEXT_ALIGNMENT_CENTER else TEXT_ALIGNMENT_VIEW_START
		time.textAlignment = alignment
		date.textAlignment = alignment
		time.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.clockSize.toFloat())
		time.typeface = look.clockFont
		time.setTextColor(look.colors.onBackground)
		date.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.dateSize.toFloat())
		date.typeface = look.dateFont
		date.setTextColor(look.colors.onBackground)
		time.lineHeight = context.spf(style.clockSize * 8 / 7f).toInt()
		date.lineHeight = context.spf(style.dateSize * 1.5f).toInt()
		date.visibility = if (style.showDate) VISIBLE else GONE
		update()
	}

	private fun update() {
		val now = Date()
		time.text = DateFormat.getTimeFormat(context).format(now)
		look?.let {
			date.text = it.style.dateFormat.format(now, resources.configuration.locales[0])
		}
	}

	override fun onVisibilityAggregated(isVisible: Boolean) {
		super.onVisibilityAggregated(isVisible)
		listen(isVisible)
	}

	override fun onDetachedFromWindow() {
		super.onDetachedFromWindow()
		listen(false)
	}

	private fun listen(on: Boolean) {
		if (on == listening) return
		listening = on
		if (on) {
			val filter = IntentFilter().apply {
				addAction(Intent.ACTION_TIME_TICK)
				addAction(Intent.ACTION_TIME_CHANGED)
				addAction(Intent.ACTION_TIMEZONE_CHANGED)
			}
			context.registerReceiver(receiver, filter)
			update()
		} else {
			context.unregisterReceiver(receiver)
		}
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
 * Controls for the media that's playing (a paused session stays so it can be resumed), on top of its
 * artwork and in its color: a seek bar, the usual buttons and up to two of the app's own (like,
 * shuffle...). Hidden without notification access or media. Tapping it opens the app's player.
 * Follows the sessions only while its window is visible.
 */
class MediaView(context: Context) : LinearLayout(context) {
	private val title = label(16f)
	private val artist = label(14f)
	private val elapsed = label(12f)
	private val total = label(12f)
	private val seekBar = SeekBar(context)
	private val seekRow = LinearLayout(context)
	private val buttonRow = LinearLayout(context)
	private val extraStart: ImageView
	private val previous: ImageView
	private val playPause: ImageView
	private val next: ImageView
	private val extraEnd: ImageView
	private var look: Look? = null
	private val watcher = MediaWatcher(context) { update() }

	private var shownMetadata: MediaMetadata? = null
	private var art: Bitmap? = null
	private var artHsl: FloatArray? = null
	private var scrim = 0
	private val artSource = Rect()
	private val artTarget = Rect()
	private val artPaint = Paint(Paint.FILTER_BITMAP_FLAG)

	private var onScreen = false
	private var seeking = false
	private val ticker = Runnable { showPosition() }

	init {
		orientation = VERTICAL
		visibility = GONE
		setWillNotDraw(false)
		clipToRoundRect(context.dpf(16f))
		foreground = ripple()
		val d = context.dp(8)
		pad(12, 12, 12, 4)
		layoutParams = lp().apply { setMargins(d, context.dp(4), d, context.dp(4)) }
		// Takes the extra height when it's made taller, so the controls stay at the bottom
		addView(LinearLayout(context).apply {
			orientation = VERTICAL
			textAlignment = TEXT_ALIGNMENT_VIEW_START
			setPadding(context.dp(4), 0, context.dp(4), d)
			addView(title)
			addView(artist)
		}, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 1f))

		// Time runs left to right in the mirrored layout too
		seekRow.layoutDirection = LAYOUT_DIRECTION_LTR
		seekRow.gravity = Gravity.CENTER_VERTICAL
		seekRow.pad(4, 0, 4, 0)
		seekBar.setPadding(context.dp(12), d, context.dp(12), d)
		seekBar.contentDescription = "Position"
		seekRow.addView(elapsed)
		seekRow.addView(seekBar.weighted())
		seekRow.addView(total)
		addView(seekRow, lp())
		initSeeking()

		buttonRow.layoutDirection = LAYOUT_DIRECTION_LTR
		extraStart = addButton()
		previous = addButton(R.drawable.ic_previous, "Previous") { it.transportControls.skipToPrevious() }
		playPause = addButton(R.drawable.ic_play, "Play") {
			if (watcher.isPlaying) it.transportControls.pause() else it.transportControls.play()
		}
		next = addButton(R.drawable.ic_next, "Next") { it.transportControls.skipToNext() }
		extraEnd = addButton()
		items(extraStart, extraEnd).forEach {
			// The apps' icons come in any size
			it.scaleType = ImageView.ScaleType.FIT_CENTER
			it.pad(0, 12, 0, 12)
		}
		addView(buttonRow, lp())
		setOnClickListener { watcher.controller?.let(::openPlayer) }
	}

	private fun label(sizeSp: Float) = TextView(context).apply {
		setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
		maxLines = 1
		ellipsize = TextUtils.TruncateAt.END
	}

	private fun addButton(icon: Int = 0, description: String? = null, action: (MediaController) -> Unit = {}): ImageView {
		val view = ImageView(context)
		view.setImageResource(icon)
		view.contentDescription = description
		view.scaleType = ImageView.ScaleType.CENTER
		view.background = circleRipple()
		view.setOnClickListener { watcher.controller?.let(action) }
		// A long press edits the whole card, as anywhere else on it
		view.setOnLongClickListener { performLongClick() }
		buttonRow.addView(view, LayoutParams(0, context.dp(48), 1f))
		return view
	}

	@SuppressLint("ClickableViewAccessibility")
	private fun initSeeking() {
		// Before the pager or the home screen's scrolling can take the drag
		seekBar.setOnTouchListener { _, event ->
			if (event.actionMasked == MotionEvent.ACTION_DOWN && seekBar.isEnabled) {
				seekRow.requestDisallowInterceptTouchEvent(true)
			}
			false
		}
		seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
			override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
				elapsed.text = DateUtils.formatElapsedTime(progress.toLong())
				// Moved without a touch (keyboard, accessibility)
				if (fromUser && !seeking) seek()
			}

			override fun onStartTrackingTouch(bar: SeekBar) {
				seeking = true
			}

			override fun onStopTrackingTouch(bar: SeekBar) {
				seeking = false
				seek()
			}
		})
	}

	private fun seek() {
		watcher.controller?.transportControls?.seekTo(seekBar.progress * 1000L)
		// Not right away: until the app has moved, it would jump back
		removeCallbacks(ticker)
		postDelayed(ticker, 1000)
	}

	private fun openPlayer(controller: MediaController) {
		try {
			val player = controller.sessionActivity
			if (player != null) {
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
					// The playing app is in the background: it may open because the launcher is in front
					@Suppress("DEPRECATION") // Its replacement needs API 36
					val mode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
					player.send(ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle())
				} else {
					player.send()
				}
				return
			}
		} catch (_: PendingIntent.CanceledException) {
			// Open the app instead
		}
		context.packageManager.getLaunchIntentForPackage(controller.packageName)?.let { context.startActivity(it) }
	}

	/** The narrowest it can be with all its buttons showing. */
	val minimumContentWidth get() = paddingLeft + paddingRight + context.dp(5 * 48)

	/** Never lower than its content: a place saved with a lower height would cut off the buttons. */
	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
		if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY &&
			MeasureSpec.getSize(heightMeasureSpec) > measuredHeight
		) super.onMeasure(widthMeasureSpec, heightMeasureSpec)
	}

	override fun onDraw(canvas: Canvas) {
		val art = art
		if (art != null) {
			// Fills the card, cutting off what's too tall or too wide
			val scale = maxOf(width / art.width.toFloat(), height / art.height.toFloat())
			val w = (width / scale).toInt()
			val h = (height / scale).toInt()
			val x = (art.width - w) / 2
			val y = (art.height - h) / 2
			artSource.set(x, y, x + w, y + h)
			artTarget.set(0, 0, width, height)
			canvas.drawBitmap(art, artSource, artTarget, artPaint)
		}
		canvas.drawColor(scrim)
	}

	fun setLook(look: Look) {
		if (this.look === look) return
		this.look = look
		items(title, artist, elapsed, total).forEach { it.typeface = look.appFont }
		applyColors()
	}

	/** The artwork's hue where it has one, else the theme's colors. */
	private fun applyColors() {
		val colors = look?.colors ?: return
		val hsl = artHsl
		scrim = if (hsl == null) withAlpha(colors.surface, 0.6f)
		else withAlpha(hsl(hsl[0], hsl[1] * 0.5f, 0.08f), 0.65f)
		val accent = if (hsl == null) colors.primary else hsl(hsl[0], hsl[1], 0.8f)
		title.setTextColor(colors.onBackground)
		items(artist, elapsed, total).forEach { it.setTextColor(colors.onSurfaceVariant) }
		val tint = ColorStateList.valueOf(colors.onBackground)
		items(extraStart, previous, playPause, next, extraEnd).forEach { it.imageTintList = tint }
		seekBar.progressTintList = ColorStateList.valueOf(accent)
		seekBar.thumbTintList = ColorStateList.valueOf(accent)
		seekBar.progressBackgroundTintList = tint
		invalidate()
	}

	private fun update() {
		val controller = watcher.controller
		visibility = if (controller == null) GONE else VISIBLE
		if (controller == null) {
			removeCallbacks(ticker)
			return
		}
		if (watcher.metadata !== shownMetadata) showMetadata(watcher.metadata)

		val state = watcher.state
		val actions = state?.actions ?: 0
		previous.visibility = if (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L) VISIBLE else GONE
		next.visibility = if (actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) VISIBLE else GONE
		seekBar.isEnabled = actions and PlaybackState.ACTION_SEEK_TO != 0L
		playPause.setImageResource(if (watcher.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
		playPause.contentDescription = if (watcher.isPlaying) "Pause" else "Play"
		showExtra(extraStart, controller, state?.customActions?.getOrNull(0))
		showExtra(extraEnd, controller, state?.customActions?.getOrNull(1))
		showPosition()
	}

	private fun showMetadata(metadata: MediaMetadata?) {
		shownMetadata = metadata
		title.text = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
		val artistName = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
			?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
			?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
		artist.text = artistName
		artist.visibility = if (artistName == null) GONE else VISIBLE
		val duration = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0) / 1000
		// Live streams have none
		seekRow.visibility = if (duration > 0) VISIBLE else GONE
		seekBar.max = duration.toInt()
		total.text = DateUtils.formatElapsedTime(maxOf(0, duration))
		val bitmap = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
		art = bitmap
		// Hardware bitmaps can't be read
		artHsl = if (bitmap == null || bitmap.config == Bitmap.Config.HARDWARE) null
		else colorToHsl(WallpaperColors.fromBitmap(bitmap).primaryColor.toArgb())
		applyColors()
	}

	/** Shows one of the app's own buttons, with the icon from its resources. */
	private fun showExtra(view: ImageView, controller: MediaController, action: PlaybackState.CustomAction?) {
		val icon = if (action == null) null else try {
			context.packageManager.getResourcesForApplication(controller.packageName).getDrawable(action.icon, null)
		} catch (_: PackageManager.NameNotFoundException) {
			null
		} catch (_: Resources.NotFoundException) {
			null
		}
		// Keeps its space, so play stays in the middle
		view.visibility = if (icon == null) INVISIBLE else VISIBLE
		view.setImageDrawable(icon)
		view.contentDescription = action?.name
		view.setOnClickListener {
			if (action != null) controller.transportControls.sendCustomAction(action, action.extras)
		}
	}

	/** Moves the seek bar to where the media is, and again every second while it plays on screen. */
	private fun showPosition() {
		removeCallbacks(ticker)
		val state = watcher.state ?: return
		if (seekRow.visibility != VISIBLE) return
		if (!seeking) {
			// The state holds the position at its last change only
			var position = state.position
			if (watcher.isPlaying) {
				position += ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
			}
			seekBar.progress = (position / 1000).toInt()
		}
		if (watcher.isPlaying && onScreen) postDelayed(ticker, 1000)
	}

	override fun onVisibilityAggregated(isVisible: Boolean) {
		super.onVisibilityAggregated(isVisible)
		onScreen = isVisible
		if (isVisible) showPosition() else removeCallbacks(ticker)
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
	var state: PlaybackState? = null
		private set
	val isPlaying get() = state?.state == PlaybackState.STATE_PLAYING

	private val sessionManager = context.getSystemService(MediaSessionManager::class.java)
	private val handler = Handler(Looper.getMainLooper())
	private var controllers: List<MediaController> = ArrayList()
	private var listening = false

	private val callback = object : MediaController.Callback() {
		override fun onPlaybackStateChanged(state: PlaybackState?) = update(newMetadata = false)
		override fun onMetadataChanged(metadata: MediaMetadata?) = update()
		override fun onSessionDestroyed() = update()
	}
	private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
		setControllers(list ?: ArrayList())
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
		controllers = ArrayList()
	}

	private fun setControllers(list: List<MediaController>) {
		controllers.forEach { it.unregisterCallback(callback) }
		controllers = list
		list.forEach { it.registerCallback(callback, handler) }
		update()
	}

	/** Without [newMetadata] it's only read for another session: each read copies the artwork. */
	private fun update(newMetadata: Boolean = true) {
		val state = { c: MediaController -> c.playbackState?.state }
		val playing = controllers.firstOrNull { state(it) == PlaybackState.STATE_PLAYING }
		// Otherwise keep the shown session while it's paused or loading, so it can be resumed
		val kept = controller?.let { shown ->
			controllers.firstOrNull { it.sessionToken == shown.sessionToken }
		}?.takeIf { isKept(state(it)) }
		val current = playing ?: kept
		if (newMetadata || current?.sessionToken != controller?.sessionToken) metadata = current?.metadata
		controller = current
		this.state = current?.playbackState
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

/**
 * The home screen's widget section: one widget at a time, switched by dragging sideways (mirrored
 * right-to-left), a whole screen width apart; a dot per widget shows above when there's more than
 * one. Widgets that are GONE (e.g. media with nothing playing) are skipped. Each
 * widget sits at its own [WidgetPlace] (by default the full width, just above [anchor]); the pager
 * reaches down to [anchor] or below its lowest widget, so the favorites below don't move while
 * switching.
 */
class WidgetPager(context: Context) : FrameLayout(context) {
	var dotColor = Color.WHITE
		set(value) {
			field = value
			invalidate()
		}

	/** Shown whenever it appears (the media controls once something plays). */
	var preferred: View? = null

	/** Where the favorites start, px from the pager's top: at least this tall. */
	var anchor = 0
		set(value) {
			if (field != value) {
				field = value
				requestLayout()
			}
		}

	/**
	 * The room left free on both sides of the widgets, unless they were placed elsewhere: the pager
	 * spans the whole screen width, so they're centered on the screen.
	 */
	var inset = 0

	/** The highest a widget can be: the dots stay above it. */
	val minTop get() = if (pages.size > 1) dotSpace else 0

	/** The width a widget can take at most: the whole section. */
	var slotWidth = 0
		private set

	/** Widgets the user placed; the rest are at their default place. */
	private val places = HashMap<View, WidgetPlace>()

	/** Where each widget was laid out at the last measure. */
	private val laidOut = HashMap<View, WidgetPlace>()

	/** The widget being shown. */
	val current get() = pages.getOrNull(Math.round(position))

	/** The shown widget's index in [pages]; fractional while dragging or settling. */
	private var position = 0f
	private var pages: List<View> = ArrayList()

	/** To show at the next layout (one just added). */
	private var toShow: View? = null
	private var startX = 0f
	private var startY = 0f
	private var lastX = 0f
	private var dragging = false
	private val slop = ViewConfiguration.get(context).scaledTouchSlop
	private val minFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity
	private var velocity: VelocityTracker? = null
	private var settling: ValueAnimator? = null
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val dotSpace = context.dp(16)

	/** +1, or -1 when mirrored: the next widget comes from the left. */
	private val direction get() = if (layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1
	private val last get() = (pages.size - 1).coerceAtLeast(0).toFloat()

	/** Puts [view] (one of the widgets) at [place]; null puts it back at its default place. */
	fun setPlace(view: View, place: WidgetPlace?) {
		if (place == null) places.remove(view) else places[view] = place
		requestLayout()
	}

	/** Whether [view] was put at a place of its own (else it's at its default place). */
	fun isPlaced(view: View) = view in places

	/** Where [view] is laid out (its default place unless it was placed), once measured. */
	fun placeOf(view: View): WidgetPlace? = laidOut[view]

	/** Shows [view] (one of the widgets) once it's laid out. */
	fun show(view: View) {
		toShow = view
		requestLayout()
	}

	@SuppressLint("DrawAllocation") // A small object per widget; the places are handed out, so not reused
	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val visible = ArrayList<View>()
		for (i in 0 until childCount) getChildAt(i).let { if (it.visibility != GONE) visible += it }
		if (visible != pages) {
			val shown = current
			val appeared = preferred?.takeIf { it in visible && it !in pages }
			pages = visible
			position = pages.indexOf(appeared ?: shown).coerceAtLeast(0).toFloat()
		}
		toShow?.let {
			val index = pages.indexOf(it)
			if (index >= 0) {
				settling?.cancel()
				position = index.toFloat()
				toShow = null
			}
		}
		val width = MeasureSpec.getSize(widthMeasureSpec)
		val inner = width - paddingLeft - paddingRight
		slotWidth = inner
		val column = inner - 2 * inset
		laidOut.keys.retainAll(pages)
		var bottom = 0
		pages.forEach {
			val p = it.layoutParams as MarginLayoutParams
			val place = places[it]
			val w = (place?.width ?: (column - p.leftMargin - p.rightMargin)).clamp(1, maxOf(1, slotWidth))
			val heightSpec = when {
				place != null -> MeasureSpec.makeMeasureSpec(place.height, MeasureSpec.EXACTLY)
				p.height >= 0 -> MeasureSpec.makeMeasureSpec(p.height, MeasureSpec.EXACTLY)
				else -> MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
			}
			it.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), heightSpec)
			val h = it.measuredHeight
			// By default, just above the favorites, as before widgets could be placed
			val x = (place?.x ?: (inset + p.marginStart)).clamp(0, maxOf(0, slotWidth - w))
			// (one that needs more than its saved height grows upwards)
			val y = maxOf(minTop, place?.let { it -> it.y + it.height - h } ?: (anchor - paddingBottom - h - p.bottomMargin))
			laidOut[it] = WidgetPlace(x, y, w, h)
			bottom = maxOf(bottom, y + h)
		}
		val height = maxOf(anchor, paddingTop + bottom + paddingBottom)
		setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
	}

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		val rtl = direction < 0
		pages.forEach {
			val place = laidOut[it] ?: return@forEach
			val x = if (rtl) right - left - paddingRight - place.x - place.width else paddingLeft + place.x
			val y = paddingTop + place.y
			it.layout(x, y, x + place.width, y + place.height)
		}
		if (!dragging && settling?.isRunning != true) position = Math.round(position.clamp(0f, last)).toFloat()
		place()
	}

	private fun place() {
		pages.forEachIndexed { i, page -> page.translationX = (i - position) * width * direction }
		invalidate()
	}
	override fun dispatchTouchEvent(event: MotionEvent): Boolean {
		if (event.actionMasked == MotionEvent.ACTION_DOWN) {
			velocity?.clear()
			if (velocity == null) velocity = VelocityTracker.obtain()
		}
		velocity?.addMovement(event)
		return super.dispatchTouchEvent(event)
	}

	override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
		if (pages.size < 2) return false
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				down(event)
				// Catching a settling widget continues the drag
				if (settling?.isRunning == true) {
					settling?.cancel()
					startDrag()
				}
			}

			MotionEvent.ACTION_MOVE -> if (!dragging && isSideways(event)) startDrag()
		}
		return dragging
	}

	@SuppressLint("ClickableViewAccessibility") // Taps go to super, which does the click
	override fun onTouchEvent(event: MotionEvent): Boolean {
		if (pages.size < 2) return super.onTouchEvent(event)
		when (event.actionMasked) {
			// Only reached when no widget took the press (empty space)
			MotionEvent.ACTION_DOWN -> down(event)
			MotionEvent.ACTION_MOVE -> {
				if (!dragging && isSideways(event)) startDrag()
				if (dragging && width > 0) {
					position = (position - (event.x - lastX) / width * direction).clamp(0f, last)
					lastX = event.x
					place()
					return true
				}
			}

			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
				dragging = false
				settle()
				return true
			}
		}
		// Long press on empty space; always true so the drag's moves arrive here
		super.onTouchEvent(event)
		return true
	}

	private fun down(event: MotionEvent) {
		startX = event.x
		startY = event.y
		lastX = event.x
	}

	private fun isSideways(event: MotionEvent): Boolean {
		val dx = abs(event.x - startX)
		return dx > slop && dx > abs(event.y - startY)
	}

	private fun startDrag() {
		dragging = true
		parent?.requestDisallowInterceptTouchEvent(true)
		isPressed = false
		cancelLongPress()
	}

	/** Snaps to the nearest widget, or the next one in the direction of a fling. */
	private fun settle() {
		val tracker = velocity
		tracker?.computeCurrentVelocity(1000)
		// Positive: towards the next widget
		val speed = -(tracker?.xVelocity ?: 0f) * direction
		val target = when {
			speed > minFling -> ceil(position)
			speed < -minFling -> floor(position)
			else -> Math.round(position).toFloat()
		}.clamp(0f, last)
		settling = ValueAnimator.ofFloat(position, target).apply {
			duration = 200
			interpolator = DecelerateInterpolator()
			addUpdateListener {
				position = it.animatedValue as Float
				place()
			}
			start()
		}
	}

	override fun dispatchDraw(canvas: Canvas) {
		super.dispatchDraw(canvas)
		if (pages.size < 2) return
		val radius = context.dpf(3.5f)
		val edge = context.dpf(1f)
		val gap = context.dpf(14f)
		// Just above the highest widget, so they stay in place while switching
		var top = height
		pages.forEach { top = minOf(top, it.top) }
		val y = top - dotSpace / 2f
		val current = Math.round(position)
		for (i in pages.indices) {
			val x = width / 2f + (i - (pages.size - 1) / 2f) * gap * direction
			// A dark edge, so the dots show on light wallpapers too
			paint.color = withAlpha(Color.BLACK, if (i == current) 0.5f else 0.25f)
			canvas.drawCircle(x, y, radius + edge, paint)
			paint.color = withAlpha(dotColor, if (i == current) 1f else 0.5f)
			canvas.drawCircle(x, y, radius, paint)
		}
	}

	override fun onDetachedFromWindow() {
		super.onDetachedFromWindow()
		settling?.cancel()
		velocity?.recycle()
		velocity = null
	}
}

/**
 * A widget from another app. Tells the widget the size it's shown at (not while it's being
 * resized: only the final size). A long press anywhere on it goes to [onLongPress], unless the view
 * under the finger handles long presses itself; its buttons don't fire then.
 */
class WidgetHostView(context: Context) : AppWidgetHostView(context) {
	var onLongPress: () -> Unit = {}

	/** Called when its app sends what it draws. */
	var onUpdated: (() -> Unit)? = null

	/** The layout its app last sent: apps switch layouts at the sizes that change the widget. */
	var layoutId = 0
		private set

	override fun updateAppWidget(remoteViews: RemoteViews?) {
		super.updateAppWidget(remoteViews)
		if (remoteViews != null) layoutId = remoteViews.layoutId
		onUpdated?.invoke()
	}

	/** While set, size changes aren't passed on to the widget (see [WidgetEditor]). */
	var resizing = false
		set(value) {
			field = value
			if (!value) reportSize()
		}

	private val slop = ViewConfiguration.get(context).scaledTouchSlop
	private var downX = 0f
	private var downY = 0f

	/** The long press fired: the rest of the gesture is taken from the widget. */
	private var taken = false
	private val checkLongPress = Runnable {
		if (pressTarget(this, downX, downY)?.isLongClickable == true) return@Runnable
		taken = true
		parent?.requestDisallowInterceptTouchEvent(true)
		performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
		onLongPress()
	}

	override fun dispatchTouchEvent(event: MotionEvent): Boolean {
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				taken = false
				downX = event.x
				downY = event.y
				postDelayed(checkLongPress, ViewConfiguration.getLongPressTimeout().toLong())
			}

			MotionEvent.ACTION_MOVE ->
				if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) removeCallbacks(checkLongPress)

			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN ->
				removeCallbacks(checkLongPress)
		}
		return super.dispatchTouchEvent(event)
	}

	// The widget's view gets a cancel instead of the release, so the tap doesn't fire too
	override fun onInterceptTouchEvent(event: MotionEvent) = taken || super.onInterceptTouchEvent(event)

	// Takes presses on its empty parts too, so their release reaches it (the long press stays its
	// own); a sideways drag is still taken by the widget pager
	@SuppressLint("ClickableViewAccessibility") // Taps go to super, which does the click
	override fun onTouchEvent(event: MotionEvent): Boolean {
		super.onTouchEvent(event)
		return true
	}

	/** The innermost visible view at ([x], [y]) in [view] that takes presses, or null. */
	private fun pressTarget(view: View, x: Float, y: Float): View? {
		if (view is ViewGroup) for (i in view.childCount - 1 downTo 0) {
			val child = view.getChildAt(i)
			if (child.visibility != VISIBLE) continue
			val cx = x + view.scrollX - child.left - child.translationX
			val cy = y + view.scrollY - child.top - child.translationY
			if (cx >= 0 && cy >= 0 && cx < child.width && cy < child.height) {
				pressTarget(child, cx, cy)?.let { return it }
			}
		}
		return if (view.isClickable || view.isLongClickable) view else null
	}

	override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
		super.onSizeChanged(w, h, oldw, oldh)
		if (!resizing) reportSize()
	}

	@Suppress("DEPRECATION") // The newer list-of-sizes form needs API 31
	private fun reportSize() {
		// The whole view's size: this takes the widget's padding off itself
		val density = resources.displayMetrics.density
		val width = (width / density).toInt()
		val height = (height / density).toInt()
		// Hidden or not laid out yet: zero size crashes some widgets (VLC), keep the last one
		if (width > 0 && height > 0) updateAppWidgetSize(null, width, height, width, height)
	}
}

/** How long a widget's app gets to redraw it at its new size before it's fitted to what it draws. */
private const val FIT_WAIT = 700L

/** Where a home widget sits in the widget section and its size, in px (x from the start edge). */
class WidgetPlace(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * Moving and resizing one widget, over the whole home screen: an outline around it with a handle on
 * each corner and edge. Dragging a corner moves its two edges, an edge moves that edge, the widget
 * moves it. Sizes step between the ones that change the widget (see [stop]); after a resize the
 * outline shrinks to what the widget draws. A tap beside it or [finish] (back, leaving) keeps the
 * change; reset puts it at its default place, remove takes it off the home screen. [limits]: min
 * and max width, min and max height, then its padding across and down, in px; its bottom stays
 * above [maxBottom] (px from the pager's top).
 */
class WidgetEditor(context: Context) : FrameLayout(context) {
	/** The widget being edited, if any. */
	var target: View? = null
		private set
	var colors: Colors? = null
		set(value) {
			field = value
			if (value != null) buildButtons(value)
		}
	private var color = Color.WHITE
	private val buttons = LinearLayout(context)
	private var pager: WidgetPager? = null
	private var limits = IntArray(6)
	private var maxBottom = 0
	private var onDone: (WidgetPlace?) -> Unit = {}
	private var onRemove: () -> Unit = {}

	/** Where it was before it was fitted, and its app's layout then: the fit is undone if that changes. */
	private var beforeFit: WidgetPlace? = null
	private var fitLayout = 0
	private val fit = Runnable { fitToContent() }
	private val redrawn: () -> Unit = {
		val view = target as? WidgetHostView
		val before = beforeFit
		if (view != null && before != null && view.layoutId != fitLayout) {
			beforeFit = null
			pager?.setPlace(view, before)
		}
	}

	private val slop = ViewConfiguration.get(context).scaledTouchSlop
	private val grab = context.dp(24)
	private var downX = 0f
	private var downY = 0f
	private var from: WidgetPlace? = null
	private var moving = false
	private var startEdge = false
	private var endEdge = false
	private var topEdge = false
	private var bottomEdge = false
	private var dragging = false
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val bounds = RectF()
	private val location = IntArray(2)
	private val origin = IntArray(2)
	private val follow = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> invalidate() }

	init {
		visibility = GONE
		setWillNotDraw(false)
		addView(buttons, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
	}

	private fun buildButtons(colors: Colors) {
		color = colors.primary
		buttons.removeAllViews()
		val ui = Ui(context, colors)
		buttons.addView(ui.iconButton(R.drawable.ic_refresh, "Reset widget place", Ui.ButtonStyle.TONAL) {
			target?.let { pager?.setPlace(it, null) }
			finish()
		}, LinearLayout.LayoutParams(context.dp(48), context.dp(48)).apply { marginEnd = context.dp(12) })
		buttons.addView(ui.iconButton(R.drawable.ic_delete, "Remove widget", Ui.ButtonStyle.TONAL) {
			if (target != null) {
				finish(keep = false)
				onRemove()
			}
		}, LinearLayout.LayoutParams(context.dp(48), context.dp(48)))
	}

	/**
	 * Starts editing [view], one of [pager]'s widgets; [onDone] gets where it ends up (null: its
	 * default place), [onRemove] is for the remove button.
	 */
	fun start(view: View, pager: WidgetPager, limits: IntArray, maxBottom: Int, onDone: (WidgetPlace?) -> Unit, onRemove: () -> Unit) {
		finish()
		target = view
		this.pager = pager
		this.limits = limits
		this.maxBottom = maxBottom
		this.onDone = onDone
		this.onRemove = onRemove
		view.addOnLayoutChangeListener(follow)
		(view as? WidgetHostView)?.onUpdated = redrawn
		visibility = VISIBLE
		invalidate()
	}

	/** Ends editing, if it's on, keeping where the widget is ([keep]) or not (it's being removed). */
	fun finish(keep: Boolean = true) {
		val view = target ?: return
		target = null
		visibility = GONE
		beforeFit = null
		removeCallbacks(fit)
		view.removeOnLayoutChangeListener(follow)
		(view as? WidgetHostView)?.apply {
			onUpdated = null
			resizing = false
		}
		val pager = pager ?: return
		if (keep) onDone(if (pager.isPlaced(view)) pager.placeOf(view) else null)
	}

	@SuppressLint("ClickableViewAccessibility")
	override fun onTouchEvent(event: MotionEvent): Boolean {
		val view = target ?: return false
		val pager = pager ?: return false
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				downX = event.x
				downY = event.y
				dragging = false
				from = pager.placeOf(view)
				updateBounds(view)
				val inX = event.x > bounds.left - grab && event.x < bounds.right + grab
				val inY = event.y > bounds.top - grab && event.y < bounds.bottom + grab
				val nearLeft = abs(event.x - bounds.left) < grab && inY
				val nearRight = abs(event.x - bounds.right) < grab && inY
				val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
				startEdge = if (rtl) nearRight else nearLeft
				endEdge = if (rtl) nearLeft else nearRight
				topEdge = abs(event.y - bounds.top) < grab && inX
				bottomEdge = abs(event.y - bounds.bottom) < grab && inX
				moving = !startEdge && !endEdge && !topEdge && !bottomEdge && bounds.contains(event.x, event.y)
			}

			MotionEvent.ACTION_MOVE -> {
				if (!dragging && (abs(event.x - downX) > slop || abs(event.y - downY) > slop)) {
					dragging = true
					beforeFit = null
					removeCallbacks(fit)
					// Redrawn at the new size only when the drag ends
					(view as? WidgetHostView)?.resizing = true
				}
				val start = from
				val now = pager.placeOf(view)
				if (dragging && start != null && now != null) {
					val next = dragged(start, event, pager)
					if (next.width != now.width || next.height != now.height) {
						performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
					}
					pager.setPlace(view, next)
				}
			}

			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
				dragging = false
				(view as? WidgetHostView)?.resizing = false
				if (!moving) postDelayed(fit, FIT_WAIT)
			} else if (event.actionMasked == MotionEvent.ACTION_UP && !bounds.contains(event.x, event.y)) {
				// A tap beside it accepts
				finish()
			}
		}
		return true
	}

	/** [start] moved or resized by the drag in [event]: each dragged edge moves, the opposite one stays. */
	private fun dragged(start: WidgetPlace, event: MotionEvent, pager: WidgetPager): WidgetPlace {
		val dx = ((event.x - downX) * if (layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1).toInt()
		val dy = (event.y - downY).toInt()
		val slot = pager.slotWidth
		if (moving) {
			val center = maxOf(0, slot - start.width) / 2
			var x = (start.x + dx).clamp(0, maxOf(0, slot - start.width))
			// Snaps to the middle of the screen
			if (abs(x - center) < context.dp(8)) x = center
			val y = (start.y + dy).clamp(pager.minTop, maxOf(pager.minTop, maxBottom - start.height))
			return WidgetPlace(x, y, start.width, start.height)
		}
		var left = start.x
		var right = left + start.width
		var top = start.y
		var bottom = top + start.height
		val column = slot - 2 * pager.inset
		if (startEdge) left = right - stop(start.width - dx, start.width, 0, right, column, right)
		if (endEdge) right = left + stop(start.width + dx, start.width, 0, slot - left, column, slot - left)
		if (topEdge) top = bottom - stop(start.height - dy, start.height, 2, bottom - pager.minTop, 0, 0)
		if (bottomEdge) bottom = top + stop(start.height + dy, start.height, 2, maxBottom - top, 0, 0)
		return WidgetPlace(left, top, right - left, bottom - top)
	}

	/**
	 * The size closest to [size] along one [axis] (0 across, 2 down; indexes [limits]) of the ones
	 * that change a widget: its [current] and smallest size, the home screen cell sizes widgets are made
	 * for (with its padding), and [a] and [b] (across: the default width and all the room there is). Within
	 * its limits and the [room] there is.
	 */
	private fun stop(size: Int, current: Int, axis: Int, room: Int, a: Int, b: Int): Int {
		val min = limits[axis]
		val max = minOf(limits[axis + 1], room)
		var best = current
		var i = -2
		while (true) {
			val stop = when (i) {
				-2 -> min
				-1 -> a
				0 -> b
				else -> context.dp(70 * i - 30) + limits[4 + axis / 2]
			}
			if (i > 0 && stop > max) break
			if (stop in min..max && abs(stop - size) < abs(best - size)) best = stop
			i++
		}
		return best
	}

	/** Shrinks the outline to what the widget draws, if that's smaller. */
	private fun fitToContent() {
		val view = target ?: return
		val pager = pager ?: return
		val place = pager.placeOf(view) ?: return
		if (dragging || view.width != place.width || view.height != place.height || !findDrawn(view)) return
		// Its own padding stays around what it draws (inside it for the built-in widgets)
		val padded = view is WidgetHostView
		val left = maxOf(0, drawn.left - if (padded) view.paddingLeft else 0)
		val top = maxOf(0, drawn.top - if (padded) view.paddingTop else 0)
		val right = minOf(view.width, drawn.right + if (padded) view.paddingRight else 0)
		val bottom = minOf(view.height, drawn.bottom + if (padded) view.paddingBottom else 0)
		val width = maxOf(right - left, minOf(limits[0], place.width))
		val height = maxOf(bottom - top, minOf(limits[2], place.height))
		if (width >= place.width && height >= place.height) return
		val fromStart = if (layoutDirection == LAYOUT_DIRECTION_RTL) view.width - right else left
		val x = (place.x + fromStart).coerceAtMost(place.x + place.width - width)
		val y = (place.y + top).coerceAtMost(place.y + place.height - height)
		beforeFit = place
		fitLayout = (view as? WidgetHostView)?.layoutId ?: 0
		pager.setPlace(view, WidgetPlace(x, y, width, height))
	}

	private val drawn = Rect()

	/**
	 * Puts in [drawn] the bounds of what [view] draws, from its pixels (its views' bounds can be much
	 * bigger than what they show). Drawn at a quarter of the size, to keep the buffer small.
	 */
	private fun findDrawn(view: View): Boolean {
		val w = (view.width + 3) / 4
		val h = (view.height + 3) / 4
		if (w <= 0 || h <= 0) return false
		val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
		try {
			val canvas = Canvas(bitmap)
			canvas.scale(0.25f, 0.25f)
			view.draw(canvas)
		} catch (_: RuntimeException) {
			// e.g. a hardware bitmap in another app's widget, which can't be drawn this way
			bitmap.recycle()
			return false
		}
		val pixels = IntArray(w * h)
		bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
		bitmap.recycle()
		var left = w
		var top = h
		var right = -1
		var bottom = -1
		for (y in 0 until h) for (x in 0 until w) if (pixels[y * w + x] ushr 24 > 16) {
			if (x < left) left = x
			if (x > right) right = x
			if (y < top) top = y
			bottom = y
		}
		if (right < 0) return false
		drawn.set(left * 4, top * 4, minOf(view.width, (right + 1) * 4), minOf(view.height, (bottom + 1) * 4))
		return true
	}

	private fun updateBounds(view: View) {
		getLocationInWindow(origin)
		view.getLocationInWindow(location)
		val left = (location[0] - origin[0]).toFloat()
		val top = (location[1] - origin[1]).toFloat()
		bounds.set(left, top, left + view.width, top + view.height)
	}

	override fun onDraw(canvas: Canvas) {
		val view = target ?: return
		updateBounds(view)
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = context.dpf(2f)
		paint.color = color
		val radius = context.dpf(16f)
		canvas.drawRoundRect(bounds, radius, radius, paint)
		// A handle on each corner and in the middle of each edge
		paint.style = Paint.Style.FILL
		val handle = context.dpf(8f)
		for (x in floatArrayOf(bounds.left, bounds.centerX(), bounds.right)) {
			for (y in floatArrayOf(bounds.top, bounds.centerY(), bounds.bottom)) {
				if (x != bounds.centerX() || y != bounds.centerY()) canvas.drawCircle(x, y, handle, paint)
			}
		}
		// The buttons above it at its end, or below it where there's no room above
		val w = context.dp(48 * 2 + 12)
		val h = context.dp(48)
		val gap = context.dpf(16f)
		val end = if (layoutDirection == LAYOUT_DIRECTION_RTL) bounds.left else bounds.right - w
		buttons.translationX = end.clamp(0f, (width - w).toFloat())
		buttons.translationY = if (bounds.top - gap - h >= 0) bounds.top - gap - h else bounds.bottom + gap
	}
}
