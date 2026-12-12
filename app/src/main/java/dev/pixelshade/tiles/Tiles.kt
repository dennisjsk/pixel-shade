package dev.pixelshade.tiles

import android.app.NotificationManager
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.telephony.TelephonyManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import dev.pixelshade.MainActivity
import dev.pixelshade.TAG
import dev.pixelshade.canWriteSettings
import dev.pixelshade.dndAccessIntent
import dev.pixelshade.hasDndAccess
import dev.pixelshade.writeSettingsIntent
import dev.pixelshade.shizuku.Shell
import dev.pixelshade.shizuku.ShellStatus
import java.util.concurrent.Executors
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private var builtInTiles: List<Tile>? = null
private val appTiles = mutableMapOf<String, AppTile>()

fun allTiles(context: Context): List<Tile> {
    val appContext = context.applicationContext
    val builtIn = builtInTiles ?: defaultTiles(appContext).also { builtInTiles = it }
    val apps = TileLayout(appContext).appPackages().sorted().map { packageName ->
        appTiles.getOrPut(packageName) { AppTile(appContext, packageName) }
    }
    return builtIn + apps
}

private fun defaultTiles(context: Context): List<Tile> = listOf(
    ShellTile(
        context, "internet", "Internet", Icons.Rounded.Wifi, Intent(Settings.ACTION_WIFI_SETTINGS),
        isOn = { context.getSystemService(WifiManager::class.java).isWifiEnabled },
        setOn = { on -> Shell.run("svc wifi ${if (on) "enable" else "disable"}") },
        observe = { refresh ->
            context.onBroadcast(WifiManager.WIFI_STATE_CHANGED_ACTION, refresh)
            context.onBroadcast(WifiManager.NETWORK_STATE_CHANGED_ACTION, refresh)
        },
        hasDetails = true,
        detailsIntent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
        onLabel = { Shell.connectedWifiName() },
    ),
    bluetoothTile(context),
    FlashlightTile(context),
    DndTile(context),
    AutoRotateTile(context),
    ShellTile(
        context, "airplane", "Airplane mode", Icons.Rounded.AirplanemodeActive, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        isOn = { Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0 },
        setOn = { on -> Shell.run("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}") },
        observe = { refresh -> context.observeSetting(Settings.Global.getUriFor(Settings.Global.AIRPLANE_MODE_ON), refresh) },
    ),
    ShellTile(
        context, "data", "Mobile data", Icons.Rounded.SignalCellularAlt, Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
        isOn = { context.getSystemService(TelephonyManager::class.java).isDataEnabled },
        setOn = { on -> Shell.run("svc data ${if (on) "enable" else "disable"}") },
        observe = { refresh -> context.observeSetting(Settings.Global.getUriFor("mobile_data"), refresh) },
        hasDetails = true,
        detailsIntent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
        onLabel = { context.getSystemService(TelephonyManager::class.java).networkOperatorName.ifBlank { null } },
    ),
    ShellTile(
        context, "location", "Location", Icons.Rounded.LocationOn, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        isOn = { context.getSystemService(LocationManager::class.java).isLocationEnabled },
        setOn = { on -> Shell.run("cmd location set-location-enabled $on") },
        observe = { refresh -> context.onBroadcast(LocationManager.MODE_CHANGED_ACTION, refresh) },
    ),
    ShellTile(
        context, "saver", "Battery Saver", Icons.Rounded.BatterySaver, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
        isOn = { context.getSystemService(PowerManager::class.java).isPowerSaveMode },
        setOn = { on -> Shell.run("cmd power set-mode ${if (on) 1 else 0}") },
        observe = { refresh -> context.onBroadcast(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, refresh) },
    ),
    HotspotTile(context),
    ShellTile(
        context, "nfc", "NFC", Icons.Rounded.Nfc, Intent(Settings.ACTION_NFC_SETTINGS),
        isOn = { NfcAdapter.getDefaultAdapter(context)?.isEnabled == true },
        setOn = { on -> Shell.setNfcEnabled(on) },
        observe = { refresh -> context.onBroadcast(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED, refresh) },
    ),
    ShellTile(
        context, "dark", "Dark theme", Icons.Rounded.DarkMode, Intent(Settings.ACTION_DISPLAY_SETTINGS),
        isOn = {
            val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            nightMask == Configuration.UI_MODE_NIGHT_YES
        },
        setOn = { on -> Shell.run("cmd uimode night ${if (on) "yes" else "no"}") },
        observe = {},
    ),
    sensorAccessTile(context, "camera", "Camera access", Icons.Rounded.PhotoCamera, Sensor.Camera),
    sensorAccessTile(context, "mic", "Mic access", Icons.Rounded.Mic, Sensor.Microphone),
    settingTile(context, "aod", "Always On Display", Icons.Rounded.AccessTime, Intent(Settings.ACTION_DISPLAY_SETTINGS), "system", "aod_mode"),
    settingTile(
        context, "extra_dim", "Extra dim", Icons.Rounded.BrightnessLow, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
        "secure", "reduce_bright_colors_activated",
    ),
    settingTile(
        context, "eye_comfort", "Eye comfort shield", Icons.Rounded.Nightlight, Intent(Settings.ACTION_DISPLAY_SETTINGS),
        "system", "blue_light_filter",
    ),
    batteryProtectionTile(context),
    SystemTile(
        context, "screenrecord", "Screen record", Icons.Rounded.RadioButtonChecked,
        "com.samsung.android.app.smartcapture/com.samsung.android.app.screenrecorder.view.RecordScreenTile",
    ),
    SystemTile(
        context, "quickshare", "Quick Share", Icons.Rounded.Share,
        "com.samsung.android.app.sharelive/.presentation.quickpanel.DeviceVisibilityTileService",
    ),
    SoundTile(context),
    CaffeineTile(),
    DeveloperOptionsTile(context),
    WirelessDebuggingTile(context),
)

class ShellTile(
    private val context: Context,
    override val id: String,
    override val label: String,
    override val icon: ImageVector,
    override val settingsIntent: Intent?,
    private val isOn: suspend () -> Boolean,
    private val setOn: suspend (turnOn: Boolean) -> Unit,
    observe: (refresh: () -> Unit) -> Unit,
    override val hasDetails: Boolean = false,
    override val detailsIntent: Intent? = settingsIntent,
    private val onLabel: (suspend () -> String?)? = null,
) : Tile {
    private val scope = MainScope()
    private val mutableState = MutableStateFlow(onOffState(false))
    override val state: StateFlow<TileState> = mutableState

    init {
        observe(::refresh)
        scope.launch { Shell.status.collect { refresh() } }
    }

    override fun toggle() {
        val turnOn = !state.value.isOn
        mutableState.update { onOffState(turnOn) }
        scope.launch {
            setOn(turnOn)
            refresh()
        }
    }

    override fun refresh() {
        scope.launch { mutableState.value = read() }
    }

    private suspend fun read(): TileState {
        val isOn = runCatching { isOn() }
            .onFailure { Log.w(TAG, "$id: cannot read state", it) }
            .getOrDefault(false)
        val label = if (isOn) onLabel?.let { runCatching { it() }.getOrNull() } else null
        val readyState = if (label != null) TileState(isOn = true, secondaryLabel = label) else onOffState(isOn)
        return shizukuState(context, readyState) ?: readyState
    }
}

private fun bluetoothTile(context: Context): ShellTile {
    lateinit var tile: ShellTile
    val devices = BluetoothDevices(context) { tile.refresh() }
    tile = ShellTile(
        context, "bluetooth", "Bluetooth", Icons.Rounded.Bluetooth, Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
        isOn = { Settings.Global.getInt(context.contentResolver, Settings.Global.BLUETOOTH_ON, 0) != 0 },
        setOn = { on -> Shell.run("cmd bluetooth_manager ${if (on) "enable" else "disable"}") },
        observe = { refresh ->
            context.observeSetting(Settings.Global.getUriFor(Settings.Global.BLUETOOTH_ON), refresh)
            context.onBroadcast(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, refresh)
            context.onBroadcast(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED, refresh)
        },
        hasDetails = true,
        onLabel = { devices.connectedNames().joinToString(", ").ifEmpty { null } },
    )
    return tile
}

private fun settingTile(
    context: Context,
    id: String,
    label: String,
    icon: ImageVector,
    settingsIntent: Intent?,
    namespace: String,
    key: String,
) = ShellTile(
    context, id, label, icon, settingsIntent,
    isOn = { Shell.getSetting(namespace, key) == "1" },
    setOn = { on -> Shell.putSetting(namespace, key, if (on) "1" else "0") },
    observe = { refresh -> context.observeSetting(Uri.parse("content://settings/$namespace/$key"), refresh) },
)

private fun sensorAccessTile(context: Context, id: String, label: String, icon: ImageVector, sensor: Sensor) = ShellTile(
    context, id, label, icon, Intent(Settings.ACTION_PRIVACY_SETTINGS),
    isOn = { !Shell.isSensorBlocked(sensor.id) },
    setOn = { allow -> Shell.run("cmd sensor_privacy ${if (allow) "disable" else "enable"} 0 ${sensor.shellName}") },
    observe = {},
)

private enum class Sensor(val id: Int, val shellName: String) {
    Microphone(1, "microphone"),
    Camera(2, "camera"),
}

private fun batteryProtectionTile(context: Context): ShellTile {
    val prefs = context.getSharedPreferences("battery_protection", Context.MODE_PRIVATE)
    return ShellTile(
        context, "battery_protection", "Battery protection", Icons.Rounded.Shield, Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
        isOn = { Shell.getSetting("global", "protect_battery").let { it != null && it != "0" } },
        setOn = { on ->
            if (on) {
                Shell.putSetting("global", "protect_battery", prefs.getString("mode", "1")!!)
            } else {
                Shell.getSetting("global", "protect_battery")?.takeIf { it != "0" }?.let { prefs.edit().putString("mode", it).apply() }
                Shell.putSetting("global", "protect_battery", "0")
            }
        },
        observe = { refresh -> context.observeSetting(Settings.Global.getUriFor("protect_battery"), refresh) },
    )
}

class SystemTile(
    private val context: Context,
    override val id: String,
    override val label: String,
    override val icon: ImageVector,
    private val component: String,
) : Tile {
    override val settingsIntent: Intent? = null
    override val closesPanel = true

    private val scope = MainScope()
    private val mutableState = MutableStateFlow(read())
    override val state: StateFlow<TileState> = mutableState

    init {
        scope.launch { Shell.status.collect { refresh() } }
    }

    override fun toggle() {
        scope.launch { Shell.run("cmd statusbar click-tile $component") }
    }

    override fun refresh() {
        mutableState.value = read()
    }

    private fun read() = shizukuState(context, TileState()) ?: TileState()
}

fun shizukuState(context: Context, readyState: TileState): TileState? = when (Shell.status.value) {
    ShellStatus.Ready -> null
    ShellStatus.NoPermission -> needsPermissionState(readyState.isOn, Intent(context, MainActivity::class.java))
    ShellStatus.NotRunning -> TileState(
        isOn = readyState.isOn,
        secondaryLabel = "Shizuku not running",
        clickIntent = Shell.shizukuAppIntent(context) ?: Intent(context, MainActivity::class.java),
    )
}

class FlashlightTile(context: Context) : Tile {
    override val id = "flashlight"
    override val label = "Flashlight"
    override val icon = Icons.Rounded.FlashlightOn
    override val settingsIntent: Intent? = null

    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val cameraId = cameraManager.cameraIdList.firstOrNull {
        cameraManager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    }
    private val mutableState = MutableStateFlow(onOffState(false))
    override val state: StateFlow<TileState> = mutableState

    init {
        cameraManager.registerTorchCallback(context.mainExecutor, object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, enabled: Boolean) {
                if (id == cameraId) mutableState.value = onOffState(enabled)
            }

            override fun onTorchModeUnavailable(id: String) {
                if (id == cameraId) mutableState.value = TileState(isOn = false, secondaryLabel = "Unavailable")
            }
        })
    }

    override fun toggle() {
        val id = cameraId ?: return
        runCatching { cameraManager.setTorchMode(id, !state.value.isOn) }
    }
}

class AutoRotateTile(private val context: Context) : Tile {
    override val id = "rotate"
    override val label = "Auto-rotate"
    override val icon = Icons.Rounded.ScreenRotation
    override val settingsIntent = Intent(Settings.ACTION_DISPLAY_SETTINGS)

    private val mutableState = MutableStateFlow(read())
    override val state: StateFlow<TileState> = mutableState

    init {
        context.observeSetting(Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), ::refresh)
    }

    override fun toggle() {
        val newValue = if (state.value.isOn) 0 else 1
        Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, newValue)
    }

    override fun refresh() {
        mutableState.value = read()
    }

    private fun read(): TileState {
        val isOn = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        return if (context.canWriteSettings()) onOffState(isOn) else needsPermissionState(isOn, context.writeSettingsIntent())
    }
}

class DndTile(private val context: Context) : Tile {
    override val id = "dnd"
    override val label = "Do Not Disturb"
    override val icon = Icons.Rounded.DoNotDisturbOn
    override val settingsIntent = Intent("android.settings.ZEN_MODE_SETTINGS")
    override val hasDetails = true

    private val notificationManager = context.getSystemService(NotificationManager::class.java)
    private val scope = MainScope()
    private val mutableState = MutableStateFlow(read())
    override val state: StateFlow<TileState> = mutableState

    init {
        context.onBroadcast(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED, ::refresh)
    }

    override fun toggle() {
        if (Shell.status.value == ShellStatus.Ready) {
            scope.launch { Shell.run("cmd notification set_dnd ${if (state.value.isOn) "off" else "priority"}") }
            return
        }
        val filter = if (state.value.isOn) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY
        notificationManager.setInterruptionFilter(filter)
    }

    override fun refresh() {
        mutableState.value = read()
    }

    private fun read(): TileState {
        val isOn = notificationManager.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        return if (context.hasDndAccess()) onOffState(isOn) else needsPermissionState(isOn, dndAccessIntent())
    }
}

fun Context.observeSetting(uri: Uri, onChange: () -> Unit) {
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = onChange()
    }
    Listeners.add(
        start = { contentResolver.registerContentObserver(uri, false, observer) },
        stop = { contentResolver.unregisterContentObserver(observer) },
    )
}

fun Context.onBroadcast(action: String, onReceive: () -> Unit) {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onReceive()
    }
    Listeners.add(
        start = { registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_EXPORTED) },
        stop = { unregisterReceiver(receiver) },
    )
}

object Listeners {
    private val listeners = mutableListOf<Pair<() -> Unit, () -> Unit>>()
    private var isActive = false

    private val executor = Executors.newSingleThreadExecutor()

    fun add(start: () -> Unit, stop: () -> Unit) {
        listeners += start to stop
        if (isActive) executor.execute(start)
    }

    fun start() {
        if (isActive) return
        isActive = true
        val starts = listeners.map { it.first }
        executor.execute { starts.forEach { it() } }
    }

    fun stop() {
        if (!isActive) return
        isActive = false
        val stops = listeners.map { it.second }
        executor.execute { stops.forEach { it() } }
    }
}
