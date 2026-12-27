package com.rootterm.launcher.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files

class OfflineInstallerTest {
    @Test fun bundledArchiveMatchesInstaller() {
        val sha = MessageDigest.getInstance("SHA-256")
        File("src/main/assets", DebianChrootManager.ARCHIVE).inputStream().use { input ->
            val buf = ByteArray(131072)
            while (true) {
                val count = input.read(buf)
                if (count < 0) break
                sha.update(buf, 0, count)
            }
        }
        assertEquals(DebianChrootManager.SHA256, sha.digest().joinToString("") { "%02x".format(it) })
    }

    @Test fun installerRefusesAnExistingTargetEvenBeforeExtraction() {
        val target = Files.createTempDirectory("debian-test").toFile()
        try {
            val marker = File(target, "sentinel").apply { writeText("keep") }
            val child = ProcessBuilder("sh", "src/main/assets/install-offline.sh", "missing", target.path)
                .redirectErrorStream(true).start()
            val output = child.inputStream.bufferedReader().readText().trim()
            assertNotEquals(0, child.waitFor())
            assertEquals("Existing Debian directory retained", output)
            assertEquals("keep", marker.readText())
        } finally {
            target.deleteRecursively()
        }
    }
}
