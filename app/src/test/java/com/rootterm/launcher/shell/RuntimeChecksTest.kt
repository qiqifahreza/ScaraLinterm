package com.rootterm.launcher.shell

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class RuntimeChecksTest {
    private fun shell(cmd: String) = ProcessBuilder("sh", "-c", cmd)

    @Test fun readsActualUnitStatesWithoutAssumingFieldOrder() {
        val result = serviceStates("ActiveState=active\nId=cron.service\n\nId=ssh.service\nActiveState=inactive")
        assertEquals(mapOf("cron" to true, "ssh" to false), result)
        assertTrue(serviceStates("Failed to connect to bus").isEmpty())
    }

    @Test fun autostartChecksOnlyEnabledUnitsAndReportsMissingState() {
        val states = mapOf("cron" to true, "ssh" to false)
        assertNull(autostartFailure(setOf("cron"), states))
        assertNull(autostartFailure(emptySet(), emptyMap()))
        assertEquals("Not active after startup: ssh, mariadb",
            autostartFailure(setOf("cron", "ssh", "mariadb"), states))
    }

    @Test fun existingRootIsNeverReplaced() {
        val root = Files.createTempDirectory("old-debian")
        try {
            assertFalse(runBounded(shell(installGuard(root.toString()))).first)
            assertTrue(runBounded(shell(installGuard("$root/fresh"))).first)
            val link = Files.createSymbolicLink(root.resolve("link"), root.resolve("missing"))
            assertFalse(runBounded(shell(installGuard(link.toString()))).first)
            Files.delete(link)
        } finally {
            Files.delete(root)
        }
    }

    @Test fun fullDisplayPoolDoesNotWrap() {
        assertNull(nextDisplay((1..10).toSet()) { false })
        assertEquals(3, nextDisplay(setOf(1)) { it == 2 })
    }

    @Test fun tcpRequiresLocalListener() {
        val check = listenCheck("170D").substringBefore(" /proc/")
        fun matches(row: String) = runBounded(shell("echo '$row' | $check")).first
        assertTrue(matches("0: 0100007F:170D 00000000:0000 0A"))
        assertFalse(matches("0: 0100007F:170D 00000000:0000 06"))
        assertFalse(matches("0: 0100007F:1234 00000000:170D 01"))
    }

    @Test(timeout = 5000) fun drainsLargeErrors() {
        val (ok, text) = runBounded(shell("head -c 1048576 /dev/zero >&2"), limit = 100)
        assertTrue(ok)
        assertEquals(100, text.length)
    }

    @Test(timeout = 5000) fun terminatesHungProcess() {
        assertFalse(runBounded(shell("exec sleep 10"), 100).first)
    }

    @Test fun emojiUsesOneKeysym() {
        assertArrayEquals(intArrayOf(65, 0x0101F600, 0xff0d), keySymbols("A😀\n"))
    }

    @Test fun emptyErrorDoesNotReportSuccess() {
        assertEquals("Failed to stop sample", stopMessage(false, "", "sample"))
    }
}
