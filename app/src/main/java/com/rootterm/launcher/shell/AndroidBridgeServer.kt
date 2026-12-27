package com.rootterm.launcher.shell

import com.rootterm.launcher.data.ServiceAutostartDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

class AndroidBridgeServer(
    private val scope: CoroutineScope,
    private val shizukuManager: ShizukuManager,
    private val serviceDb: ServiceAutostartDatabase,
    private val onTryLaunchApp: (String) -> String?,
    private val onOpenDrawer: () -> Unit,
    private val onMonitor: (String) -> Unit,
    private val onGuiArgs: (String, String) -> Unit,
    private val onOpenDesktop: (String?) -> Unit,
    private val onSetupGui: () -> Unit,
    private val onServicesChanged: () -> Unit,
    private val onRefreshEnvironment: () -> String,
    private val onLockOrSleep: () -> Boolean,
    private val onHostReboot: (String?) -> Pair<Boolean, String>,
    private val onHostShutdown: () -> Pair<Boolean, String>
) {
    companion object {
        const val PORT = 47392
        private val ALLOWED_ANDROID_CMDS = setOf(
            "pm", "am", "cmd", "dumpsys", "settings", "getprop", "wm", "input", "logcat"
        )
    }

    val sessionToken: String = ByteArray(16).let { bytes ->
        SecureRandom().nextBytes(bytes)
        bytes.joinToString("") { "%02x".format(it) }
    }

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    fun start() {
        if (acceptJob?.isActive == true) return
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val server = ServerSocket(PORT, 16, InetAddress.getByName("127.0.0.1")).apply {
                    reuseAddress = true
                }
                serverSocket = server
                while (isActive) {
                    val client = try {
                        server.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) { handleClient(client) }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val rawLine = reader.readLine()?.trim() ?: return
                val out = sock.getOutputStream()

                val sep = rawLine.indexOf('|')
                if (sep == -1) {
                    out.write("[ERROR] Missing bridge session token\n".toByteArray())
                    out.flush()
                    return
                }
                val token = rawLine.substring(0, sep)
                val payload = rawLine.substring(sep + 1).trim()
                if (token != sessionToken) {
                    out.write("[ERROR] Invalid bridge session token\n".toByteArray())
                    out.flush()
                    return
                }

                when {
                    payload == "__OPEN_APPS__" -> {
                        scope.launch(Dispatchers.Main) { onOpenDrawer() }
                    }
                    payload.startsWith("__MONITOR__ ") -> {
                        val name = payload.substringAfter(' ')
                        if (name in setOf("top", "btop", "htop")) scope.launch(Dispatchers.Main) { onMonitor(name) }
                    }
                    payload.startsWith("__GUI_ARGV__ ") -> {
                        val request = GuiRequest.decode(payload.substringAfter(' ')) ?: return
                        scope.launch(Dispatchers.Main) { onGuiArgs(request.name, request.command) }
                    }
                    payload == "__WM_OPEN__" -> {
                        scope.launch(Dispatchers.Main) { onOpenDesktop(null) }
                    }
                    payload.startsWith("__WM_OPEN__ ") -> {
                        val cmd = payload.removePrefix("__WM_OPEN__ ").trim()
                        scope.launch(Dispatchers.Main) { onOpenDesktop(cmd) }
                    }
                    payload == "__SETUP_GUI__" -> {
                        scope.launch(Dispatchers.Main) { onSetupGui() }
                    }
                    payload == "__REFRESH_ENV__" -> {
                        val msg = onRefreshEnvironment()
                        out.write("$msg\n".toByteArray())
                        out.flush()
                    }
                    payload == "__POWER_LOCK__" || payload == "__POWER_SLEEP__" -> {
                        val ok = onLockOrSleep()
                        out.write((if (ok) "[OK] Screen locked/suspended.\n" else "[ERROR] Requires Root or Shizuku.\n").toByteArray())
                        out.flush()
                    }
                    payload == "__POWER_REBOOT__" || payload.startsWith("__POWER_REBOOT__ ") -> {
                        val target = payload.removePrefix("__POWER_REBOOT__").trim().ifEmpty { null }
                        val (ok, msg) = onHostReboot(target)
                        if (!ok) {
                            out.write("[ERROR] $msg\n".toByteArray())
                            out.flush()
                        }
                    }
                    payload == "__POWER_SHUTDOWN__" -> {
                        val (ok, msg) = onHostShutdown()
                        if (!ok) {
                            out.write("[ERROR] $msg\n".toByteArray())
                            out.flush()
                        }
                    }
                    payload.startsWith("__TRY_APP__ ") -> {
                        val query = rawLine.substring(sep + 1).removePrefix("__TRY_APP__ ").trim()
                        val launchedLabel = onTryLaunchApp(query)
                        if (launchedLabel != null) {
                            out.write("__LAUNCHED__:$launchedLabel\n".toByteArray())
                        } else {
                            out.write("__NOT_FOUND__\n".toByteArray())
                        }
                        out.flush()
                    }
                    payload.startsWith("__SVC_ENABLE__ ") -> {
                        val svc = payload.removePrefix("__SVC_ENABLE__ ").trim()
                        if (serviceDb.setServiceEnabled(svc, true)) {
                            onServicesChanged()
                            out.write("Enabled $svc for launcher initialization.\n".toByteArray())
                        } else {
                            out.write("[ERROR] Unsupported service '$svc'. Allowed: ${ServiceAutostartDatabase.ALLOWED_SERVICES.joinToString(", ")}\n".toByteArray())
                        }
                        out.flush()
                    }
                    payload.startsWith("__SVC_DISABLE__ ") -> {
                        val svc = payload.removePrefix("__SVC_DISABLE__ ").trim()
                        if (serviceDb.setServiceEnabled(svc, false)) {
                            onServicesChanged()
                            out.write("Disabled $svc.\n".toByteArray())
                        } else {
                            out.write("[ERROR] Unsupported service '$svc'.\n".toByteArray())
                        }
                        out.flush()
                    }
                    payload.startsWith("__SVC_IS_ENABLED__ ") -> {
                        val svc = payload.removePrefix("__SVC_IS_ENABLED__ ").trim()
                        if (!serviceDb.isAllowed(svc)) {
                            out.write("unknown\n".toByteArray())
                        } else {
                            out.write((if (serviceDb.isServiceEnabled(svc)) "enabled\n" else "disabled\n").toByteArray())
                        }
                        out.flush()
                    }
                    else -> {
                        handleValidatedAndroidCommand(payload, out)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun handleValidatedAndroidCommand(cmdLine: String, out: java.io.OutputStream) {
        val tokens = cmdLine.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val baseCmd = tokens.firstOrNull()?.lowercase() ?: return

        if (baseCmd !in ALLOWED_ANDROID_CMDS) {
            out.write("[ERROR] Bridge command '$baseCmd' is not in allowlist.\n".toByteArray())
            out.flush()
            return
        }

        if (cmdLine.any { it in charArrayOf(';', '&', '|', '`', '$', '>', '<', '\n', '\r') }) {
            out.write("[ERROR] Shell metacharacters are not permitted over the bridge.\n".toByteArray())
            out.flush()
            return
        }

        val suPath = ShellManager.findSuPath()
        if (suPath != null) {
            val proc = ProcessBuilder(suPath, "-c", cmdLine)
                .redirectErrorStream(true)
                .start()
            val buf = ByteArray(4096)
            val procOut = proc.inputStream
            var n: Int
            while (procOut.read(buf).also { n = it } != -1) {
                out.write(buf, 0, n)
                out.flush()
            }
            proc.waitFor()
        } else if (shizukuManager.isConnected()) {
            val (_, res) = runBlocking { shizukuManager.runAdbCommand(cmdLine) }
            if (res.isNotEmpty()) {
                out.write((res + "\n").toByteArray())
            }
            out.flush()
        } else {
            out.write("[ERROR] Root or Shizuku access is required.\n".toByteArray())
            out.flush()
        }
    }

    fun stop() {
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
    }
}
