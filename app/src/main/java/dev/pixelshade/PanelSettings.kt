package dev.pixelshade

import android.content.Context
import android.content.SharedPreferences

class PanelSettings(context: Context) {
    private val prefs = context.getSharedPreferences("panel_settings", Context.MODE_PRIVATE)

    var isEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    fun onChange(block: () -> Unit) = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> block() }
        .also(prefs::registerOnSharedPreferenceChangeListener)

    fun stopObserving(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    var showBrightness: Boolean
        get() = prefs.getBoolean(KEY_SHOW_BRIGHTNESS, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_BRIGHTNESS, value).apply()

    var blocksLockScreenShade: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_LOCK_SCREEN_SHADE, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_LOCK_SCREEN_SHADE, value).apply()

    var quickPullDown: QuickPullDown
        get() = QuickPullDown.entries.firstOrNull { it.name == prefs.getString(KEY_QUICK_PULL_DOWN, null) } ?: QuickPullDown.OFF
        set(value) = prefs.edit().putString(KEY_QUICK_PULL_DOWN, value.name).apply()

    private companion object {
        const val KEY_SHOW_BRIGHTNESS = "show_brightness"
        const val KEY_ENABLED = "enabled"
        const val KEY_QUICK_PULL_DOWN = "quick_pull_down"
        const val KEY_BLOCK_LOCK_SCREEN_SHADE = "block_lock_screen_shade"
    }
}

enum class QuickPullDown(val label: String) {
    OFF("Off"),
    LEFT("Left"),
    RIGHT("Right");

    fun matches(x: Float, width: Int) = when (this) {
        OFF -> false
        LEFT -> x < width / 4f
        RIGHT -> x > width * 3 / 4f
    }
}
