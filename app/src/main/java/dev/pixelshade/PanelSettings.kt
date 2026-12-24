package dev.pixelshade

import android.content.Context
import android.content.SharedPreferences
import com.materialkolor.PaletteStyle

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

    var accent: Accent
        get() = Accent.entries.firstOrNull { it.name == prefs.getString(KEY_ACCENT, null) } ?: Accent.SYSTEM
        set(value) = prefs.edit().putString(KEY_ACCENT, value.name).apply()

    var accentColor: Int?
        get() = prefs.getString(KEY_ACCENT_COLOR, null)?.toLongOrNull(16)?.toInt()
        set(value) = prefs.edit().putString(KEY_ACCENT_COLOR, value?.toUInt()?.toString(16)).apply()

    var contrast: Contrast
        get() = Contrast.entries.firstOrNull { it.name == prefs.getString(KEY_CONTRAST, null) } ?: Contrast.STANDARD
        set(value) = prefs.edit().putString(KEY_CONTRAST, value.name).apply()

    var style: AccentStyle
        get() = AccentStyle.entries.firstOrNull { it.name == prefs.getString(KEY_STYLE, null) } ?: AccentStyle.TONAL
        set(value) = prefs.edit().putString(KEY_STYLE, value.name).apply()

    private companion object {
        const val KEY_SHOW_BRIGHTNESS = "show_brightness"
        const val KEY_ENABLED = "enabled"
        const val KEY_QUICK_PULL_DOWN = "quick_pull_down"
        const val KEY_BLOCK_LOCK_SCREEN_SHADE = "block_lock_screen_shade"
        const val KEY_ACCENT = "accent"
        const val KEY_ACCENT_COLOR = "accent_color"
        const val KEY_CONTRAST = "contrast"
        const val KEY_STYLE = "style"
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

enum class Accent(val label: String) {
    SYSTEM("Material You"),
    CUSTOM("Custom"),
}

enum class AccentStyle(val label: String, val paletteStyle: PaletteStyle) {
    TONAL("Tonal", PaletteStyle.TonalSpot),
    VIBRANT("Vibrant", PaletteStyle.Vibrant),
    EXPRESSIVE("Expressive", PaletteStyle.Expressive),
    FIDELITY("Fidelity", PaletteStyle.Fidelity),
}

enum class Contrast(val label: String, val level: Double) {
    STANDARD("Standard", 0.0),
    MEDIUM("Medium", 0.5),
    HIGH("High", 1.0),
}
