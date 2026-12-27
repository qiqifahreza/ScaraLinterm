package com.rootterm.launcher.shell

import java.util.Base64

/** A single line on the bridge carries NUL-delimited argv, including empty arguments. */
internal data class GuiRequest(val name: String, val command: String) {
    companion object {
        fun decode(encoded: String): GuiRequest? {
            if (encoded.length > 65536) return null
            val raw = runCatching { Base64.getDecoder().decode(encoded).toString(Charsets.UTF_8) }.getOrNull()
                ?: return null
            if (!raw.endsWith('\u0000') || '\n' in raw || '\r' in raw) return null
            val args = raw.dropLast(1).split('\u0000')
            val binary = args.first()
            if (!binary.matches(Regex("/usr/bin/[A-Za-z0-9_.+-]+"))) return null
            val name = binary.substringAfterLast('/').removeSuffix("-esr")
            val command = binary + args.drop(1).joinToString("") { " '" + it.replace("'", "'\\''") + "'" }
            return GuiRequest(name, command)
        }
    }
}
