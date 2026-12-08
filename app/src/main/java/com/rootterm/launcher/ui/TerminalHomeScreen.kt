package com.rootterm.launcher.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.rootterm.launcher.shell.ShellMode
import com.termux.terminal.TerminalSession
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs

private val MatrixGreen = Color(0xFF00FF66)
private val NeonCyan = Color(0xFF00E5FF)
private val DebianPink = Color(0xFFD70A53)
private val AdbAmber = Color(0xFFFFD740)
private val TerminalBg = Color(0xA6070A0E)

private fun shellModeColor(mode: ShellMode, userColor: Color = NeonCyan): Color = when (mode) {
    ShellMode.DEBIAN -> DebianPink
    ShellMode.ANDROID_ROOT -> MatrixGreen
    ShellMode.SHIZUKU_ADB -> AdbAmber
    ShellMode.ANDROID_USER -> userColor
}

@Composable
fun TerminalHomeScreen(
    telemetry: TelemetryState,
    timeFlow: StateFlow<String>,
    workspaces: List<WorkspaceInfo>,
    activeWorkspaceIndex: Int,
    activeSession: TerminalSession?,
    screenUpdateTick: Long,
    ctrlActive: Boolean,
    altActive: Boolean,
    fnActive: Boolean,
    onSelectWorkspace: (Int) -> Unit,
    onPrevWorkspace: () -> Unit,
    onNextWorkspace: () -> Unit,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onToggleFn: () -> Unit,
    onResetModifiers: () -> Unit,
    onSendRaw: (String) -> Unit,
    onCycleMode: () -> Unit,
    onInstallDebian: () -> Unit,
    onWmClick: () -> Unit,
    onClear: () -> Unit,
    onDoubleTapLock: () -> Unit,
    onTerminalViewportChanged: (Int, Int) -> Unit,
    onOpenDrawer: () -> Unit
) {
    var terminalViewRef by remember { mutableStateOf<TerminalView?>(null) }
    val lastRenderedTick = remember { longArrayOf(-1L) }

    val ctrlState by rememberUpdatedState(ctrlActive)
    val altState by rememberUpdatedState(altActive)
    val fnState by rememberUpdatedState(fnActive)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .imePadding()
    ) {
        NeofetchCard(
            telemetry = telemetry,
            timeFlow = timeFlow,
            workspaces = workspaces,
            activeWorkspaceIndex = activeWorkspaceIndex,
            onSelectWorkspace = onSelectWorkspace,
            onPrevWorkspace = onPrevWorkspace,
            onNextWorkspace = onNextWorkspace,
            onDoubleTapLock = onDoubleTapLock
        )

        // Real PTY TerminalView + Gesture Slide Kanan/Kiri untuk ganti Workspace
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .onSizeChanged { size ->
                    onTerminalViewportChanged(size.width, size.height)
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val startX = down.position.x
                        val startY = down.position.y
                        var swiped = false
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val dx = change.position.x - startX
                            val dy = change.position.y - startY
                            if (!swiped && abs(dx) > 110f && abs(dx) > abs(dy) * 2.2f) {
                                swiped = true
                                change.consume()
                                if (dx > 0) onPrevWorkspace() else onNextWorkspace()
                            }
                        }
                    }
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    TerminalView(ctx, null).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        isFocusable = true
                        isFocusableInTouchMode = true
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        var currentPx = TypedValue.applyDimension(
                            TypedValue.COMPLEX_UNIT_SP,
                            11.5f,
                            ctx.resources.displayMetrics
                        )
                        setTextSize(currentPx.toInt())

                        setTerminalViewClient(object : TerminalViewClient {
                            override fun onScale(scale: Float): Float {
                                if (scale < 0.9f || scale > 1.1f) return 1.0f
                                currentPx = (currentPx * scale).coerceIn(18f, 60f)
                                setTextSize(currentPx.toInt())
                                return 1.0f
                            }

                            override fun onSingleTapUp(e: MotionEvent?) {
                                requestFocus()
                                val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                                imm.showSoftInput(this@apply, InputMethodManager.SHOW_IMPLICIT)
                            }

                            override fun shouldBackButtonBeMappedToEscape(): Boolean = false
                            override fun shouldEnforceCharBasedInput(): Boolean = true
                            override fun shouldUseCtrlSpaceWorkaround(): Boolean = true
                            override fun isTerminalViewSelected(): Boolean = true
                            override fun copyModeChanged(copyMode: Boolean) {}

                            override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?): Boolean {
                                if (ctrlState || altState || fnState) {
                                    post { onResetModifiers() }
                                }
                                return false
                            }

                            override fun onKeyUp(keyCode: Int, e: KeyEvent?): Boolean = false
                            override fun onLongPress(event: MotionEvent?): Boolean = false

                            override fun readControlKey(): Boolean = ctrlState
                            override fun readAltKey(): Boolean = altState
                            override fun readShiftKey(): Boolean = false
                            override fun readFnKey(): Boolean = fnState

                            override fun onCodePoint(
                                codePoint: Int,
                                ctrlDown: Boolean,
                                session: TerminalSession?
                            ): Boolean {
                                if (ctrlState || altState || fnState) {
                                    post { onResetModifiers() }
                                }
                                return false
                            }

                            override fun onEmulatorSet() {
                                mEmulator?.mColors?.mCurrentColors?.set(
                                    TextStyle.COLOR_INDEX_BACKGROUND,
                                    AndroidColor.TRANSPARENT
                                )
                                mEmulator?.mColors?.mCurrentColors?.set(
                                    TextStyle.COLOR_INDEX_FOREGROUND,
                                    AndroidColor.WHITE
                                )
                                setTerminalCursorBlinkerState(true, true)
                            }

                            override fun logError(tag: String?, message: String?) {}
                            override fun logWarn(tag: String?, message: String?) {}
                            override fun logInfo(tag: String?, message: String?) {}
                            override fun logDebug(tag: String?, message: String?) {}
                            override fun logVerbose(tag: String?, message: String?) {}
                            override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
                            override fun logStackTrace(tag: String?, e: Exception?) {}
                        })

                        activeSession?.let { attachSession(it) }
                        terminalViewRef = this
                    }
                },
                update = { tv ->
                    var shouldRedraw = false
                    if (activeSession != null && tv.currentSession !== activeSession) {
                        tv.attachSession(activeSession)
                        tv.post {
                            tv.requestLayout()
                            tv.requestFocus()
                            tv.onScreenUpdated()
                        }
                        shouldRedraw = true
                    }
                    if (lastRenderedTick[0] != screenUpdateTick) {
                        lastRenderedTick[0] = screenUpdateTick
                        shouldRedraw = true
                    }
                    if (shouldRedraw) {
                        tv.mEmulator?.mColors?.mCurrentColors?.set(
                            TextStyle.COLOR_INDEX_BACKGROUND,
                            AndroidColor.TRANSPARENT
                        )
                        tv.onScreenUpdated()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        BottomExtraKeysRow(
            telemetry = telemetry,
            ctrlActive = ctrlActive,
            altActive = altActive,
            fnActive = fnActive,
            onOpenDrawer = onOpenDrawer,
            onEsc = { onSendRaw("\u001B") },
            onTab = { onSendRaw("\t") },
            onToggleCtrl = onToggleCtrl,
            onToggleAlt = onToggleAlt,
            onToggleFn = onToggleFn,
            onArrowUp = { sendDpad(terminalViewRef, KeyEvent.KEYCODE_DPAD_UP) },
            onArrowDown = { sendDpad(terminalViewRef, KeyEvent.KEYCODE_DPAD_DOWN) },
            onArrowLeft = { sendDpad(terminalViewRef, KeyEvent.KEYCODE_DPAD_LEFT) },
            onArrowRight = { sendDpad(terminalViewRef, KeyEvent.KEYCODE_DPAD_RIGHT) },
            onCycleMode = onCycleMode,
            onWmClick = onWmClick,
            onInstallDebian = onInstallDebian,
            onClear = onClear
        )
    }
}

private fun sendDpad(tv: TerminalView?, keyCode: Int) {
    tv?.let {
        it.onKeyDown(keyCode, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        it.onKeyUp(keyCode, KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }
}

@Composable
private fun NeofetchCard(
    telemetry: TelemetryState,
    timeFlow: StateFlow<String>,
    workspaces: List<WorkspaceInfo>,
    activeWorkspaceIndex: Int,
    onSelectWorkspace: (Int) -> Unit,
    onPrevWorkspace: () -> Unit,
    onNextWorkspace: () -> Unit,
    onDoubleTapLock: () -> Unit
) {
    val accentColor = shellModeColor(telemetry.shellMode)
    val ramPct = if (telemetry.ramTotalMb > 0) (telemetry.ramUsedMb * 100) / telemetry.ramTotalMb else 0
    val storagePct = if (telemetry.storageTotalGb > 0.0) {
        ((telemetry.storageUsedGb * 100.0) / telemetry.storageTotalGb).toInt()
    } else 0
    val storageStr = String.format(
        Locale.US,
        "%.1f / %.1f GB (%d%%)",
        telemetry.storageUsedGb,
        telemetry.storageTotalGb,
        storagePct
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xB3090E14))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTapLock() })
            }
            .pointerInput(Unit) {
                var totalX = 0f
                var handled = false
                detectHorizontalDragGestures(
                    onDragStart = {
                        totalX = 0f
                        handled = false
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        if (!handled) {
                            totalX += dragAmount
                            if (totalX > 70f) {
                                handled = true
                                onPrevWorkspace()
                            } else if (totalX < -70f) {
                                handled = true
                                onNextWorkspace()
                            }
                        }
                    }
                )
            }
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .background(Color(0x66000000), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                when (telemetry.shellMode) {
                    ShellMode.DEBIAN -> DebianSwirlLogo(modifier = Modifier.size(34.dp))
                    ShellMode.ANDROID_ROOT -> Text(
                        text = "#",
                        color = MatrixGreen,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp
                    )
                    ShellMode.SHIZUKU_ADB -> Text(
                        text = "adb",
                        color = AdbAmber,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    ShellMode.ANDROID_USER -> Text(
                        text = "$",
                        color = NeonCyan,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeofetchRow(
                        label = "kernel  ",
                        value = telemetry.kernelVersion,
                        labelColor = accentColor,
                        modifier = Modifier.weight(1f),
                        valueColor = if (telemetry.kernelVersion == "not installed") Color(0xFF90A4AE) else Color(0xFFDCE4EC)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    ClockBadge(timeFlow = timeFlow)
                }
                NeofetchRow("os      ", telemetry.osText, accentColor)
                NeofetchRow("cpu     ", telemetry.cpuText, accentColor)
                NeofetchRow("gpu     ", telemetry.gpuText, accentColor)
                NeofetchRow("ram     ", "${telemetry.ramUsedMb} / ${telemetry.ramTotalMb} MiB ($ramPct%)", accentColor)
                NeofetchRow("storage ", storageStr, accentColor)
                NeofetchRow(
                    label = "shell   ",
                    value = telemetry.shellText,
                    labelColor = accentColor
                )
                NeofetchRow(
                    label = "access  ",
                    value = telemetry.accessText,
                    labelColor = accentColor,
                    valueColor = accentColor
                )
            }
        }

        if (workspaces.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                workspaces.forEachIndexed { idx, ws ->
                    val isActive = idx == activeWorkspaceIndex
                    val wsColor = shellModeColor(ws.mode)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isActive) wsColor.copy(alpha = 0.22f) else Color(0x44161B22))
                            .border(
                                1.dp,
                                if (isActive) wsColor else Color.White.copy(alpha = 0.12f),
                                RoundedCornerShape(4.dp)
                            )
                            .clickable { onSelectWorkspace(idx) }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = ws.label,
                            color = if (isActive) wsColor else Color.Gray,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockBadge(timeFlow: StateFlow<String>) {
    val timeText by timeFlow.collectAsState()
    Text(
        text = timeText,
        color = Color.White,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp
    )
}

@Composable
private fun NeofetchRow(
    label: String,
    value: String,
    labelColor: Color,
    modifier: Modifier = Modifier,
    valueColor: Color = Color(0xFFDCE4EC)
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            color = labelColor,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp
        )
        Text(
            text = value,
            color = valueColor,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BottomExtraKeysRow(
    telemetry: TelemetryState,
    ctrlActive: Boolean,
    altActive: Boolean,
    fnActive: Boolean,
    onOpenDrawer: () -> Unit,
    onEsc: () -> Unit,
    onTab: () -> Unit,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onToggleFn: () -> Unit,
    onArrowUp: () -> Unit,
    onArrowDown: () -> Unit,
    onArrowLeft: () -> Unit,
    onArrowRight: () -> Unit,
    onCycleMode: () -> Unit,
    onWmClick: () -> Unit,
    onInstallDebian: () -> Unit,
    onClear: () -> Unit
) {
    val modeLabel = when (telemetry.shellMode) {
        ShellMode.DEBIAN -> "DEB"
        ShellMode.ANDROID_ROOT -> "SU"
        ShellMode.SHIZUKU_ADB -> "ADB"
        ShellMode.ANDROID_USER -> "SH"
    }
    val modeColor = shellModeColor(telemetry.shellMode, userColor = Color(0xFF90A4AE))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xE60A0D12))
            .pointerInput(Unit) {
                var totalDrag = 0f
                detectVerticalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        totalDrag += dragAmount
                        if (totalDrag < -40f) {
                            onOpenDrawer()
                            totalDrag = 0f
                        }
                    }
                )
            }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF1B2430))
                .border(1.dp, MatrixGreen.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                .clickable(onClick = onOpenDrawer)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Menu,
                contentDescription = "App Drawer",
                tint = MatrixGreen,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ExtraKeyChip("ESC", onClick = onEsc)
            ExtraKeyChip("TAB", onClick = onTab)
            ExtraKeyChip("CTRL", if (ctrlActive) MatrixGreen else Color(0xFFE0E6ED), ctrlActive, onToggleCtrl)
            ExtraKeyChip("ALT", if (altActive) MatrixGreen else Color(0xFFE0E6ED), altActive, onToggleAlt)
            ExtraKeyChip("FN", if (fnActive) MatrixGreen else Color(0xFFE0E6ED), fnActive, onToggleFn)
            ExtraKeyChip("↑", onClick = onArrowUp)
            ExtraKeyChip("↓", onClick = onArrowDown)
            ExtraKeyChip("←", onClick = onArrowLeft)
            ExtraKeyChip("→", onClick = onArrowRight)
            ExtraKeyChip(modeLabel, modeColor, onClick = onCycleMode)
            if (telemetry.isDebianInstalled) {
                ExtraKeyChip("WM", NeonCyan, onClick = onWmClick)
            } else if (telemetry.isRootAvailable) {
                ExtraKeyChip("GET DEB", DebianPink, onClick = onInstallDebian)
            }
            ExtraKeyChip("CLR", onClick = onClear)
        }
    }
}

@Composable
private fun ExtraKeyChip(
    label: String,
    highlightColor: Color = Color(0xFFE0E6ED),
    activeBg: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = if (activeBg) MatrixGreen.copy(alpha = 0.22f) else Color(0xFF161B22)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(1.dp, highlightColor.copy(alpha = if (activeBg) 0.9f else 0.35f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = highlightColor,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun DebianSwirlLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = w * 0.11f
        val swirlColor = Color(0xFFD70A53)

        val path = Path().apply {
            moveTo(w * 0.62f, h * 0.88f)
            cubicTo(w * 0.28f, h * 0.85f, w * 0.12f, h * 0.58f, w * 0.18f, h * 0.34f)
            cubicTo(w * 0.24f, h * 0.12f, w * 0.52f, h * 0.06f, w * 0.72f, h * 0.16f)
            cubicTo(w * 0.88f, h * 0.25f, w * 0.88f, h * 0.50f, w * 0.74f, h * 0.60f)
            cubicTo(w * 0.60f, h * 0.70f, w * 0.40f, h * 0.65f, w * 0.36f, h * 0.50f)
            cubicTo(w * 0.33f, h * 0.37f, w * 0.44f, h * 0.28f, w * 0.56f, h * 0.31f)
            cubicTo(w * 0.65f, h * 0.33f, w * 0.66f, h * 0.45f, w * 0.56f, h * 0.49f)
        }

        drawPath(
            path = path,
            color = swirlColor,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
}
