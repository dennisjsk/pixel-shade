package dev.pixelshade.tiles

import android.content.Context

class TileLayout(context: Context) {
    private val prefs = context.getSharedPreferences("tile_layout", Context.MODE_PRIVATE)

    fun visible(all: List<Tile>): List<Tile> {
        val ids = all.map { it.id }
        val saved = prefs.getString(KEY_VISIBLE, null)?.split(',')?.filter { it in ids } ?: return all
        val hidden = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty()
        val newIds = ids.filter { it !in saved && it !in hidden }
        return (saved + newIds).map { id -> all.first { it.id == id } }
    }

    fun hidden(all: List<Tile>): List<Tile> {
        val visibleIds = visible(all).map { it.id }.toSet()
        return all.filter { it.id !in visibleIds }
    }

    fun save(visible: List<Tile>, hidden: List<Tile>) {
        prefs.edit()
            .putString(KEY_VISIBLE, visible.joinToString(",") { it.id })
            .putStringSet(KEY_HIDDEN, hidden.map { it.id }.toSet())
            .apply()
    }

    fun smallTileIds(): Set<String> = prefs.getStringSet(KEY_SMALL, emptySet()).orEmpty()

    fun setSmall(tile: Tile, isSmall: Boolean) {
        val ids = if (isSmall) smallTileIds() + tile.id else smallTileIds() - tile.id
        prefs.edit().putStringSet(KEY_SMALL, ids).apply()
    }

    fun appPackages(): Set<String> = prefs.getStringSet(KEY_APPS, emptySet()).orEmpty()

    fun addApp(packageName: String) {
        prefs.edit().putStringSet(KEY_APPS, appPackages() + packageName).apply()
    }

    fun removeApp(packageName: String) {
        prefs.edit().putStringSet(KEY_APPS, appPackages() - packageName).apply()
    }

    private companion object {
        const val KEY_VISIBLE = "visible"
        const val KEY_HIDDEN = "hidden"
        const val KEY_APPS = "apps"
        const val KEY_SMALL = "small"
    }
}
