package com.infesto.raindrop.data.models

/**
 * A user-created, named group of apps. An app can belong to at most one folder.
 */
data class AppFolder(
    val id: String,
    val name: String,
    val packageNames: List<String>
)
