package com.rootterm.launcher.shell

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

class AndroidBridgeServer(
    private val scope: CoroutineScope,
    private val shizukuManager: ShizukuManager,
    private val onTryLaunchApp: (String) -> String?,
    private val onOpenDrawer: () -> Unit,
    private val onOpenDesktop: (String?) -> Unit,
    private val onStopDesktop: () -> Unit,
    private val onSetupGui: () -> Unit,
    private val onServiceAutostartRequest: suspend (String, String?) -> Pair<Int, String>
) {
    companion object {
        const val PORT = 47392
        val sessionToken: String = UUID.randomUUID().toString().replace("-", "")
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

    private suspend fun handleClient(socket: Socket) {
        socket.use { sock ->
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val rawPacket = reader.readLine() ?: return
                val out = sock.getOutputStream()

                val expectedPrefix = "$sessionToken|"
                if (!rawPacket.startsWith(expectedPrefix)) {
                    out.write("[ERROR] Unauthorized bridge request\n".toByteArray())
                    out.flush()
                    return
                }
                val rawLine = rawPacket.removePrefix(expectedPrefix).trim()
                if (rawLine.isEmpty()) return

                when {
                    rawLine == "__OPEN_APPS__" -> {
                        scope.launch(Dispatchers.Main) { onOpenDrawer() }
                    }
                    rawLine == "__WM_OPEN__" -> {
                        scope.launch(Dispatchers.Main) { onOpenDesktop(null) }
                    }
                    rawLine.startsWith("__WM_OPEN__ ") -> {
                        val cmd = rawLine.removePrefix("__WM_OPEN__ ").trim()
                        scope.launch(Dispatchers.Main) { onOpenDesktop(cmd) }
                    }
                    rawLine == "__WM_STOP__" -> {
                        scope.launch(Dispatchers.Main) { onStopDesktop() }
                    }
                    rawLine == "__SETUP_GUI__" -> {
                        scope.launch(Dispatchers.Main) { onSetupGui() }
                    }
                    rawLine.startsWith("__TRY_APP__ ") -> {
                        val query = rawLine.removePrefix("__TRY_APP__ ").trim()
                        val launchedLabel = onTryLaunchApp(query)
                        if (launchedLabel != null) {
                            out.write("__LAUNCHED__:$launchedLabel\n".toByteArray())
                        } else {
                            out.write("__NOT_FOUND__\n".toByteArray())
                        }
                        out.flush()
                    }
                    rawLine.startsWith("__ROOTTERM_SERVICE__ ") -> {
                        val fields = rawLine.split(Regex("\\s+"))
                        val action = fields.getOrNull(1).orEmpty()
                        val requestedService = fields.getOrNull(2).orEmpty()
                        val service = requestedService.removeSuffix(".service").let {
                            if (it == "sshd") "ssh" else it
                        }
                        val allowedActions = setOf(
                            "start", "stop", "restart", "status", "enable", "disable",
                            "is-active", "is-enabled", "list-units", "list-unit-files", "daemon-reload"
                        )
                        val allowedServices = setOf("apache2", "mariadb", "ssh", "sshd", "cron")
                        if (fields.size !in 2..3 || action !in allowedActions ||
                            (action !in setOf("list-units", "list-unit-files", "daemon-reload") &&
                                service !in allowedServices) ||
                            (fields.size == 3 && service !in allowedServices)
                        ) {
                            out.write("[ERROR] Unsupported Debian service request.\n__ROOTTERM_EXIT_CODE__:2\n".toByteArray())
                            out.flush()
                            return
                        }
                        val suPath = ShellManager.findSuPath()
                        if (suPath == null) {
                            out.write("[ERROR] Root is required for Debian service management.\n__ROOTTERM_EXIT_CODE__:1\n".toByteArray())
                            out.flush()
                            return
                        }
                        if (action in setOf("enable", "disable", "is-enabled", "list-unit-files")) {
                            val (exitCode, message) =
                                onServiceAutostartRequest(action, service.ifEmpty { null })
                            if (message.isNotBlank()) out.write("$message\n".toByteArray())
                            out.write("__ROOTTERM_EXIT_CODE__:$exitCode\n".toByteArray())
                            out.flush()
                            return
                        }
                        val command = buildString {
                            append("chroot /data/local/debian-trixie /usr/local/sbin/rootterm-service ")
                            append("'").append(action).append("'")
                            if (service.isNotEmpty()) append(" '").append(service).append("'")
                        }
                        val proc = ProcessBuilder(suPath, "-c", command)
                            .redirectErrorStream(true)
                            .start()
                        val result = proc.inputStream.bufferedReader().use { it.readText() }
                        val exitCode = proc.waitFor()
                        out.write(result.toByteArray())
                        out.write("\n__ROOTTERM_EXIT_CODE__:$exitCode\n".toByteArray())
                        out.flush()
                    }
                    else -> {
                        val suPath = ShellManager.findSuPath()
                        if (suPath != null) {
                            val proc = ProcessBuilder(suPath, "-c", rawLine)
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
                            val (_, res) = shizukuManager.runAdbCommand(rawLine)
                            if (res.isNotEmpty()) {
                                out.write((res + "\n").toByteArray())
                            }
                            out.flush()
                        } else {
                            out.write("[ERROR] Neither Root nor Shizuku is active.\n".toByteArray())
                            out.flush()
                        }
                    }
                }
            } catch (_: Exception) {
            }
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
