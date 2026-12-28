package com.rootterm.launcher.shell

import org.junit.Assert.*
import org.junit.Test

class InstallProfileTest {
    @Test fun defaultsArePrivate() {
        val profile = InstallProfile(zone = "Asia/Jakarta")
        assertNull(profile.problem(""))
        assertEquals("'user' 'rootterm' 'Asia/Jakarta' 'us' 'off'", profile.arguments())
    }

    @Test fun invalidProfilesNeverReachShell() {
        listOf(InstallProfile(account = "root"), InstallProfile(hostname = "ab;cd"),
            InstallProfile(zone = "../../etc"), InstallProfile(keyboard = "us'")).forEach {
            assertThrows(IllegalArgumentException::class.java) { it.arguments() }
        }
    }

    @Test fun rejectsExtraPasswordRecords() {
        assertNotNull(InstallProfile().problem("password\nroot:secret"))
        assertNotNull(InstallProfile().problem("short"))
        assertNull(InstallProfile().problem("example 'quotes'"))
    }
}
