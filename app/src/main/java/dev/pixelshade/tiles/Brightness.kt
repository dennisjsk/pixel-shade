package dev.pixelshade.tiles

import android.content.Context
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt
import kotlin.math.sqrt

class Brightness(private val context: Context) {
    private val resolver = context.contentResolver
    private var lastWrittenLevel = -1
    private val mutableValue = MutableStateFlow(fractionOf(readLevel()))
    val value: StateFlow<Float> = mutableValue
    private val mutableIsAuto = MutableStateFlow(readIsAuto())
    val isAuto: StateFlow<Boolean> = mutableIsAuto

    init {
        context.observeSetting(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS)) {
            val level = readLevel()
            if (level != lastWrittenLevel) mutableValue.value = fractionOf(level)
        }
        context.observeSetting(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE)) {
            mutableIsAuto.value = readIsAuto()
        }
    }

    fun setAuto(isAuto: Boolean) {
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, if (isAuto) AUTOMATIC else MANUAL)
        mutableIsAuto.value = isAuto
    }

    fun refresh() {
        lastWrittenLevel = -1
        mutableValue.value = fractionOf(readLevel())
        mutableIsAuto.value = readIsAuto()
    }

    fun set(fraction: Float) {
        val mode = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, MANUAL)
        if (mode != MANUAL) setAuto(false)
        mutableValue.value = fraction
        lastWrittenLevel = levelOf(fraction)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, lastWrittenLevel)
    }

    private fun readIsAuto() = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, MANUAL) == AUTOMATIC

    private fun readLevel() = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, MAX_LEVEL / 2)

    private fun levelOf(fraction: Float) = MIN_LEVEL + ((MAX_LEVEL - MIN_LEVEL) * fraction * fraction).roundToInt()

    private fun fractionOf(level: Int) = sqrt(((level - MIN_LEVEL).toFloat() / (MAX_LEVEL - MIN_LEVEL)).coerceIn(0f, 1f))

    private companion object {
        const val MAX_LEVEL = 255
        val MIN_LEVEL = if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) 0 else 1
        const val MANUAL = Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        const val AUTOMATIC = Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    }
}
