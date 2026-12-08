package com.infesto.raindrop.data.models

enum class LauncherState {
    MAIN,             // Shows only favorites
    ALL_APPS,         // Shows all apps A-Z
    SEARCH,           // Shows search bar and 5 results
    SETTINGS,         // Main settings menu
    HOME_SETTINGS,    // Home screen settings
    APPEARANCE,       // Font and sizes of the app list and alphabet
    MANAGE_FAVORITES, // Reorder and toggle favorites
    MANAGE_HIDDEN     // Toggle hidden apps
}
