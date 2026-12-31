package com.infesto.raindrop

import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.infesto.raindrop.data.LauncherModel
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.data.models.ThemeSettings
import com.infesto.raindrop.ui.Colors
import com.infesto.raindrop.ui.FAVORITES_MARK
import com.infesto.raindrop.ui.FolderPopup
import com.infesto.raindrop.ui.ItemCallbacks
import com.infesto.raindrop.ui.Look
import com.infesto.raindrop.ui.Popups
import com.infesto.raindrop.ui.Ui
import com.infesto.raindrop.ui.colorsFor
import com.infesto.raindrop.ui.defaultLauncherDialog
import com.infesto.raindrop.ui.folderDialog
import com.infesto.raindrop.ui.mediaAccessDialog
import com.infesto.raindrop.util.applySystemBarIcons
import com.infesto.raindrop.util.hasMediaAccess
import com.infesto.raindrop.util.isDefaultLauncher
import com.infesto.raindrop.util.isLauncherChange
import com.infesto.raindrop.util.items
import com.infesto.raindrop.util.launchApp
import com.infesto.raindrop.util.openHomeSettings
import com.infesto.raindrop.util.openMediaAccessSettings
import com.infesto.raindrop.util.setUpEdgeToEdge

/**
 * The launcher: favorites (home), the A-Z list and search, switched by the side index and the home
 * button, with the settings screens as a stack on top. All views are built once and only hidden, so
 * switching never builds anything.
 *
 * Each of the three views and its handling is in its own page ([HomePage], [AppListPage],
 * [SearchPage]), as are the settings screens ([SettingsPage]); this activity switches between them
 * and handles the back and home buttons.
 * The app and folder menus are in ItemMenus.kt.
 */
class MainActivity : Activity() {
	lateinit var model: LauncherModel
		private set
	var insetTop = 0
		private set
	var insetBottom = 0
		private set
	lateinit var look: Look
		private set
	private lateinit var colors: Colors
	private var lookTheme: ThemeSettings? = null

	/** The look the launcher views were last styled with. */
	private var appliedLook: Look? = null

	var state = LauncherState.MAIN
		private set

	private var wasJustStarted = false
	private var backCallback: Any? = null
	private var fontPicked: ((Uri) -> Unit)? = null

	/** The popups of the folders opened since the last model change, by folder id. */
	private val folderPopups = HashMap<Int, FolderPopup>()

	/** The folder opened last (maybe closed again), with its id. */
	private var openFolder: Pair<Int, FolderPopup>? = null

	private lateinit var root: FrameLayout
	private lateinit var launcher: FrameLayout
	lateinit var settings: SettingsPage
		private set
	lateinit var home: HomePage
		private set
	private lateinit var appList: AppListPage
	private lateinit var search: SearchPage

	val screenWidth get() = root.width
	val screenHeight get() = root.height

	private val packageReceiver = object : BroadcastReceiver() {
		override fun onReceive(context: Context, intent: Intent) {
			val pkg = intent.data?.schemeSpecificPart ?: return
			if (intent.action != Intent.ACTION_PACKAGE_CHANGED || isLauncherChange(context, pkg, intent)) {
				model.refreshApps(pkg)
			}
		}
	}
	private val modelListener: () -> Unit = { onModelChanged() }

	fun ui() = Ui(this, colors)

	fun indexLetters() = appList.letters

	// --- Lifecycle ---

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		@SuppressLint("SourceLockedOrientationActivity")
		requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
		setUpEdgeToEdge()
		model = LauncherModel.get(this)
		updateLook()
		buildViews()
		home.appWidgets.restoreState(savedInstanceState)
		setContentView(root)
		model.addListener(modelListener)
		Popups.onChange = { updateBack() }
		onModelChanged()
		updateViews(instant = true)

		registerReceiver(packageReceiver, IntentFilter().apply {
			addAction(Intent.ACTION_PACKAGE_ADDED)
			addAction(Intent.ACTION_PACKAGE_REMOVED)
			addAction(Intent.ACTION_PACKAGE_REPLACED)
			addAction(Intent.ACTION_PACKAGE_CHANGED)
			addDataScheme("package")
		})
		if (model.shouldOfferMedia()) {
			model.mediaOffered()
			ui().mediaAccessDialog {
				model.setShowHomeMedia(true)
				// Opened from here too (not just the home settings): the controls stay empty without access
				if (!hasMediaAccess(this)) openMediaAccessSettings(this)
			}
		}
		// Opened last, so it's on top: setting the default home app comes first
		if (!isDefaultLauncher(this)) ui().defaultLauncherDialog { openHomeSettings(this) }
	}

	override fun onStart() {
		super.onStart()
		wasJustStarted = true
		home.appWidgets.startListening()
	}

	override fun onStop() {
		super.onStop()
		home.stopResizing()
		home.appWidgets.stopListening()
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		home.appWidgets.saveState(outState)
	}

	override fun onResume() {
		super.onResume()
		applySystemBarIcons(model.theme.systemBarIcons)
		wasJustStarted = false
		if (state == LauncherState.SEARCH) search.focus()
		settings.onShown()
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		if (intent.hasCategory(Intent.CATEGORY_HOME) && !wasJustStarted) onHomeButton()
	}

	override fun onDestroy() {
		super.onDestroy()
		model.removeListener(modelListener)
		unregisterReceiver(packageReceiver)
		Popups.dismissAll()
		Popups.onChange = {}
	}

	// --- Building and laying out the views ---

	private fun buildViews() {
		root = FrameLayout(this)
		launcher = FrameLayout(this)
		settings = SettingsPage(this, launcher)
		val callbacks = object : ItemCallbacks {
			override fun onApp(app: AppInfo) = launchApp(this@MainActivity, app)
			override fun onAppLong(app: AppInfo) = showAppMenu(app)
			override fun onFolder(folder: LauncherItem.Folder) = showFolder(folder)
			override fun onFolderLong(folder: LauncherItem.Folder) = showFolderMenu(folder)
		}
		search = SearchPage(this, callbacks)
		appList = AppListPage(this, callbacks)
		home = HomePage(this, callbacks)

		// Later children are drawn on top; the shown view is raised above the rest (see show)
		items(search.list, appList.list, home.view).forEach { launcher.addView(it, fill()); it.alpha = 0f; it.visibility = View.INVISIBLE }
		launcher.addView(appList.sideIndex, fill())
		// On the home screen, presses on a widget reach it (its long press, its resize handles)
		appList.sideIndex.passesThrough = { x, y -> state == LauncherState.MAIN && home.view.isWidgetAt(x, y) }
		launcher.addView(search.box)

		root.addView(launcher)
		root.addView(settings.view)
		root.setOnApplyWindowInsetsListener { _, insets ->
			val bars = insets.getInsets(WindowInsets.Type.systemBars())
			val (top, bottom) = bars.top to bars.bottom
			if (top != insetTop || bottom != insetBottom) {
				insetTop = top
				insetBottom = bottom
				layoutViews()
				settings.render()
			}
			insets
		}
		// The default anchor and the list paddings depend on the screen size
		root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
			if (bottom - top != oldBottom - oldTop || right - left != oldRight - oldLeft) root.post { layoutViews() }
		}
	}

	private fun fill() = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)

	/** Everything that depends on the screen size, insets, style or favorites position. */
	fun layoutViews() {
		val position = home.position()
		appList.layout(position.anchorY, position.sideInset, insetTop, insetBottom)
		search.layout(insetTop, insetBottom)
		home.bind(insetTop, insetBottom)
	}

	// --- Reacting to model changes ---

	private fun updateLook() {
		if (::look.isInitialized && look.style == model.listStyle && lookTheme == model.theme) return
		lookTheme = model.theme
		colors = colorsFor(model.theme)
		look = Look(this, model.listStyle, colors)
	}

	private fun onModelChanged() {
		updateLook()
		val lookChanged = appliedLook !== look
		if (lookChanged) {
			appliedLook = look
			appList.applyLook(look, colors)
			search.applyLook(look, colors)
			applySystemBarIcons(model.theme.systemBarIcons)
		}
		appList.update(force = lookChanged)
		search.update()
		layoutViews()
		updateViews(instant = true)
		folderPopups.clear()
		openFolder?.let { (id, popup) ->
			popup.refresh(model.alphabeticalItems.firstOrNull { it is LauncherItem.Folder && it.folder.id == id } as? LauncherItem.Folder)
		}
		settings.onModelChanged()
	}

	// --- Switching views ---

	fun setState(newState: LauncherState) {
		if (newState == state) return
		val wasSearch = state == LauncherState.SEARCH
		state = newState
		// Leaving the home screen (e.g. home button -> search) cancels position editing
		if (newState != LauncherState.MAIN) { home.stopEditing(); home.stopResizing() }
		// Leaving the app list ends managing it
		if (newState != LauncherState.ALL_APPS) appList.stopManaging()
		if (wasSearch) search.close()
		if (newState == LauncherState.SEARCH) search.open()
		updateViews(instant = appList.scrubLetter != null)
		applySystemBarIcons(model.theme.systemBarIcons)
		updateBack()
	}

	/** Shows the view for the state; while scrubbing it follows the letter. Fades unless [instant]. */
	fun updateViews(instant: Boolean) {
		val shown = appList.scrubLetter?.let { if (it == FAVORITES_MARK) LauncherState.MAIN else LauncherState.ALL_APPS } ?: state
		show(search.list, shown == LauncherState.SEARCH, instant)
		show(appList.list, shown == LauncherState.ALL_APPS, instant)
		show(home.view, shown == LauncherState.MAIN, instant)
		appList.showIndex(
			visible = !home.isEditing && !home.isResizing && (state == LauncherState.MAIN || state == LauncherState.ALL_APPS),
			lettersVisible = model.showHomeIndex || state != LauncherState.MAIN
		)
	}

	private fun show(view: View, visible: Boolean, instant: Boolean) {
		// The shown view on top, so it gets the touches
		view.z = if (visible) 2f else 0f
		val target = if (visible) 1f else 0f
		if (view.alpha == target && (view.visibility == View.VISIBLE) == visible) return
		view.animate().cancel()
		if (visible) {
			view.visibility = View.VISIBLE
			if (instant) view.alpha = 1f else view.animate().alpha(1f).setDuration(300)
		} else if (instant || view.visibility != View.VISIBLE) {
			view.alpha = 0f
			view.visibility = View.INVISIBLE
		} else {
			view.animate().alpha(0f).setDuration(300).withEndAction { view.visibility = View.INVISIBLE }
		}
	}

	/** Opens the home screen in favorites edit mode (e.g. from the settings). */
	fun editFavorites() {
		settings.close()
		home.startEditing()
	}

	// --- Folders (app and folder menus: ItemMenus.kt) ---

	private fun showFolder(folder: LauncherItem.Folder) {
		val id = folder.folder.id
		val popup = folderPopups[id]?.also { it.show() }
			?: ui().folderDialog(folder, look, { launchApp(this, it) }, { showAppMenu(it) }).also { folderPopups[id] = it }
		openFolder = id to popup
	}

	// --- Font picking (for the style settings) ---

	/** Opens the file picker; [onPicked] gets the chosen file. */
	fun pickFont(onPicked: (Uri) -> Unit) {
		fontPicked = onPicked
		// Font files have no reliable MIME type across file managers, so allow any file;
		// importing checks that it really is a font
		startActivityForResult(
			Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_FONT
		)
	}

	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (home.appWidgets.onActivityResult(requestCode, resultCode)) return
		if (requestCode == REQUEST_FONT && resultCode == RESULT_OK) data?.data?.let { fontPicked?.invoke(it) }
		fontPicked = null
	}

	// --- Back and home ---

	private fun canGoBack() =
		Popups.isOpen || settings.isOpen || state != LauncherState.MAIN || home.isEditing || home.isResizing ||
			appList.isManaging

	private fun goBack() {
		when {
			Popups.isOpen -> Popups.dismissTop()
			settings.isOpen -> settings.pop()
			home.isResizing -> home.stopResizing()
			home.isEditing -> home.stopEditing()
			appList.isManaging -> appList.stopManaging()
			else -> setState(LauncherState.MAIN)
		}
	}

	/** System back replaces on-screen back buttons; on the plain home screen it does nothing. */
	fun updateBack() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
		val wanted = canGoBack()
		if (wanted && backCallback == null) {
			val callback = OnBackInvokedCallback { goBack() }
			onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
			backCallback = callback
		} else if (!wanted && backCallback != null) {
			onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback)
			backCallback = null
		}
	}

	@SuppressLint("GestureBackNavigation")
	@Deprecated("Deprecated in Java")
	override fun onBackPressed() {
		// Only reached before Android 13 (see updateBack)
		if (canGoBack()) goBack()
	}

	/** Home on the plain home screen opens search; anywhere else it returns to the home screen. */
	private fun onHomeButton() {
		Popups.dismissAll()
		if (!settings.isOpen && state == LauncherState.MAIN) {
			setState(LauncherState.SEARCH)
		} else {
			settings.close()
			setState(LauncherState.MAIN)
		}
	}

	private companion object {
		const val REQUEST_FONT = 1
	}
}
