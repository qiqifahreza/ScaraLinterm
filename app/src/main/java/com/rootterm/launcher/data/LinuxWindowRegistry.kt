package com.rootterm.launcher.data

import androidx.core.graphics.scale
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class ActiveLinuxWindow(
    val displayNum: Int,
    val port: Int,
    val name: String,
    val execCommand: String,
    val desktopPath: String
)

object LinuxWindowRegistry {
    @Volatile
    var isOverviewOpen: Boolean = false
    private val iconBitmaps = ConcurrentHashMap<String, Bitmap>()
    private val _activeWindows = MutableStateFlow<List<ActiveLinuxWindow>>(emptyList())
    val activeWindows: StateFlow<List<ActiveLinuxWindow>> = _activeWindows.asStateFlow()

    private val _windowPreviews = MutableStateFlow<Map<Int, ImageBitmap>>(emptyMap())
    val windowPreviews: StateFlow<Map<Int, ImageBitmap>> = _windowPreviews.asStateFlow()

    fun clearIconCache() = iconBitmaps.clear()

    fun cacheIconBitmap(key: String, bitmap: Bitmap) {
        iconBitmaps[key] = bitmap
    }

    fun getIconBitmap(key: String?): Bitmap? {
        if (key.isNullOrBlank()) return null
        return iconBitmaps[key]
    }

    @Synchronized
    fun updatePreview(displayNum: Int, fullBitmap: Bitmap) {
        try {
            if (_activeWindows.value.none { it.displayNum == displayNum }) return
            val w = 200
            val h = ((200f * fullBitmap.height) / fullBitmap.width.coerceAtLeast(1)).toInt().coerceIn(120, 460)
            val thumb = fullBitmap.scale(w, h, true).asImageBitmap()
            val next = _windowPreviews.value.toMutableMap()
            next[displayNum] = thumb
            _windowPreviews.value = next
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun registerWindow(window: ActiveLinuxWindow) {
        val current = _activeWindows.value.filterNot { it.displayNum == window.displayNum }
        _activeWindows.value = current + window
    }

    fun findByDesktopPath(desktopPath: String): ActiveLinuxWindow? {
        return _activeWindows.value.firstOrNull { it.desktopPath == desktopPath }
    }

    @Synchronized
    fun unregisterWindow(displayNum: Int) {
        _activeWindows.value = _activeWindows.value.filterNot { it.displayNum == displayNum }
        val next = _windowPreviews.value.toMutableMap()
        next.remove(displayNum)
        _windowPreviews.value = next
    }

    @Synchronized
    fun clearAll() {
        _activeWindows.value = emptyList()
        _windowPreviews.value = emptyMap()
    }
}
