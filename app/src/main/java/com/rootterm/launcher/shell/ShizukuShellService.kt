package com.rootterm.launcher.shell

import android.os.Process
import com.rootterm.launcher.IShizukuShellService
import kotlin.system.exitProcess

class ShizukuShellService : IShizukuShellService.Stub() {

    override fun exec(command: String): String {
        return try {
            val p = ProcessBuilder("/system/bin/sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out
        } catch (e: Exception) {
            "Shizuku exec error: ${e.message}\n"
        }
    }

    override fun getUid(): Int = Process.myUid()

    override fun destroy() {
        exitProcess(0)
    }
}
