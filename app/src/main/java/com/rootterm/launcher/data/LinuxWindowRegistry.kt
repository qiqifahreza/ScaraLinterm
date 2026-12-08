package com.rootterm.launcher.data

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
    private val iconBitmaps = ConcurrentHashMap<String, Bitmap>()
    private val _activeWindows = MutableStateFlow<List<ActiveLinuxWindow>>(emptyList())
    val activeWindows: StateFlow<List<ActiveLinuxWindow>> = _activeWindows.asStateFlow()

    private val _windowPreviews = MutableStateFlow<Map<Int, ImageBitmap>>(emptyMap())
    val windowPreviews: StateFlow<Map<Int, ImageBitmap>> = _windowPreviews.asStateFlow()

    fun cacheIconBitmap(key: String, bitmap: Bitmap) {
        iconBitmaps[key] = bitmap
    }

    fun getIconBitmap(key: String?): Bitmap? {
        if (key.isNullOrBlank()) return null
        return iconBitmaps[key]
    }

    fun updatePreview(displayNum: Int, fullBitmap: Bitmap) {
        try {
            val w = 200
            val h = ((200f * fullBitmap.height) / fullBitmap.width.coerceAtLeast(1)).toInt().coerceIn(120, 460)
            val thumb = Bitmap.createScaledBitmap(fullBitmap, w, h, true).asImageBitmap()
            _windowPreviews.update { it + (displayNum to thumb) }
        } catch (_: Exception) {
        }
    }

    fun registerWindow(window: ActiveLinuxWindow) {
        _activeWindows.update { list -> list.filterNot { it.displayNum == window.displayNum } + window }
    }

    fun findByDesktopPath(desktopPath: String): ActiveLinuxWindow? {
        return _activeWindows.value.firstOrNull { it.desktopPath == desktopPath }
    }

    fun unregisterWindow(displayNum: Int) {
        _activeWindows.update { list -> list.filterNot { it.displayNum == displayNum } }
        _windowPreviews.update { it - displayNum }
    }

    fun clearAll() {
        _activeWindows.value = emptyList()
        _windowPreviews.value = emptyMap()
    }
}
