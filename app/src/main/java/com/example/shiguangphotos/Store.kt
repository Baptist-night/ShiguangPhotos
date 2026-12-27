package com.example.shiguangphotos

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class CustomAlbum(val id: String, var name: String, val itemIds: MutableSet<Long>)

/** Local-only preferences: favorites, hidden items, custom albums, theme, searches. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("shiguang_photos", Context.MODE_PRIVATE)

    var themeMode: String
        get() = prefs.getString("theme_mode", "system") ?: "system"
        set(v) = prefs.edit().putString("theme_mode", v).apply()

    private fun longSet(key: String): MutableSet<Long> =
        (prefs.getStringSet(key, emptySet()) ?: emptySet()).mapNotNull { it.toLongOrNull() }
            .toMutableSet()

    private fun saveLongSet(key: String, set: Set<Long>) =
        prefs.edit().putStringSet(key, set.map { it.toString() }.toSet()).apply()

    fun favorites(): MutableSet<Long> = longSet("favorites")
    fun setFavorite(id: Long, fav: Boolean) {
        val s = favorites(); if (fav) s.add(id) else s.remove(id); saveLongSet("favorites", s)
    }

    fun hidden(): MutableSet<Long> = longSet("hidden")
    fun setHidden(id: Long, hide: Boolean) {
        val s = hidden(); if (hide) s.add(id) else s.remove(id); saveLongSet("hidden", s)
    }

    fun recentSearches(): List<String> =
        (prefs.getString("recent_searches", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun addSearch(q: String) {
        val list = (listOf(q.trim()) + recentSearches()).distinct().take(10)
        prefs.edit().putString("recent_searches", list.joinToString("\n")).apply()
    }

    fun clearSearches() = prefs.edit().remove("recent_searches").apply()

    fun customAlbums(): MutableList<CustomAlbum> {
        val raw = prefs.getString("custom_albums", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val out = mutableListOf<CustomAlbum>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ids = mutableSetOf<Long>()
            val idArr = o.optJSONArray("ids") ?: JSONArray()
            for (j in 0 until idArr.length()) ids.add(idArr.optLong(j))
            out.add(CustomAlbum(o.optString("id"), o.optString("name"), ids))
        }
        return out
    }

    fun saveCustomAlbums(albums: List<CustomAlbum>) {
        val arr = JSONArray()
        albums.forEach { a ->
            arr.put(JSONObject().apply {
                put("id", a.id); put("name", a.name)
                put("ids", JSONArray(a.itemIds.toList()))
            })
        }
        prefs.edit().putString("custom_albums", arr.toString()).apply()
    }
}
