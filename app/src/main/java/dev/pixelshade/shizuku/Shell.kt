package dev.pixelshade.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import dev.pixelshade.TAG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

enum class ShellStatus { NotRunning, NoPermission, Ready }

object Shell {
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    private val mutableStatus = MutableStateFlow(ShellStatus.NotRunning)
    val status: StateFlow<ShellStatus> = mutableStatus

    private var service: IShellService? = null
    private var userServiceArgs: Shizuku.UserServiceArgs? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = IShellService.Stub.asInterface(binder)
            mutableStatus.value = ShellStatus.Ready
            Log.d(TAG, "shell service connected")
        }

        override fun onServiceDisconnected(name: ComponentName) {
            service = null
            mutableStatus.value = ShellStatus.NotRunning
        }
    }

    fun init(context: Context) {
        if (userServiceArgs != null) return
        userServiceArgs = Shizuku.UserServiceArgs(ComponentName(context.packageName, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shell")
            .version(3)
        Shizuku.addBinderReceivedListenerSticky(::onShizukuAvailable)
        Shizuku.addBinderDeadListener {
            service = null
            mutableStatus.value = ShellStatus.NotRunning
        }
        Shizuku.addRequestPermissionResultListener { _, _ -> onShizukuAvailable() }
    }

    fun isShizukuRunning() = Shizuku.pingBinder()

    fun hasPermission() = isShizukuRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    fun requestPermission() {
        if (isShizukuRunning()) Shizuku.requestPermission(0)
    }

    fun shizukuAppIntent(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)

    suspend fun run(cmd: String): String? = withContext(Dispatchers.IO) {
        runCatching { service?.exec(cmd) }
            .onFailure { Log.w(TAG, "shell command failed: $cmd", it) }
            .getOrNull()
    }

    suspend fun getSetting(namespace: String, key: String): String? =
        run("settings get $namespace $key")?.trim()?.takeIf { it != "null" }

    suspend fun putSetting(namespace: String, key: String, value: String) {
        run("settings put $namespace $key $value")
    }

    suspend fun connectedWifiName(): String? {
        val status = run("cmd wifi status") ?: return null
        return Regex("connected to \"(.*?)\"").find(status)?.groupValues?.get(1)
    }

    suspend fun isSensorBlocked(sensor: Int): Boolean {
        val dump = run("dumpsys sensor_privacy") ?: return false
        val sensorBlock = dump.substringAfter("sensor=$sensor\n", missingDelimiterValue = "")
        return Regex("state_type=(\\d+)").find(sensorBlock)?.groupValues?.get(1) == "1"
    }

    suspend fun setNfcEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching { service?.setNfcEnabled(enabled) == true }
            .onFailure { Log.w(TAG, "nfc toggle failed", it) }
            .getOrDefault(false)
    }

    private fun onShizukuAvailable() {
        if (!hasPermission()) {
            mutableStatus.value = ShellStatus.NoPermission
            return
        }
        if (service == null) Shizuku.bindUserService(userServiceArgs!!, connection)
    }
}
