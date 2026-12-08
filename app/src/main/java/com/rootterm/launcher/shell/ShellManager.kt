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
        const val SYSTEMD_PID_FILE = "/data/local/debian-trixie-systemd.pid"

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

        fun getSuMasterCmd(): Array<String> {
            val su = findSuPath() ?: "su"
            return arrayOf(su, "-mm")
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

    suspend fun checkRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        val candidates = listOfNotNull("su", findSuPath()).distinct()
        for (bin in candidates) {
            try {
                val p = ProcessBuilder(bin, "-c", "id").start()
                val out = p.inputStream.bufferedReader().readText()
                if (p.waitFor() == 0 && out.contains("uid=0")) {
                    return@withContext true
                }
            } catch (_: Exception) {
            }
        }
        false
    }

    fun prepareShizukuInitScript(context: Context): File {
        val f = File(context.filesDir, "shizuku_env.sh")
        val port = AndroidBridgeServer.PORT
        val bridgeToken = AndroidBridgeServer.sessionToken
        val d = '$'
        val content = """
            export PS1='adb:${d}PWD ${d} '
            adb_bridge() {
                if command -v nc >/dev/null 2>&1; then
                    printf '%s|%s\n' '$bridgeToken' "${d}*" | nc 127.0.0.1 $port
                elif [ -x /system/bin/toybox ]; then
                    printf '%s|%s\n' '$bridgeToken' "${d}*" | /system/bin/toybox nc 127.0.0.1 $port
                else
                    echo "[ERROR] toybox nc not available"
                fi
            }
            for c in pm am cmd dumpsys settings wm input svc logcat getprop setprop; do
                eval "${d}c() { adb_bridge \"${d}c ${d}*\"; }"
            done
            adb() { adb_bridge "${d}*"; }
            apps() { adb_bridge "__OPEN_APPS__"; }
        """.trimIndent()
        f.writeText(content)
        return f
    }

    fun buildPtyArgs(mode: ShellMode, context: Context): Pair<String, Array<String>> {
        val su = findSuPath() ?: "su"
        val rootfs = DebianChrootManager.ROOTFS_DIR
        return when (mode) {
            ShellMode.DEBIAN -> {
                val d = '$'
                val script = """
                    if [ ! -x $rootfs/usr/bin/unshare ] || [ ! -x $rootfs/usr/bin/setpriv ]; then
                        echo "[ERROR] Debian needs util-linux (unshare and setpriv)."
                        exit 1
                    fi
                    exec chroot $rootfs /usr/bin/unshare --mount --fork /bin/sh -c '
                        set -eu
                        PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
                        export PATH
                        for path in /dev /proc /sys /tmp /run; do
                            [ ! -L "${d}path" ] && [ -d "${d}path" ] || {
                                echo "Unsafe or missing Debian mountpoint: ${d}path" >&2
                                exit 1
                            }
                        done
                        mount --make-rprivate / || exit 1
                        mount -t proc -o nosuid,nodev,noexec proc /proc || exit 1
                        mount -t tmpfs -o mode=755,nosuid tmpfs /dev || exit 1
                        mkdir -p /dev/pts /dev/shm || exit 1
                        mknod -m 666 /dev/null c 1 3 || exit 1
                        mknod -m 666 /dev/zero c 1 5 || exit 1
                        mknod -m 666 /dev/random c 1 8 || exit 1
                        mknod -m 666 /dev/urandom c 1 9 || exit 1
                        mknod -m 666 /dev/tty c 5 0 || exit 1
                        mount -t devpts -o newinstance,mode=0620,ptmxmode=0666 devpts /dev/pts || exit 1
                        ln -sf pts/ptmx /dev/ptmx
                        ln -sf /proc/self/fd /dev/fd
                        ln -sf /proc/self/fd/0 /dev/stdin
                        ln -sf /proc/self/fd/1 /dev/stdout
                        ln -sf /proc/self/fd/2 /dev/stderr
                        mount -t tmpfs -o mode=1777,nosuid,nodev,size=32M tmpfs /dev/shm || exit 1
                        mount -t sysfs -o ro,nosuid,nodev,noexec sysfs /sys || exit 1
                        mount --bind /proc/sys /proc/sys || exit 1
                        mount -o remount,bind,ro /proc/sys || exit 1
                        mount -t tmpfs -o mode=1777,nosuid,nodev,size=128M tmpfs /tmp || exit 1
                        exec /usr/bin/setpriv --bounding-set=-sys_boot,-sys_admin \
                            /usr/bin/env -i HOME=/root USER=root TERM=xterm-256color \
                            COLORTERM=truecolor LANG=C.UTF-8 DISPLAY=:1 \
                            PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
                            /usr/local/bin/enter-shell
                    '
                """.trimIndent()
                su to arrayOf("su", "-mm", "-c", script)
            }
            ShellMode.ANDROID_ROOT -> {
                su to arrayOf("su", "-mm")
            }
            ShellMode.SHIZUKU_ADB -> {
                val envScript = prepareShizukuInitScript(context)
                "/system/bin/sh" to arrayOf("/system/bin/sh", "-c", "ENV='${envScript.absolutePath}' exec /system/bin/sh -i")
            }
            ShellMode.ANDROID_USER -> {
                "/system/bin/sh" to arrayOf("/system/bin/sh", "-i")
            }
        }
    }

    suspend fun runRootQuick(command: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val su = findSuPath() ?: "su"
            val p = ProcessBuilder(su, "-mm", "-c", command).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            val err = p.errorStream.bufferedReader().readText().trim()
            val ok = p.waitFor() == 0
            val msg = listOf(out, err).filter { it.isNotEmpty() }.joinToString("\n")
            ok to msg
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
        runPrivilegedCommand("input keyevent 26", shizukuManager).first

    private fun sanitizePackageName(packageName: String): String? {
        val trimmed = packageName.trim()
        return if (trimmed.isNotEmpty() && trimmed.matches(Regex("^[A-Za-z0-9._]+$"))) trimmed else null
    }

    suspend fun forceStopApp(packageName: String, shizukuManager: ShizukuManager): Pair<Boolean, String> {
        val safePkg = sanitizePackageName(packageName) ?: return false to "Invalid package name"
        val (ok, msg) = runPrivilegedCommand("am force-stop $safePkg", shizukuManager)
        return ok to (msg.ifBlank { "Force stopped $safePkg" })
    }

    suspend fun freezeApp(packageName: String, shizukuManager: ShizukuManager): Pair<Boolean, String> {
        val safePkg = sanitizePackageName(packageName) ?: return false to "Invalid package name"
        val (ok, msg) = runPrivilegedCommand("pm disable-user --user 0 $safePkg", shizukuManager)
        return ok to (msg.ifBlank { if (ok) "Frozen $safePkg" else "Failed to freeze $safePkg" })
    }

    suspend fun unfreezeApp(packageName: String, shizukuManager: ShizukuManager): Pair<Boolean, String> {
        val safePkg = sanitizePackageName(packageName) ?: return false to "Invalid package name"
        val (ok, msg) = runPrivilegedCommand("pm enable $safePkg", shizukuManager)
        return ok to (msg.ifBlank { if (ok) "Unfrozen $safePkg" else "Failed to unfreeze $safePkg" })
    }
}
