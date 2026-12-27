package com.rootterm.launcher.shell

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class ShellMode {
    DEBIAN,
    ANDROID_ROOT,
    SHIZUKU_ADB,
    ANDROID_USER
}

class ShellManager {

    companion object {
        fun findSuPath(): String? {
            val candidates = listOf(
                "/system/bin/su",
                "/system/xbin/su",
                "/sbin/su",
                "/debug_ramdisk/su",
                "/data/adb/ksu/bin/su",
                "/data/adb/ap/bin/su",
                "/vendor/bin/su"
            )
            return candidates.firstOrNull { File(it).exists() }
        }
    }

    suspend fun detectHostOsName(): String = withContext(Dispatchers.IO) {
        val miOs = getProp("ro.mi.os.version.name")
        val miuiVer = getProp("ro.miui.ui.version.name")
        val inc = getProp("ro.build.version.incremental")
        when {
            miOs.isNotBlank() -> {
                val ver = miOs.removePrefix("OS").trim()
                if (ver.isNotEmpty()) "HyperOS $ver" else "HyperOS"
            }
            inc.startsWith("OS") -> {
                val ver = inc.substringBefore('.', inc).removePrefix("OS").trim()
                if (ver.isNotEmpty()) "HyperOS $ver" else "HyperOS"
            }
            miuiVer.isNotBlank() -> "MIUI $miuiVer"
            else -> "Android ${Build.VERSION.RELEASE}"
        }
    }

    private fun getProp(key: String): String {
        return try {
            val p = ProcessBuilder("/system/bin/getprop", key).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            p.waitFor()
            out
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun detectDebianUserAndShell(): Pair<String, String> = withContext(Dispatchers.IO) {
        val rootfs = DebianChrootManager.ROOTFS_DIR
        val d = '$'
        val script = """
            TARGET_U="root"
            if [ -f "$rootfs/etc/rootterm_default_user" ]; then
                CAND=${d}(cat "$rootfs/etc/rootterm_default_user" 2>/dev/null | tr -d '\r\n')
                [ -n "${d}CAND" ] && TARGET_U="${d}CAND"
            fi
            SHELL_PATH=${d}(awk -F: -v u="${d}TARGET_U" '${d}1==u{print ${d}7}' "$rootfs/etc/passwd" 2>/dev/null)
            [ -z "${d}SHELL_PATH" ] && SHELL_PATH="/bin/bash"
            SHELL_NAME=${d}(basename "${d}SHELL_PATH")
            VER_LINE=${d}(chroot $rootfs /usr/bin/env PATH=/usr/local/bin:/usr/bin:/bin "${d}SHELL_PATH" --version 2>/dev/null | head -n 1)
            VER=${d}(printf '%s' "${d}VER_LINE" | grep -oE '[0-9]+\.[0-9]+(\.[0-9]+)?' | head -n 1)
            if [ -n "${d}VER" ]; then
                echo "${d}TARGET_U|${d}SHELL_NAME ${d}VER"
            else
                echo "${d}TARGET_U|${d}SHELL_NAME"
            fi
        """.trimIndent()
        val (_, out) = runRootQuick(script)
        val line = out.lines().lastOrNull()?.trim().orEmpty()
        val parts = line.split("|", limit = 2)
        if (parts.size == 2) {
            parts[0].ifEmpty { "root" } to parts[1].ifEmpty { "bash" }
        } else {
            "root" to "bash"
        }
    }

    suspend fun detectDebianKernelInfo(): String = withContext(Dispatchers.IO) {
        val rootfs = DebianChrootManager.ROOTFS_DIR
        val d = '$'
        val script = """
            VMLINUZ=${d}(ls -1 $rootfs/boot/vmlinuz* $rootfs/boot/Image* 2>/dev/null | head -n 1)
            if [ -n "${d}VMLINUZ" ]; then
                basename "${d}VMLINUZ"
            else
                MODVER=${d}(ls -1 $rootfs/lib/modules 2>/dev/null | head -n 1)
                if [ -n "${d}MODVER" ]; then
                    echo "linux-${d}MODVER"
                else
                    echo ""
                fi
            fi
        """.trimIndent()
        val (_, out) = runRootQuick(script)
        val found = out.lines().lastOrNull()?.trim().orEmpty()
        found.ifEmpty { "not installed" }
    }

    suspend fun detectForegroundCommandForPid(shellPid: Int): String? = withContext(Dispatchers.IO) {
        if (shellPid <= 0) return@withContext null
        val ignoreBins = setOf("sh", "mksh", "su", "ksud", "bash", "zsh", "ash", "enter-shell", "ps")
        try {
            val su = findSuPath()
            val cmd = "ps -eo pid,ppid,comm 2>/dev/null"
            val proc = if (su != null) ProcessBuilder(su, "-c", cmd).start() else ProcessBuilder("/system/bin/sh", "-c", cmd).start()
            val lines = proc.inputStream.bufferedReader().readLines()
            proc.waitFor()

            val children = HashMap<Int, MutableList<Pair<Int, String>>>()
            for (line in lines.drop(1)) {
                val parts = line.trim().split(Regex("\\s+"), limit = 3)
                if (parts.size == 3) {
                    val pid = parts[0].toIntOrNull() ?: continue
                    val ppid = parts[1].toIntOrNull() ?: continue
                    val comm = parts[2].trim().substringAfterLast('/')
                    children.getOrPut(ppid) { mutableListOf() }.add(pid to comm)
                }
            }

            val queue = ArrayDeque<Int>()
            queue.add(shellPid)
            var activeCmd: String? = null
            var steps = 0
            while (queue.isNotEmpty() && steps < 40) {
                steps++
                val cur = queue.removeFirst()
                for ((cpid, comm) in children[cur].orEmpty()) {
                    if (comm !in ignoreBins && comm.isNotBlank()) {
                        activeCmd = comm
                    }
                    queue.add(cpid)
                }
            }
            activeCmd
        } catch (_: Exception) {
            null
        }
    }

    suspend fun checkRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        val candidates = listOfNotNull("su", findSuPath()).distinct()
        for (bin in candidates) {
            try {
                val (ok, out) = runBounded(ProcessBuilder(bin, "-c", "id"))
                if (ok && out.contains("uid=0")) {
                    return@withContext true
                }
            } catch (_: Exception) {
            }
        }
        false
    }

    fun prepareShizukuInitScript(context: Context, bridgeToken: String): File {
        val f = File(context.filesDir, "shizuku_env.sh")
        val port = AndroidBridgeServer.PORT
        val d = '$'
        val content = """
            export PS1='adb:${d}PWD ${d} '
            adb_bridge() {
                if command -v nc >/dev/null 2>&1; then
                    printf '%s|%s\n' "$bridgeToken" "${d}*" | nc 127.0.0.1 $port
                elif [ -x /system/bin/toybox ]; then
                    printf '%s|%s\n' "$bridgeToken" "${d}*" | /system/bin/toybox nc 127.0.0.1 $port
                else
                    echo "[ERROR] toybox nc not available"
                fi
            }
            pm() { adb_bridge "pm ${d}*"; }
            am() { adb_bridge "am ${d}*"; }
            cmd() { adb_bridge "cmd ${d}*"; }
            dumpsys() { adb_bridge "dumpsys ${d}*"; }
            settings() { adb_bridge "settings ${d}*"; }
            getprop() { adb_bridge "getprop ${d}*"; }
            wm() { adb_bridge "wm ${d}*"; }
            input() { adb_bridge "input ${d}*"; }
            logcat() { adb_bridge "logcat ${d}*"; }
            apps() { adb_bridge "__OPEN_APPS__"; }
        """.trimIndent()
        f.writeText(content)
        return f
    }

    fun buildPtyArgs(mode: ShellMode, context: Context, bridgeToken: String, command: String? = null, monitor: String? = null): Pair<String, Array<String>> {
        val su = findSuPath() ?: "su"
        if (monitor != null) {
            require(monitor in setOf("top", "btop", "htop"))
            // Host PID namespace only for this PTY. Android AID_READPROC, no root or saved capabilities.
            val cmd = "exec chroot ${DebianChrootManager.ROOTFS_DIR} /usr/bin/setpriv " +
                "--reuid=65534 --regid=65534 --groups=3009 --no-new-privs " +
                "/usr/bin/env -i HOME=/nonexistent PATH=/usr/bin:/bin LANG=C.UTF-8 TERM=xterm-256color /usr/bin/$monitor"
            return su to arrayOf("su", "-mm", "-c", cmd)
        }
        return when (mode) {
            ShellMode.DEBIAN -> {
                val argument = command?.let { " '" + it.replace("'", "'\\''") + "'" }.orEmpty()
                val chrootCmd = "${DebianChrootManager.ENTER} /usr/bin/env -i HOME=/root USER=root TERM=xterm-256color COLORTERM=truecolor LANG=C.UTF-8 PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /usr/local/bin/enter-shell$argument"
                su to arrayOf("su", "-mm", "-c", chrootCmd)
            }
            ShellMode.ANDROID_ROOT -> {
                su to arrayOf("su", "-mm")
            }
            ShellMode.SHIZUKU_ADB -> {
                val envScript = prepareShizukuInitScript(context, bridgeToken)
                "/system/bin/sh" to arrayOf("/system/bin/sh", "-c", "ENV='${envScript.absolutePath}' exec /system/bin/sh -i")
            }
            ShellMode.ANDROID_USER -> {
                val f = File(context.filesDir, "user_sh_env.sh")
                val d = '$'
                val escSeq = "\\033]0;__RT_IDLE__\\007"
                f.writeText("export PS1='${d}(printf \"$escSeq\"):${d}PWD ${d} '\n")
                "/system/bin/sh" to arrayOf("/system/bin/sh", "-c", "ENV='${f.absolutePath}' exec /system/bin/sh -i")
            }
        }
    }

    suspend fun runRootQuick(command: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val su = findSuPath() ?: "su"
            runBounded(ProcessBuilder(su, "-mm", "-c", command))
        } catch (e: Exception) {
            false to (e.message ?: "Root command error")
        }
    }

    suspend fun runPrivilegedCommand(
        command: String,
        shizukuManager: ShizukuManager
    ): Pair<Boolean, String> {
        if (checkRootAvailable()) {
            return runRootQuick(command)
        }
        if (shizukuManager.isConnected()) {
            return shizukuManager.runAdbCommand(command)
        }
        return false to "Requires Root or active Shizuku service"
    }

    suspend fun lockScreen(shizukuManager: ShizukuManager): Boolean =
        runPrivilegedCommand("input keyevent 223 || input keyevent 26", shizukuManager).first

    suspend fun sleepScreen(shizukuManager: ShizukuManager): Boolean =
        runPrivilegedCommand("input keyevent 223", shizukuManager).first

    suspend fun rebootHost(mode: String? = null): Pair<Boolean, String> {
        if (!checkRootAvailable()) return false to "Host reboot requires root access."
        val safeMode = mode?.trim()?.lowercase().orEmpty()
        if (safeMode.isNotEmpty() && safeMode !in setOf("recovery", "bootloader", "fastboot")) {
            return false to "Unsupported reboot target '$safeMode'."
        }
        val cmd = if (safeMode.isEmpty()) "svc power reboot || /system/bin/reboot" else "svc power reboot $safeMode || /system/bin/reboot $safeMode"
        return runRootQuick(cmd)
    }

    suspend fun shutdownHost(): Pair<Boolean, String> {
        if (!checkRootAvailable()) return false to "Host shutdown requires root access."
        return runRootQuick("svc power shutdown || /system/bin/reboot -p")
    }

    suspend fun forceStopApp(packageName: String, shizukuManager: ShizukuManager): Pair<Boolean, String> {
        val (ok, msg) = runPrivilegedCommand("am force-stop $packageName", shizukuManager)
        return ok to stopMessage(ok, msg, packageName)
    }

    suspend fun freezeApp(packageName: String, shizukuManager: ShizukuManager): Pair<Boolean, String> {
        val (ok, msg) = runPrivilegedCommand("pm disable-user --user ${android.os.Process.myUid() / 100_000} $packageName", shizukuManager)
        return ok to (msg.ifBlank { if (ok) "Frozen $packageName" else "Failed to freeze $packageName" })
    }

    suspend fun unfreezeApp(packageName: String, shizukuManager: ShizukuManager): Pair<Boolean, String> {
        val (ok, msg) = runPrivilegedCommand("pm enable --user ${android.os.Process.myUid() / 100_000} $packageName", shizukuManager)
        return ok to (msg.ifBlank { if (ok) "Unfrozen $packageName" else "Failed to unfreeze $packageName" })
    }
}
