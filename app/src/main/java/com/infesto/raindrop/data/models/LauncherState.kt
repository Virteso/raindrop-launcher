package com.infesto.raindrop.data.models

enum class LauncherState {
    MAIN,             // Shows only favorites
    ALL_APPS,         // Shows all apps A-Z
    SEARCH,           // Shows search bar and 5 results
    SETTINGS,         // Main settings menu
    HOME_SETTINGS,    // Home screen settings
    THEME_SETTINGS,    // Colors and background darkening
    ALPHABET_SETTINGS, // Alphabet scroll bar and letter headers: font and size
    APP_SETTINGS,      // App rows: font, size and icon shape
    CLOCK_SETTINGS,    // Home screen clock: font and size
    MANAGE_FAVORITES, // Reorder and toggle favorites
    MANAGE_HIDDEN;    // Toggle hidden apps

    /** One of the launcher's own views (favorites, A-Z list, search), not a settings screen. */
    val isLauncherView: Boolean get() = this == MAIN || this == ALL_APPS || this == SEARCH
}
