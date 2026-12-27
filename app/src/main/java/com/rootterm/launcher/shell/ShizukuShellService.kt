package com.rootterm.launcher.shell

import android.os.Process
import com.rootterm.launcher.IShizukuShellService
import kotlin.system.exitProcess

class ShizukuShellService : IShizukuShellService.Stub() {

    override fun exec(command: String): String {
        return try {
            val (ok, text) = runBounded(ProcessBuilder("/system/bin/sh", "-c", command))
            (if (ok) "OK:" else "ERR:") + text
        } catch (e: Exception) {
            "ERR:Shizuku exec error: ${e.message}\n"
        }
    }

    override fun getUid(): Int = Process.myUid()

    override fun destroy() {
        exitProcess(0)
    }
}
