package com.infesto.raindrop.data.models

/** The launcher's own views. Settings screens are a separate stack on top (see MainActivity). */
enum class LauncherState {
    MAIN,     // Shows only favorites
    ALL_APPS, // Shows all apps A-Z
    SEARCH    // Shows search bar and 5 results
}
