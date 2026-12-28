package com.rootterm.launcher.shell

import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

internal fun runBounded(builder: ProcessBuilder, timeoutMs: Long = 30_000,
                        limit: Int = 65536, inputLine: String? = null): Pair<Boolean, String> {
    val process = builder.redirectErrorStream(true).start()
    val output = StringBuffer()
    try {
        process.outputStream.use { pipe ->
            if (inputLine != null) pipe.write((inputLine + "\n").toByteArray())
        }
        val reader = thread(isDaemon = true, name = "RootTerm-output") {
            runCatching {
                process.inputStream.bufferedReader().use { input ->
                    val buf = CharArray(4096)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.append(buf, 0, minOf(n, limit - output.length))
                    }
                }
            }
        }
        if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) return false to "Command timed out"
        reader.join(1000)
        if (reader.isAlive) return false to "Output stream did not close"
        return (process.exitValue() == 0) to output.toString().trim()
    } finally {
        if (process.isAlive) process.destroyForcibly()
        process.inputStream.close()
    }
}

internal fun nextDisplay(used: Set<Int>, busy: (Int) -> Boolean): Int? =
    (1..10).firstOrNull { it !in used && !busy(it) }

internal fun stopMessage(ok: Boolean, msg: String, pkg: String) = msg.ifBlank {
    if (ok) "Force stopped $pkg" else "Failed to stop $pkg"
}

internal fun installGuard(path: String) =
    """[ ! -e "$path" ] && [ ! -L "$path" ] || exit 1"""

internal fun listenCheck(hex: String) =
    """awk 'toupper($2) ~ /:$hex$/ && $4 == "0A" {found=1} END {exit !found}' /proc/net/tcp /proc/net/tcp6"""

internal fun keySymbols(text: String) = text.codePoints().map {
    when (it) {
        10 -> 0xFF0D
        9 -> 0xFF09
        in 32..126, in 160..255 -> it
        else -> 0x01000000 or it
    }
}.toArray()

internal fun serviceStates(output: String): Map<String, Boolean> =
    output.trim().split(Regex("\\n\\s*\\n")).mapNotNull { block ->
        val fields = block.lines().associate { it.substringBefore('=') to it.substringAfter('=') }
        val id = fields["Id"]?.removeSuffix(".service") ?: return@mapNotNull null
        val state = fields["ActiveState"] ?: return@mapNotNull null
        id to (state == "active")
    }.toMap()

internal fun autostartFailure(enabled: Set<String>, states: Map<String, Boolean>): String? {
    val missing = enabled.filter { states[it] != true }
    return if (missing.isEmpty()) null else "Not active after startup: ${missing.joinToString()}"
}
