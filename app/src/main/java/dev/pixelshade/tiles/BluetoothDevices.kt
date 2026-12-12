package dev.pixelshade.tiles

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import dev.pixelshade.hasBluetoothPermission

class BluetoothDevices(private val context: Context, private val onChange: () -> Unit) {
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val proxies = mutableMapOf<Int, BluetoothProfile>()
    private var isConnecting = false

    @SuppressLint("MissingPermission")
    fun connectedNames(): List<String> {
        if (!context.hasBluetoothPermission()) return emptyList()
        connectProxies()
        return proxies.values
            .flatMap { runCatching { it.connectedDevices }.getOrDefault(emptyList()) }
            .distinctBy { it.address }
            .map { it.alias ?: it.name ?: it.address }
    }

    private fun connectProxies() {
        if (isConnecting || adapter == null) return
        isConnecting = true
        PROFILES.forEach { profile ->
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profileId: Int, proxy: BluetoothProfile) {
                    proxies[profileId] = proxy
                    onChange()
                }

                override fun onServiceDisconnected(profileId: Int) {
                    proxies.remove(profileId)
                }
            }, profile)
        }
    }

    private companion object {
        val PROFILES = listOf(
            BluetoothProfile.A2DP,
            BluetoothProfile.HEADSET,
            BluetoothProfile.HEARING_AID,
            BluetoothProfile.LE_AUDIO,
        )
    }
}
