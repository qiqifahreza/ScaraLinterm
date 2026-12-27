package com.rootterm.launcher.shell

import com.rootterm.launcher.data.ActiveLinuxWindow
import com.rootterm.launcher.data.LinuxWindowRegistry
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test

class WindowRegistryTest {
    @Test(timeout = 5000)
    fun simultaneousUpdatesKeepUnrelatedWindows() {
        val registry = LinuxWindowRegistry
        registry.clearAll()
        try {
            registry.registerWindow(ActiveLinuxWindow(1, 5901, "old", "", "old"))
            val ready = CountDownLatch(1)
            val workers = (1..10).map { id ->
                thread {
                    ready.await()
                    if (id == 1) registry.unregisterWindow(id)
                    else registry.registerWindow(ActiveLinuxWindow(id, 5900 + id, "app$id", "", "path$id"))
                }
            }
            ready.countDown()
            workers.forEach { it.join() }
            assertEquals((2..10).toList(), registry.activeWindows.value.map { it.displayNum }.sorted())
        } finally {
            registry.clearAll()
        }
    }
}
