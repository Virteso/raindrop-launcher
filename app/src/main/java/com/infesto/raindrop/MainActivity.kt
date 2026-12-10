package com.infesto.raindrop

import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.infesto.raindrop.data.LauncherModel
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.data.models.SystemBarIcons
import com.infesto.raindrop.data.models.ThemeSettings
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.ui.AppListView
import com.infesto.raindrop.ui.Colors
import com.infesto.raindrop.ui.FAVORITES_MARK
import com.infesto.raindrop.ui.HomeConfig
import com.infesto.raindrop.ui.HomeSettingsScreen
import com.infesto.raindrop.ui.HomeView
import com.infesto.raindrop.ui.ItemCallbacks
import com.infesto.raindrop.ui.LETTER_HEADER_HEIGHT
import com.infesto.raindrop.ui.Look
import com.infesto.raindrop.ui.Popups
import com.infesto.raindrop.ui.PositionEdit
import com.infesto.raindrop.ui.SETTINGS_MARK
import com.infesto.raindrop.ui.SIDE_INDEX_WIDTH
import com.infesto.raindrop.ui.Screen
import com.infesto.raindrop.ui.SettingsScreen
import com.infesto.raindrop.ui.SheetAction
import com.infesto.raindrop.ui.SideIndexView
import com.infesto.raindrop.ui.Ui
import com.infesto.raindrop.ui.actionSheet
import com.infesto.raindrop.ui.afterTextChanged
import com.infesto.raindrop.ui.circleRipple
import com.infesto.raindrop.ui.colorsFor
import com.infesto.raindrop.ui.defaultLauncherDialog
import com.infesto.raindrop.ui.dp
import com.infesto.raindrop.ui.dpf
import com.infesto.raindrop.ui.favoriteAction
import com.infesto.raindrop.ui.folderDialog
import com.infesto.raindrop.ui.folderPicker
import com.infesto.raindrop.ui.homeMenu
import com.infesto.raindrop.ui.layoutDirection
import com.infesto.raindrop.ui.listStartPadding
import com.infesto.raindrop.ui.mediaAccessDialog
import com.infesto.raindrop.ui.nameDialog
import com.infesto.raindrop.ui.roundRect
import com.infesto.raindrop.ui.setCursorColor
import com.infesto.raindrop.ui.withAlpha
import com.infesto.raindrop.util.hasMediaAccess
import com.infesto.raindrop.util.isDefaultLauncher
import com.infesto.raindrop.util.launchApp
import com.infesto.raindrop.util.openAppSettings
import com.infesto.raindrop.util.openHomeSettings
import com.infesto.raindrop.util.openMediaAccessSettings
import com.infesto.raindrop.util.uninstallApp
import kotlin.math.roundToInt

/** Range the favorites start position can be set to (percent of the screen height from the top). */
private const val HOME_ANCHOR_MIN = 5
private const val HOME_ANCHOR_MAX = 75

/** Maximum extra distance of the favorites and app list from the screen side (percent of the screen width). */
private const val HOME_SIDE_INSET_MAX = 25

/** Favorites position in px: [anchorY] from the top, [sideInset] from the side. */
private data class HomePosition(val anchorY: Int, val sideInset: Int)

/**
 * The launcher: favorites (home), the A-Z list and search, switched by the side index and the home
 * button, with the settings screens as a stack on top. All views are built once and only hidden, so
 * switching never builds anything.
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
    private var lookStyle: ListStyle? = null
    private var lookTheme: ThemeSettings? = null
    /** The look the launcher views were last styled with. */
    private var appliedLook: Look? = null

    private var state = LauncherState.MAIN
    private val screens = ArrayList<Screen>()
    /** Non-null while editing the favorites position: the unsaved draft. */
    private var draft: HomePosition? = null
    /** Index entry under the finger while scrubbing. */
    private var scrubLetter: String? = null
    private var wasJustStarted = false
    private var backCallback: Any? = null
    private var fontPicked: ((Uri) -> Unit)? = null
    /** Refreshes the open folder dialog, if any. */
    private var openFolder: Pair<Int, (LauncherItem.Folder?) -> Unit>? = null

    private lateinit var root: FrameLayout
    private lateinit var launcher: FrameLayout
    private lateinit var settings: FrameLayout
    private lateinit var home: HomeView
    private lateinit var allApps: AppListView
    private lateinit var searchList: AppListView
    private lateinit var sideIndex: SideIndexView
    private lateinit var searchBox: FrameLayout
    private lateinit var searchField: EditText
    private lateinit var searchIcon: ImageView
    private lateinit var searchClear: ImageView
    private var indexLetters: List<String> = emptyList()

    val screenWidth get() = root.width
    val screenHeight get() = root.height

    private val packageReceiver = object : BroadcastReceiver() {
        // Refresh the app list whenever a package is added, removed or changed
        override fun onReceive(context: Context?, intent: Intent?) = model.refreshApps()
    }
    private val modelListener: () -> Unit = { onModelChanged() }

    fun ui() = Ui(this, colors)

    fun indexLetters() = indexLetters

    @SuppressLint("SourceLockedOrientationActivity")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        setUpWindow()
        model = LauncherModel.get(this)
        updateLook()
        buildViews()
        setContentView(root)
        model.addListener(modelListener)
        Popups.onChange = { updateBack() }
        onModelChanged()
        updateViews(instant = true)

        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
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

    /** Edge to edge: transparent bars over the wallpaper; content is padded by the insets. */
    @Suppress("DEPRECATION")
    private fun setUpWindow() {
        // Creates the decor first: creating it later (in setContentView) re-reads the theme's bar
        // settings, which would turn the navigation bar contrast scrim back on
        window.decorView
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    /** Sets the status/navigation bar icon color (the bars themselves stay transparent). */
    @Suppress("DEPRECATION")
    private fun applySystemBarIcons() {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val darkIcons = when (model.theme.systemBarIcons) {
            SystemBarIcons.DEVICE -> !night
            SystemBarIcons.LIGHT -> true
            SystemBarIcons.DARK -> false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (darkIcons) mask else 0, mask)
        } else {
            val mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val flags = window.decorView.systemUiVisibility and mask.inv()
            window.decorView.systemUiVisibility = if (darkIcons) flags or mask else flags
        }
    }

    @Suppress("DEPRECATION") // system window insets, before Android 11
    private fun buildViews() {
        root = FrameLayout(this)
        launcher = FrameLayout(this)
        settings = FrameLayout(this)
        val callbacks = object : ItemCallbacks {
            override fun onApp(app: AppInfo) = launchApp(this@MainActivity, app)
            override fun onAppLong(app: AppInfo) = showAppMenu(app)
            override fun onFolder(folder: LauncherItem.Folder) = showFolder(folder)
            override fun onFolderLong(folder: LauncherItem.Folder) = showFolderMenu(folder)
        }

        searchList = AppListView(this, withHeaders = false).apply { this.callbacks = callbacks }
        allApps = AppListView(this, withHeaders = true).apply {
            this.callbacks = callbacks
        }
        home = HomeView(this, interactive = true).apply {
            this.callbacks = callbacks
            onBackgroundLongPress = { if (draft == null) showHomeMenu() }
        }
        // Later children are drawn on top; the shown view is raised above the rest (see show)
        listOf(searchList, allApps, home).forEach {
            launcher.addView(it, fill())
            it.alpha = 0f
            it.visibility = View.INVISIBLE
        }
        // Outside the views so a drag isn't interrupted when the index switches views
        sideIndex = SideIndexView(this).apply {
            // Lambdas rather than function references (::onScrub), which pull in Kotlin's reflection classes
            onLetter = { onScrub(it) }
            onScrubEnd = {
                scrubLetter = null
                allApps.setActiveLetter(null)
                updateViews(instant = true)
            }
            z = 3f
        }
        launcher.addView(sideIndex, fill())
        buildSearchBox()
        launcher.addView(searchBox)

        root.addView(launcher)
        root.addView(settings)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val (top, bottom) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.systemBars()).let { it.top to it.bottom }
            } else {
                insets.systemWindowInsetTop to insets.systemWindowInsetBottom
            }
            if (top != insetTop || bottom != insetBottom) {
                insetTop = top
                insetBottom = bottom
                layoutViews()
                screens.forEach { it.render() }
            }
            insets
        }
        // The default anchor and the list paddings depend on the screen size
        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (bottom - top != oldBottom - oldTop || right - left != oldRight - oldLeft) root.post { layoutViews() }
        }
    }

    private fun buildSearchBox() {
        searchField = EditText(this).apply {
            hint = "Search apps..."
            setSingleLine()
            background = null
            setPaddingRelative(dp(52), 0, dp(52), 0)
            gravity = Gravity.CENTER_VERTICAL
            afterTextChanged { updateSearch() }
        }
        searchIcon = ImageView(this).apply { setImageResource(R.drawable.ic_search) }
        searchClear = ImageView(this).apply {
            setImageResource(R.drawable.ic_clear)
            contentDescription = "Clear search"
            scaleType = ImageView.ScaleType.CENTER
            background = circleRipple()
            setOnClickListener { searchField.setText("") }
        }
        searchBox = FrameLayout(this).apply {
            addView(searchField, fill())
            addView(searchIcon, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER_VERTICAL or Gravity.START).apply {
                marginStart = dp(16)
            })
            addView(searchClear, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER_VERTICAL or Gravity.END).apply {
                marginEnd = dp(4)
            })
            visibility = View.GONE
            z = 4f
        }
    }

    private fun fill() = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)

    /** Everything that depends on the screen size, insets or style. */
    private fun layoutViews() {
        val style = model.listStyle
        val anchorY = anchorY()
        val listTop = insetTop + dp(16)
        allApps.setPaddingRelative(
            listStartPadding(this, sideInsetPx()), listTop, dp(SIDE_INDEX_WIDTH), insetBottom + dp(16)
        )
        // Space above the first letter so that, unscrolled, its first app sits at the anchor too
        // (the same place scrubbing puts every letter's first app)
        val headerHeight = (dpf(LETTER_HEADER_HEIGHT.toFloat()) * style.appScale).roundToInt()
        allApps.setLeadingSpace((anchorY - listTop - headerHeight).coerceAtLeast(0))
        searchList.setPadding(0, insetTop + dp(60), 0, insetBottom + dp(16))
        // Starts on the favorites' top edge, leaving the area above free like on the home screen
        sideIndex.topSpace = anchorY
        sideIndex.bottomSpace = insetBottom + dp(16)
        searchBox.layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, dp(56)).apply {
            setMargins(dp(16), insetTop, dp(16), 0)
        }
        bindHome()
    }

    private fun savedPosition() = HomePosition(model.homeAnchorY(root.height), model.homeSideInset)

    private fun currentPosition() = draft ?: savedPosition()

    /** Where the favorites start (px from the top); scrubbing puts each letter's first app here too. */
    private fun anchorY() = currentPosition().anchorY

    private fun sideInsetPx() = currentPosition().sideInset

    private fun bindHome() {
        val position = currentPosition()
        home.bind(HomeConfig(
            model.favoriteItems, look, position.anchorY, position.sideInset, model.showFavoriteLabels,
            model.showHomeClock, model.showHomeMedia, insetTop, insetBottom
        ))
    }

    private fun updateLook() {
        if (::look.isInitialized && lookStyle == model.listStyle && lookTheme == model.theme) return
        lookStyle = model.listStyle
        lookTheme = model.theme
        colors = colorsFor(model.theme)
        look = Look(this, model.listStyle, colors)
    }

    private fun onModelChanged() {
        updateLook()
        val lookChanged = appliedLook !== look
        if (lookChanged) {
            appliedLook = look
            listOf(allApps, searchList, sideIndex).forEach { it.layoutDirection = look.style.layoutDirection }
            allApps.look = look
            searchList.look = look
            sideIndex.look = look
            // Optional black layer behind the app list and search results
            allApps.setBackgroundColor(colors.listBackground)
            searchList.setBackgroundColor(colors.listBackground)
            styleSearchBox()
            applySystemBarIcons()
        }
        allApps.setGroups(
            model.letterGroups,
            AppListView.settingsActions(
                onSettings = { openSettings(SettingsScreen(this)) },
                onInfo = { openAppSettings(this, packageName) }
            ),
            force = lookChanged
        )
        indexLetters = listOf(FAVORITES_MARK) + model.letterGroups.map { it.first } + SETTINGS_MARK
        sideIndex.letters = indexLetters
        updateSearch()
        layoutViews()
        updateViews(instant = true)
        openFolder?.let { (id, refresh) ->
            refresh(model.alphabeticalItems.firstOrNull { it is LauncherItem.Folder && it.folder.id == id } as? LauncherItem.Folder)
        }
        screens.lastOrNull()?.onModelChanged()
    }

    private fun styleSearchBox() {
        // Translucent theme surface so the wallpaper shows through; text follows the theme
        searchBox.background = roundRect(withAlpha(colors.surfaceContainer, 0.8f), dpf(12f), colors.outline, dp(1))
        searchField.setTextColor(colors.onBackground)
        searchField.setHintTextColor(colors.onSurfaceVariant)
        searchField.setCursorColor(colors.primary)
        val tint = ColorStateList.valueOf(colors.onBackground)
        searchIcon.imageTintList = tint
        searchClear.imageTintList = tint
    }

    private fun updateSearch() {
        val query = searchField.text.toString()
        searchList.setItems(model.search(query).map { LauncherItem.App(it) })
        searchClear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
    }

    // --- Switching views ---

    private fun setState(newState: LauncherState) {
        if (newState == state) return
        val wasSearch = state == LauncherState.SEARCH
        state = newState
        // Leaving the home screen (e.g. home button -> search) cancels position editing
        if (newState != LauncherState.MAIN) setDraft(null)
        if (wasSearch) hideSearch()
        if (newState == LauncherState.SEARCH) showSearch()
        updateViews(instant = scrubLetter != null)
        applySystemBarIcons()
        updateBack()
    }

    /** Shows the view for the state; while scrubbing it follows the letter. Fades unless [instant]. */
    private fun updateViews(instant: Boolean) {
        val shown = scrubLetter?.let { if (it == FAVORITES_MARK) LauncherState.MAIN else LauncherState.ALL_APPS } ?: state
        show(searchList, shown == LauncherState.SEARCH, instant)
        show(allApps, shown == LauncherState.ALL_APPS, instant)
        show(home, shown == LauncherState.MAIN, instant)
        sideIndex.visibility =
            if (draft == null && (state == LauncherState.MAIN || state == LauncherState.ALL_APPS)) View.VISIBLE else View.GONE
        sideIndex.lettersVisible = model.showHomeIndex || state != LauncherState.MAIN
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

    private fun onScrub(index: Int) {
        val letter = indexLetters.getOrNull(index) ?: return
        scrubLetter = letter
        allApps.setActiveLetter(letter)
        if (index == 0) {
            setState(LauncherState.MAIN)
        } else {
            // Put the letter's (or settings section's) first entry (header + 1) at the anchor. The
            // list clamps at its end when it's too short.
            allApps.headerIndices.getOrNull(index - 1)?.let {
                allApps.setSelectionFromTop(it + 1, anchorY() - allApps.paddingTop)
            }
            setState(LauncherState.ALL_APPS)
        }
        updateViews(instant = true)
    }

    private fun showSearch() {
        searchField.setText("")
        searchBox.visibility = View.VISIBLE
        searchBox.alpha = 0f
        searchBox.animate().alpha(1f).setDuration(150)
        focusSearch()
    }

    private fun focusSearch() {
        searchField.requestFocus()
        searchField.postDelayed({
            getSystemService(InputMethodManager::class.java).showSoftInput(searchField, 0)
        }, 100)
    }

    private fun hideSearch() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(searchField.windowToken, 0)
        searchField.clearFocus()
        searchBox.animate().cancel()
        searchBox.visibility = View.GONE
        searchField.setText("")
    }

    // --- Favorites position editing ---

    private fun setDraft(position: HomePosition?) {
        val wasEditing = draft != null
        draft = position
        if (position == null) {
            if (wasEditing) {
                home.setEdit(null)
                layoutViews()
            }
        } else {
            val saved = savedPosition()
            home.setEdit(PositionEdit(
                onMoveBy = { dx, dy ->
                    val current = draft ?: return@PositionEdit
                    // The side inset grows away from the start edge, which is the right edge when mirrored
                    val sideDelta = if (look.style.mirrored) -dx else dx
                    val h = root.height
                    setDraft(HomePosition(
                        anchorY = (current.anchorY + dy).coerceIn(h * HOME_ANCHOR_MIN / 100, h * HOME_ANCHOR_MAX / 100),
                        sideInset = (current.sideInset + sideDelta).coerceIn(0, root.width * HOME_SIDE_INSET_MAX / 100)
                    ))
                },
                onAccept = {
                    model.setHomePosition(position.anchorY, position.sideInset)
                    setDraft(null)
                },
                // The draft starts at the saved position, so moved == differs from it
                onReset = if (position != saved) ({ setDraft(saved) }) else null
            ))
            layoutViews()
        }
        updateViews(instant = true)
        updateBack()
    }

    /** Opens the home screen with the position bar (e.g. from the home screen settings). */
    fun editHomePosition() {
        closeSettings()
        setDraft(savedPosition())
    }

    // --- Popups ---

    private fun showHomeMenu() = ui().homeMenu(
        onEditPosition = { setDraft(savedPosition()) },
        onHomeSettings = { openSettings(HomeSettingsScreen(this)) },
        onLauncherSettings = { openSettings(SettingsScreen(this)) }
    )

    /** Stateful icons show the current state (filled star = favorite, crossed-out eye = hidden). */
    private fun showAppMenu(app: AppInfo) {
        val pkg = app.packageName
        val folder = model.folders.firstOrNull { pkg in it.packageNames }
        val hidden = pkg in model.hidden
        val ui = ui()
        ui.actionSheet(app.label, listOf(
            SheetAction(R.drawable.ic_delete, "Uninstall") { uninstallApp(this, pkg) },
            SheetAction(R.drawable.ic_edit, "Rename") {
                ui.nameDialog(
                    "Rename app", app.label, "Rename", { model.renameApp(pkg, it) },
                    // Clearing the field restores the app's own name, shown as the hint
                    placeholder = model.originalLabel(pkg) ?: app.label,
                    allowBlank = true
                )
            },
            if (folder != null) {
                SheetAction(0, "Remove from \"${folder.label}\"", R.drawable.ic_clear) { model.removeFromFolder(pkg) }
            } else {
                SheetAction(0, "Add to folder", R.drawable.ic_add) {
                    ui.folderPicker(
                        app, model.folders, model.allApps.associateBy { it.packageName }, hidden, look.style,
                        onFolderSelected = { id, hide -> model.addToFolder(id, pkg, hide) },
                        onNewFolder = { hide -> ui.nameDialog("New folder", "", "Create", { model.createFolder(it, pkg, hide) }) }
                    )
                }
            },
            SheetAction(
                if (hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility, if (hidden) "Unhide app" else "Hide app"
            ) { model.toggleHidden(pkg) },
            favoriteAction(pkg in model.favorites) { model.toggleFavorite(pkg) },
            SheetAction(R.drawable.ic_info, "App info") { openAppSettings(this, pkg) }
        )) { openSettings(SettingsScreen(this)) }
    }

    private fun showFolder(folder: LauncherItem.Folder) {
        val refresh = ui().folderDialog(folder, look, { launchApp(this, it) }, { showAppMenu(it) }) { openFolder = null }
        openFolder = folder.folder.id to refresh
    }

    private fun showFolderMenu(folder: LauncherItem.Folder) {
        val ui = ui()
        val id = folder.folder.id
        ui.actionSheet(folder.label, listOf(
            SheetAction(R.drawable.ic_delete, "Delete folder") { model.deleteFolder(id) },
            SheetAction(R.drawable.ic_edit, "Rename folder") {
                ui.nameDialog("Rename folder", folder.label, "Rename", { model.renameFolder(id, it) })
            },
            favoriteAction(id.toString() in model.favorites) { model.toggleFavorite(id.toString()) }
        )) { openSettings(SettingsScreen(this)) }
    }

    // --- Settings screens ---

    private fun openSettings(screen: Screen) {
        Popups.dismissAll()
        setState(LauncherState.MAIN)
        setDraft(null)
        closeSettings()
        push(screen)
    }

    fun push(screen: Screen) {
        screens.lastOrNull()?.view?.visibility = View.GONE
        screens += screen
        settings.addView(screen.view)
        screen.render()
        // The launcher stays laid out (only hidden) under the settings, so leaving them is instant
        launcher.visibility = View.INVISIBLE
        updateBack()
    }

    fun pop() {
        val screen = screens.removeLastOrNull() ?: return
        settings.removeView(screen.view)
        val below = screens.lastOrNull()
        if (below == null) {
            launcher.visibility = View.VISIBLE
            setState(LauncherState.MAIN)
        } else {
            below.view.visibility = View.VISIBLE
            below.onShown()
        }
        hideKeyboard()
        updateBack()
    }

    fun closeSettings() {
        screens.clear()
        settings.removeAllViews()
        launcher.visibility = View.VISIBLE
        hideKeyboard()
        updateBack()
    }

    private fun hideKeyboard() =
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)

    /** Opens the file picker; [onPicked] gets the chosen file. */
    fun pickFont(onPicked: (Uri) -> Unit) {
        fontPicked = onPicked
        // Font files have no reliable MIME type across file managers, so allow any file;
        // importing checks that it really is a font
        @Suppress("DEPRECATION")
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_FONT
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_FONT && resultCode == RESULT_OK) data?.data?.let { fontPicked?.invoke(it) }
        fontPicked = null
    }

    // --- Back and home ---

    private fun canGoBack() = Popups.isOpen || screens.isNotEmpty() || state != LauncherState.MAIN || draft != null

    private fun goBack() {
        when {
            Popups.isOpen -> Popups.dismissTop()
            screens.isNotEmpty() -> pop()
            draft != null -> setDraft(null)
            else -> setState(LauncherState.MAIN)
        }
    }

    /** System back replaces on-screen back buttons; on the plain home screen it does nothing. */
    private fun updateBack() {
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

    override fun onStart() {
        super.onStart()
        wasJustStarted = true
    }

    override fun onResume() {
        super.onResume()
        applySystemBarIcons()
        wasJustStarted = false
        if (state == LauncherState.SEARCH) focusSearch()
        screens.lastOrNull()?.onShown()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) && !wasJustStarted) onHomeButton()
    }

    /** Home on the plain home screen opens search; anywhere else it returns to the home screen. */
    private fun onHomeButton() {
        Popups.dismissAll()
        if (screens.isEmpty() && state == LauncherState.MAIN) {
            setState(LauncherState.SEARCH)
        } else {
            closeSettings()
            setState(LauncherState.MAIN)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        model.removeListener(modelListener)
        unregisterReceiver(packageReceiver)
        Popups.dismissAll()
        Popups.onChange = {}
    }

    private companion object {
        const val REQUEST_FONT = 1
    }
}
