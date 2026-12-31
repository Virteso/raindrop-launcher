package com.infesto.raindrop.data.models

import com.infesto.raindrop.util.Data

/** What the home screen shows besides the favorites' icons. The one in the model isn't changed: edit a copy. */
data class HomeOptions(
	/** The favorites' names. */
	var labels: Boolean = true,
	/** Whether the alphabet is drawn (it stays usable when hidden). */
	var index: Boolean = true,
	var clock: Boolean = false,
	/** The controls for playing media. */
	var media: Boolean = false
) : Data()
