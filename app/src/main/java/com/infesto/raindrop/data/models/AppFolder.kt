package com.infesto.raindrop.data.models

import com.infesto.raindrop.util.Data

/**
 * A user-created, named group of apps. An app can belong to at most one folder.
 */
data class AppFolder(
	/** Small number, unique among the folders (new folders get the highest id + 1). */
	val id: Int,
	val label: String,
	val packageNames: List<String>
) : Data()
