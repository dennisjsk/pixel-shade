package dev.pixelshade

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

object Backup {
    private val files = listOf("tile_layout", "panel_settings", "battery_protection")

    fun write(context: Context, uri: Uri) {
        val json = JSONObject()
        files.forEach { name ->
            val values = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                values.put(key, if (value is Set<*>) JSONArray(value.toList()) else value)
            }
            json.put(name, values)
        }
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toString(2).toByteArray()) }
    }

    fun read(context: Context, uri: Uri) {
        val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
        val json = JSONObject(text)
        require(files.any(json::has)) { "Not a PixelShade backup" }
        files.filter(json::has).forEach { name ->
            val values = json.getJSONObject(name)
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            values.keys().forEach { key ->
                when (val value = values.get(key)) {
                    is JSONArray -> editor.putStringSet(key, (0 until value.length()).map(value::getString).toSet())
                    is Boolean -> editor.putBoolean(key, value)
                    else -> editor.putString(key, value.toString())
                }
            }
            editor.commit()
        }
    }
}
