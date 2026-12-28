package com.rootterm.launcher.shell

import java.time.ZoneId

data class InstallProfile(
    val account: String = "user",
    val hostname: String = "rootterm",
    val zone: String = ZoneId.systemDefault().id.takeIf { it in zones } ?: "UTC",
    val keyboard: String = "us",
    val shareStorage: Boolean = false
) {
    companion object {
        val layouts = linkedMapOf("us" to "US • QWERTY", "gb" to "UK • QWERTY", "de" to "DE • QWERTZ", "fr" to "FR • AZERTY", "es" to "ES • QWERTY", "jp" to "JP • JIS")
        val zones = (ZoneId.getAvailableZoneIds().filter { '/' in it && it.matches(Regex("[A-Za-z0-9_+/-]+")) } + "UTC").sorted()
    }

    fun problem(password: String): String? = when {
        !account.matches(Regex("[a-z][a-z0-9_-]{0,30}")) -> "Use lowercase letters, numbers, _ or -. Start with a letter."
        account in setOf("root","daemon","bin","sys","nobody","www-data","sudo","mail","systemd-network","messagebus","games","backup","sync","lp","news","uucp","proxy","list","irc","_apt","systemd-timesync") -> "Choose a non-system username."
        !hostname.matches(Regex("[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")) -> "Check hostname. Use letters, digits or internal hyphens."
        zone !in zones || keyboard !in layouts -> "Choose a valid time zone and keyboard."
        password.isNotEmpty() && (password.length !in 8..128 || password.isBlank() || password.any { it.isISOControl() || it == ':' }) -> "Use 8–128 characters without colons or control characters."
        else -> null
    }

    fun arguments(): String {
        require(problem("") == null)
        return listOf(account, hostname, zone, keyboard, if (shareStorage) "on" else "off").joinToString(" ") { "'$it'" }
    }
}
