package com.akshat.dotfiles

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import org.json.JSONArray

private val Context.preferences by preferencesDataStore("library")
private val rootsKey = stringPreferencesKey("locations")
private val pinsKey = stringPreferencesKey("pins")
private val recentKey = stringPreferencesKey("recent")
private val rememberKey = booleanPreferencesKey("history")
private val hiddenKey = booleanPreferencesKey("hidden")
private val orderKey = stringPreferencesKey("sort")
private val compactKey = booleanPreferencesKey("compact")
private val accentKey = intPreferencesKey("accent")
private val gridKey = booleanPreferencesKey("grid")
private val directionKey = booleanPreferencesKey("descending")

fun List<Place>.encoded() = JSONArray().also { array ->
    forEach { array.put(JSONArray().put(it.tree).put(it.id).put(it.name)) }
}.toString()

fun places(value: String?): List<Place> {
    val array = JSONArray(value ?: "[]")
    return List(array.length()) { i ->
        val row = array.getJSONArray(i)
        Place(row.getString(0), row.getString(1), row.getString(2))
    }
}

data class Library(
    val roots: List<Place> = emptyList(),
    val pins: List<Place> = emptyList(),
    val recent: List<Place> = emptyList(),
    val history: Boolean = true,
    val hidden: Boolean = false,
    val order: Order = Order.NAME,
    val descending: Boolean = false,
    val grid: Boolean = false,
    val compact: Boolean = false,
    val accent: Int = 0,
) {
    fun remove(tree: String) = copy(
        roots = roots.filterNot { it.tree == tree },
        pins = pins.filterNot { it.tree == tree },
        recent = recent.filterNot { it.tree == tree },
    )

    fun record(item: Place) = if (!history || !item.local && roots.none { it.tree == item.tree }) this
        else copy(recent = recentFirst(recent, item) { it.uri.toString() })
}

fun Preferences.library() = Library(
    places(this[rootsKey]), places(this[pinsKey]), places(this[recentKey]),
    this[rememberKey] ?: true, this[hiddenKey] ?: false,
    Order.entries.find { it.name == this[orderKey] } ?: Order.NAME, this[directionKey] ?: false, this[gridKey] ?: false,
    this[compactKey] ?: false, this[accentKey] ?: 0,
)

class LibraryStore(context: Context) {
    private val store = context.preferences
    val data = store.data

    suspend fun update(change: (Library) -> Library) {
        store.edit { prefs ->
            val next = change(prefs.library())
            prefs[rootsKey] = next.roots.encoded()
            prefs[pinsKey] = next.pins.encoded()
            prefs[recentKey] = if (next.history) next.recent.encoded() else "[]"
            prefs[rememberKey] = next.history
            prefs[hiddenKey] = next.hidden
            prefs[orderKey] = next.order.name
            prefs[directionKey] = next.descending
            prefs[gridKey] = next.grid
            prefs[compactKey] = next.compact
            prefs[accentKey] = next.accent
        }
    }
}
