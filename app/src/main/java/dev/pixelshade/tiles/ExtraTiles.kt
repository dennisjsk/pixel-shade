package dev.pixelshade.tiles

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Adb
import androidx.compose.material.icons.rounded.WifiTethering
import dev.pixelshade.dndAccessIntent
import dev.pixelshade.hasDndAccess
import dev.pixelshade.shizuku.Shell
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.ceil

class SoundTile(private val context: Context) : Tile {
    override val id = "sound"
    override val label = "Sound"
    override val icon = Icons.Rounded.VolumeUp
    override val settingsIntent = Intent(Settings.ACTION_SOUND_SETTINGS)

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mutableState = MutableStateFlow(read())
    override val state: StateFlow<TileState> = mutableState

    init {
        context.onBroadcast(AudioManager.RINGER_MODE_CHANGED_ACTION, ::refresh)
    }

    override fun toggle() {
        audioManager.ringerMode = when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
    }

    override fun refresh() {
        mutableState.value = read()
    }

    private fun read(): TileState {
        val (name, icon) = when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate" to Icons.Rounded.Vibration
            AudioManager.RINGER_MODE_SILENT -> "Silent" to Icons.Rounded.VolumeOff
            else -> "Ring" to Icons.Rounded.VolumeUp
        }
        val isOn = audioManager.ringerMode != AudioManager.RINGER_MODE_SILENT
        val clickIntent = if (context.hasDndAccess()) null else dndAccessIntent()
        return TileState(isOn, if (clickIntent == null) name else "Tap to allow", clickIntent, icon)
    }
}

object Caffeine {
    private val durations = listOf(5, 10, 30)
    private val scope = MainScope()
    private var timer: Job? = null
    private val mutableMinutes = MutableStateFlow<Int?>(null)
    private val mutableEndTime = MutableStateFlow<Long?>(null)
    val endTime: StateFlow<Long?> = mutableEndTime
    val isActive: StateFlow<Boolean> = mutableEndTime.map { it != null }.stateIn(scope, SharingStarted.Eagerly, false)

    fun cycle() {
        val next = durations.getOrNull(durations.indexOf(mutableMinutes.value) + 1)
        if (next == null) stop() else start(next)
    }

    fun stop() {
        timer?.cancel()
        mutableMinutes.value = null
        mutableEndTime.value = null
    }

    private fun start(minutes: Int) {
        timer?.cancel()
        mutableMinutes.value = minutes
        mutableEndTime.value = System.currentTimeMillis() + minutes * 60_000L
        timer = scope.launch {
            delay(minutes * 60_000L)
            stop()
        }
    }
}

class CaffeineTile : Tile {
    override val id = "caffeine"
    override val label = "Caffeine"
    override val icon = Icons.Rounded.Coffee
    override val settingsIntent = Intent(Settings.ACTION_DISPLAY_SETTINGS)

    private val scope = MainScope()
    private val mutableState = MutableStateFlow(read())
    override val state: StateFlow<TileState> = mutableState

    init {
        scope.launch {
            Caffeine.endTime.collect {
                while (true) {
                    mutableState.value = read()
                    if (Caffeine.endTime.value == null) break
                    delay(1_000)
                }
            }
        }
    }

    override fun toggle() = Caffeine.cycle()

    private fun read(): TileState {
        val endTime = Caffeine.endTime.value ?: return TileState(false, "Off")
        val minutesLeft = ceil((endTime - System.currentTimeMillis()) / 60_000.0).toInt().coerceAtLeast(1)
        return TileState(true, "$minutesLeft min left")
    }
}

class WirelessDebuggingTile(private val context: Context) : Tile {
    override val id = "wireless_debugging"
    override val label = "Wireless debugging"
    override val icon = Icons.Rounded.Adb
    override val settingsIntent: Intent = Intent(TileService.ACTION_QS_TILE_PREFERENCES)
        .setPackage(SETTINGS_PACKAGE)
        .putExtra(
            Intent.EXTRA_COMPONENT_NAME,
            ComponentName(SETTINGS_PACKAGE, "$SETTINGS_PACKAGE.development.qstile.DevelopmentTiles\$WirelessDebugging"),
        )

    private val mutableState = MutableStateFlow(read())
    override val state: StateFlow<TileState> = mutableState

    init {
        context.observeSetting(Settings.Global.getUriFor(ADB_WIFI_ENABLED), ::refresh)
    }

    override fun toggle() {}

    override fun refresh() {
        mutableState.value = read()
    }

    private fun read(): TileState {
        val isOn = Settings.Global.getInt(context.contentResolver, ADB_WIFI_ENABLED, 0) == 1
        return TileState(isOn, if (isOn) "On" else "Off", settingsIntent)
    }

    private companion object {
        const val SETTINGS_PACKAGE = "com.android.settings"
        const val ADB_WIFI_ENABLED = "adb_wifi_enabled"
    }
}

class HotspotTile(private val context: Context) : Tile {
    override val id = "hotspot"
    override val label = "Hotspot"
    override val icon = Icons.Rounded.WifiTethering
    override val settingsIntent = Intent("android.settings.TETHER_SETTINGS")

    private val scope = MainScope()
    private val mutableState = MutableStateFlow(TileState(false, "Off", settingsIntent))
    override val state: StateFlow<TileState> = mutableState

    init {
        context.onBroadcast(AP_STATE_CHANGED, ::refresh)
        scope.launch { Shell.status.collect { refresh() } }
    }

    override fun toggle() {}

    override fun refresh() {
        scope.launch {
            val isOn = Shell.run("ip -br link").orEmpty().lines()
                .map { it.split(Regex("\\s+")) }
                .any { it.getOrNull(1) == "UP" && AP_INTERFACE.matches(it[0]) }
            mutableState.value = TileState(isOn, if (isOn) "On" else "Off", settingsIntent)
        }
    }

    private companion object {
        const val AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        val AP_INTERFACE = Regex("(ap_br_)?(swlan|softap)\\d")
    }
}

class DeveloperOptionsTile(private val context: Context) : Tile {
    override val id = "developer_options"
    override val label = "Developer options"
    override val icon = Icons.Rounded.DeveloperMode
    override val settingsIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)

    private val mutableState = MutableStateFlow(read())
    override val state: StateFlow<TileState> = mutableState

    init {
        context.observeSetting(Settings.Global.getUriFor(Settings.Global.ADB_ENABLED), ::refresh)
    }

    override fun toggle() {}

    override fun refresh() {
        mutableState.value = read()
    }

    private fun read(): TileState {
        val isOn = Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        return TileState(isOn, if (isOn) "USB debugging on" else "USB debugging off", settingsIntent)
    }
}
