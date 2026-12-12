package dev.pixelshade.panel

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.telephony.TelephonyManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.NetworkWifi1Bar
import androidx.compose.material.icons.rounded.NetworkWifi2Bar
import androidx.compose.material.icons.rounded.NetworkWifi3Bar
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SignalCellularAlt1Bar
import androidx.compose.material.icons.rounded.SignalCellularAlt2Bar
import androidx.compose.material.icons.rounded.SignalWifi0Bar
import androidx.compose.material.icons.rounded.SignalWifi4Bar
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.pixelshade.tiles.onBroadcast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class StatusSnapshot(
    val batteryLevel: Int,
    val isCharging: Boolean,
    val wifiLevel: Int?,
    val cellLevel: Int?,
    val ringerMode: Int,
    val isDndOn: Boolean,
    val carrier: String,
)

class SystemStatus(private val context: Context) {
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
    private val wifiManager = context.getSystemService(WifiManager::class.java)
    private val telephonyManager = context.getSystemService(TelephonyManager::class.java)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    private val mutableState = MutableStateFlow(read())
    val state: StateFlow<StatusSnapshot> = mutableState

    init {
        listOf(
            Intent.ACTION_BATTERY_CHANGED,
            WifiManager.RSSI_CHANGED_ACTION,
            WifiManager.NETWORK_STATE_CHANGED_ACTION,
            AudioManager.RINGER_MODE_CHANGED_ACTION,
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED,
        ).forEach { context.onBroadcast(it, ::refresh) }
    }

    fun refresh() {
        mutableState.value = read()
    }

    private fun read(): StatusSnapshot {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryStatus = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return StatusSnapshot(
            batteryLevel = level * 100 / scale.coerceAtLeast(1),
            isCharging = batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING ||
                batteryStatus == BatteryManager.BATTERY_STATUS_FULL,
            wifiLevel = readWifiLevel(),
            cellLevel = readCellLevel(),
            ringerMode = audioManager.ringerMode,
            isDndOn = notificationManager.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL,
            carrier = telephonyManager.networkOperatorName.orEmpty(),
        )
    }

    private fun readWifiLevel(): Int? {
        val capabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
        if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return null
        @Suppress("DEPRECATION")
        val level = wifiManager.calculateSignalLevel(wifiManager.connectionInfo.rssi)
        return level * 4 / wifiManager.maxSignalLevel.coerceAtLeast(1)
    }

    private fun readCellLevel(): Int? {
        if (telephonyManager.simState != TelephonyManager.SIM_STATE_READY) return null
        return runCatching { telephonyManager.signalStrength?.level }.getOrNull()
    }
}

@Composable
fun StatusIcons(status: SystemStatus, modifier: Modifier = Modifier) {
    val snapshot = status.state.collectAsState().value
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (snapshot.ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> StatusIcon(Icons.Rounded.Vibration, "Vibrate")
            AudioManager.RINGER_MODE_SILENT -> StatusIcon(Icons.Rounded.NotificationsOff, "Silent")
        }
        if (snapshot.isDndOn) StatusIcon(Icons.Rounded.DoNotDisturbOn, "Do Not Disturb")
        snapshot.cellLevel?.let { StatusIcon(cellIcon(it), "Mobile signal") }
        snapshot.wifiLevel?.let { StatusIcon(wifiIcon(it), "Wi-Fi signal") }
        BatteryIcon(snapshot.batteryLevel, snapshot.isCharging)
        Text("${snapshot.batteryLevel}%", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun StatusIcon(icon: ImageVector, description: String) {
    Icon(icon, contentDescription = description, modifier = Modifier.size(16.dp))
}

private fun cellIcon(level: Int) = when (level) {
    0, 1 -> Icons.Rounded.SignalCellularAlt1Bar
    2 -> Icons.Rounded.SignalCellularAlt2Bar
    else -> Icons.Rounded.SignalCellularAlt
}

private fun wifiIcon(level: Int) = when (level) {
    0 -> Icons.Rounded.SignalWifi0Bar
    1 -> Icons.Rounded.NetworkWifi1Bar
    2 -> Icons.Rounded.NetworkWifi2Bar
    3 -> Icons.Rounded.NetworkWifi3Bar
    else -> Icons.Rounded.SignalWifi4Bar
}

@Composable
private fun BatteryIcon(level: Int, isCharging: Boolean) {
    val color = LocalContentColor.current
    val background = MaterialTheme.colorScheme.surface
    Box(Modifier.semantics { contentDescription = "Battery $level%" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(24.dp, 12.dp)) {
            val cap = 2.dp.toPx()
            val body = size.width - cap - 1.dp.toPx()
            val corner = CornerRadius(size.height / 3)
            val faded = color.copy(alpha = 0.35f)
            drawRoundRect(faded, size = Size(body, size.height), cornerRadius = corner)
            clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, body, size.height, corner)) }) {
                drawRect(color, size = Size(body * level / 100f, size.height))
            }
            drawRoundRect(
                faded,
                topLeft = Offset(size.width - cap, size.height * 0.3f),
                size = Size(cap, size.height * 0.4f),
                cornerRadius = CornerRadius(cap / 2),
            )
        }
        if (isCharging) Icon(Icons.Rounded.Bolt, contentDescription = null, tint = background, modifier = Modifier.size(10.dp))
    }
}
