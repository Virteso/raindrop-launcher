package com.infesto.raindrop.util

import android.text.TextUtils
import java.util.Collections

/*
 * (size) Small stand-ins for Kotlin library functions that pull in much more code than they need
 * here. For the same reason empty lists are made with ArrayList() rather than emptyList().
 */

/** Instead of listOf with several items, which can also give Kotlin's own empty list. */
fun <T> items(vararg items: T): List<T> = items.asList()

/**
 * Base of the data classes, which then get no toString and hashCode of their own: they're only
 * compared, never printed or used as keys.
 */
abstract class Data {
	final override fun toString() = ""
	final override fun hashCode() = 0
	abstract override fun equals(other: Any?): Boolean
}

/** The value called [name], or [default]. */
fun <T : Enum<T>> Array<T>.named(name: String?, default: T): T {
	for (value in this) if (value.name == name) return value
	return default
}

/** Something shown in the A-Z order. */
interface Labeled {
	val label: String
}

fun <T : Labeled> Collection<T>.sortedByLabel(): List<T> {
	val list = ArrayList(this)
	Collections.sort(list) { a, b -> a.label.lowercase().compareTo(b.label.lowercase()) }
	return list
}

fun Int.clamp(min: Int, max: Int) = maxOf(min, minOf(this, max))

fun Float.clamp(min: Float, max: Float) = maxOf(min, minOf(this, max))

/** Instead of minus, which can also give Kotlin's own empty set. */
fun Set<String>.without(other: Collection<String>): Set<String> = HashSet(this).apply { removeAll(other) }

/** The number this is the plain digits of, or null (folder and widget ids, among package names). */
fun String.toId(): Int? = if (isEmpty() || !TextUtils.isDigitsOnly(this)) null else Integer.parseInt(this)
