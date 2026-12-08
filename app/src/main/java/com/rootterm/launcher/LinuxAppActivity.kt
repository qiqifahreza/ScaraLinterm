package com.rootterm.launcher

import android.app.ActivityManager
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowInsets as AndroidWindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.rootterm.launcher.data.LinuxWindowRegistry
import com.rootterm.launcher.shell.DebianChrootManager
import com.rootterm.launcher.ui.NativeVncSurfaceView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LinuxAppActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DISPLAY_NUM = "extra_display_num"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_ICON_KEY = "extra_icon_key"
    }

    private lateinit var debianManager: DebianChrootManager
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var displayNum: Int = 1
    private var lastTargetW = 0
    private var lastTargetH = 0
    private var resizeJob: Job? = null

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.setSustainedPerformanceMode(true)
        enableImmersiveNavbar()
        debianManager = DebianChrootManager(applicationContext)

        displayNum = intent.getIntExtra(EXTRA_DISPLAY_NUM, 1)
        val port = intent.getIntExtra(EXTRA_PORT, 5901)
        val appTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Linux App"
        val iconKey = intent.getStringExtra(EXTRA_ICON_KEY)
        val iconBmp = LinuxWindowRegistry.getIconBitmap(iconKey)

        setTaskDescription(ActivityManager.TaskDescription(appTitle, iconBmp))

        setContent {
            var showBar by remember { mutableStateOf(true) }
            var surfaceRef by remember { mutableStateOf<NativeVncSurfaceView?>(null) }

            val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                AndroidView(
                    factory = { ctx ->
                        NativeVncSurfaceView(
                            context = ctx,
                            displayNum = displayNum,
                            host = "127.0.0.1",
                            port = port,
                            onSizeUpdated = { w, h -> handleOrientationResize(w, h) },
                            onDisconnected = { reason ->
                                runOnUiThread {
                                    Toast.makeText(this@LinuxAppActivity, "$appTitle: $reason", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            this.imeBottomPx = imeBottomPx
                            surfaceRef = this
                        }
                    },
                    update = { view ->
                        view.imeBottomPx = imeBottomPx
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (showBar) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xCC0A0E14))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiniChip("KEY", Color(0xFFFFD740)) {
                            surfaceRef?.toggleSoftKeyboard()
                        }
                        MiniChip("×", Color(0xFFFF5252)) {
                            closeLinuxWindow()
                        }
                        MiniChip("▾", Color.LightGray) {
                            showBar = false
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x990A0E14))
                            .clickable { showBar = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("⚙", color = Color.White, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    private fun enableImmersiveNavbar() {
        window.insetsController?.apply {
            hide(AndroidWindowInsets.Type.navigationBars())
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveNavbar()
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveNavbar()
        lifecycleScope.launch {
            debianManager.setPerformanceBoost(enabled = true, displayNum = displayNum)
        }
    }

    override fun onPause() {
        cleanupScope.launch {
            debianManager.setPerformanceBoost(enabled = false, displayNum = null)
        }
        super.onPause()
    }

    private fun handleOrientationResize(viewW: Int, viewH: Int) {
        if (viewW <= 100 || viewH <= 100) return
        val isLandscape = viewW > viewH
        val shortSide = 840

        val newW: Int
        val newH: Int
        if (isLandscape) {
            newH = shortSide
            newW = (((shortSide.toFloat() * viewW / viewH).toInt() / 2) * 2).coerceIn(640, 2160)
        } else {
            newW = shortSide
            newH = (((shortSide.toFloat() * viewH / viewW).toInt() / 2) * 2).coerceIn(720, 2160)
        }

        if (kotlin.math.abs(newW - lastTargetW) < 4 && kotlin.math.abs(newH - lastTargetH) < 4) return
        lastTargetW = newW
        lastTargetH = newH

        resizeJob?.cancel()
        resizeJob = lifecycleScope.launch {
            delay(280L)
            debianManager.resizeDisplay(displayNum, newW, newH)
        }
    }

    private fun closeLinuxWindow() {
        cleanupScope.launch {
            debianManager.stopDisplay(displayNum)
        }
        finishAndRemoveTask()
    }
}

@androidx.compose.runtime.Composable
private fun MiniChip(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF161B22))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = color,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        )
    }
}
