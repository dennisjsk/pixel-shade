package dev.pixelshade.shizuku

import android.os.IBinder
import kotlin.system.exitProcess

class ShellService : IShellService.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(cmd: String): String {
        val process = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        return output
    }

    override fun setNfcEnabled(enabled: Boolean): Boolean {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, "nfc") as IBinder
        val adapter = Class.forName("android.nfc.INfcAdapter\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder)
        val method = adapter.javaClass.methods.first { it.name == if (enabled) "enable" else "disable" }
        val args = method.parameterTypes.map { type ->
            when (type) {
                String::class.java -> SHELL_PACKAGE
                Boolean::class.javaPrimitiveType -> true
                else -> null
            }
        }
        return method.invoke(adapter, *args.toTypedArray()) as Boolean
    }

    private companion object {
        const val SHELL_PACKAGE = "com.android.shell"
    }
}
