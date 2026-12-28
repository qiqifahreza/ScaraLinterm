package com.rootterm.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootterm.launcher.data.ServiceAutostartDatabase
import com.rootterm.launcher.shell.ShizukuStatus

private val VaultBg = Color(0xFF0B0E14)
private val CardBg = Color(0xFF131922)
private val AccentGreen = Color(0xFF00FF66)
private val AccentCyan = Color(0xFF00E5FF)
private val DebianPink = Color(0xFFD70A53)
private val Amber = Color(0xFFFFD740)
private val ErrorRed = Color(0xFFFF5252)

@Composable
fun AppVaultScreen(
    choices: List<String>,
    terminal: String,
    selectTerminal: (String) -> Unit,
    visible: Boolean,
    isArm64: Boolean,
    telemetry: TelemetryState,
    shizukuStatus: ShizukuStatus,
    isGuiInstalled: Boolean,
    snapSupport: List<String>,
    isLamppInstalled: Boolean,
    serviceRunningMap: Map<String, Boolean>,
    serviceAutostartMap: Map<String, Boolean>,
    operationState: OperationState,
    processLines: List<String>,
    onClose: () -> Unit,
    onNextWorkspace: () -> Unit,
    onRefresh: () -> Unit,
    onRequestShizuku: () -> Unit,
    onInstallDebian: () -> Unit,
    onRemoveDebian: () -> Unit,
    onOpenIdentitySetup: () -> Unit,
    onSetupSystemd: () -> Unit,
    onSetupGui: () -> Unit,
    onSetupLampp: () -> Unit,
    onServiceAction: (String, String) -> Unit,
    onToggleAutostart: (String, Boolean) -> Unit,
    onClearOperationLog: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(170, easing = FastOutSlowInEasing)) { -it },
        exit = slideOutHorizontally(tween(150, easing = FastOutSlowInEasing)) { -it }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VaultBg)
                .pointerInput(Unit) {
                    var travel = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { travel = 0f },
                        onHorizontalDrag = { _, delta -> travel += delta },
                        onDragEnd = { if (travel < -48.dp.toPx()) onNextWorkspace() }
                    )
                }
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "WS -1 · VAULT",
                    color = AccentCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Row {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = AccentCyan)
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { Spacer(Modifier.height(4.dp)) }

                item {
                    VaultCard("HOME TERMINAL // WS 1", AccentCyan) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            choices.forEach { choice ->
                                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                                    VaultActionBtn(if (terminal == choice) "✓ $choice" else choice,
                                        if (terminal == choice) AccentGreen else AccentCyan) { selectTerminal(choice) }
                                }
                            }
                        }
                    }
                }

                // 1. Compatibility & Privilege Status
                item {
                    VaultCard("COMPATIBILITY & PRIVILEGES", AccentCyan) {
                        StatusRow("CPU Arch", if (isArm64) "ARM64 (aarch64 supported)" else "Unsupported (Requires ARM64)", if (isArm64) AccentGreen else ErrorRed)
                        StatusRow("Root Access", if (telemetry.isRootAvailable) "Granted" else "Unavailable", if (telemetry.isRootAvailable) AccentGreen else Color.Gray)
                        StatusRow(
                            "Shizuku ADB",
                            when (shizukuStatus) {
                                ShizukuStatus.CONNECTED -> "Connected (UID 2000)"
                                ShizukuStatus.NEED_PERMISSION -> "Permission required"
                                ShizukuStatus.UNAVAILABLE -> "Not running"
                            },
                            if (shizukuStatus == ShizukuStatus.CONNECTED) Amber else Color.Gray
                        )
                        StatusRow("Debian Chroot", if (telemetry.isDebianInstalled) "Installed (/data/local/debian-trixie)" else "Not installed", if (telemetry.isDebianInstalled) DebianPink else Color.Gray)

                        if (snapSupport.size == 2) {
                            StatusRow("Snap mount", snapSupport[0], AccentCyan)
                            StatusRow("AppArmor", snapSupport[1], if (snapSupport[1] == "Kernel enabled") AccentCyan else Amber)
                        }
                        if (shizukuStatus == ShizukuStatus.NEED_PERMISSION) {
                            Spacer(Modifier.height(6.dp))
                            VaultActionBtn("GRANT SHIZUKU PERMISSION", Amber, onClick = onRequestShizuku)
                        }
                    }
                }

                // 2. Debian Provisioning & Setup (FR-02, FR-03, FR-12)
                item {
                    VaultCard("DEBIAN TRIXIE PROVISIONING", DebianPink) {
                        if (!telemetry.isDebianInstalled && isArm64) {
                            Text(if (operationState.isRunning) operationState.logs.lastOrNull() ?: "Preparing Debian…"
                                else "Bundled Debian + Kitty · 1.5 GiB free space required",
                                color = AccentCyan, fontSize = 11.sp)
                        }
                        if (!isArm64 || !telemetry.isRootAvailable) {
                            Text(
                                text = "Debian Trixie chroot requires an ARM64 device with root access. Non-root launcher and Android shell remain available.",
                                color = Color(0xFFB0BEC5),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VaultActionBtn(
                                    if (telemetry.isDebianInstalled) "DEBIAN INSTALLED" else "INSTALL OFFLINE",
                                    DebianPink,
                                    enabled = !operationState.isRunning && !telemetry.isDebianInstalled,
                                    onClick = onInstallDebian
                                )
                                if (telemetry.isDebianInstalled) {
                                    VaultActionBtn(
                                        "USER / HOST SETUP",
                                        AccentCyan,
                                        enabled = !operationState.isRunning,
                                        onClick = onOpenIdentitySetup
                                    )
                                }
                            }
                            if (telemetry.isDebianInstalled) {
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VaultActionBtn(
                                        if (isGuiInstalled) "REINSTALL X11 GUI" else "SETUP X11 GUI",
                                        AccentGreen,
                                        enabled = !operationState.isRunning,
                                        onClick = onSetupGui
                                    )
                                    VaultActionBtn(
                                        if (isLamppInstalled) "UPDATE LAMPP" else "SETUP LAMPP",
                                        Amber,
                                        enabled = !operationState.isRunning,
                                        onClick = onSetupLampp
                                    )
                                }
                            }
                        }
                    }
                }

                if (telemetry.isDebianInstalled && telemetry.isRootAvailable) {
                    item { RemovalCard(!operationState.isRunning, onRemoveDebian) }
                }

                // 3. Long-Running Operation Progress Log (FR-12 / UX-05)
                if (operationState.isRunning || operationState.logs.isNotEmpty()) {
                    item {
                        VaultCard(
                            title = if (operationState.isRunning) "RUNNING: ${operationState.title}" else "LAST OPERATION: ${operationState.title}",
                            accent = if (operationState.isSuccess == false) ErrorRed else AccentGreen
                        ) {
                            operationState.logs.takeLast(12).forEach { line ->
                                Text(
                                    text = line,
                                    color = if (line.contains("[ERROR]")) ErrorRed else Color(0xFFDCE4EC),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp
                                )
                            }
                            if (!operationState.isRunning) {
                                Spacer(Modifier.height(6.dp))
                                VaultActionBtn("CLEAR LOG", Color.Gray, onClick = onClearOperationLog)
                            }
                        }
                    }
                }

                // 4. Userspace Allowlist Service Manager & LAMPP Loopback (FR-08, FR-09, FR-11)
                if (telemetry.isDebianInstalled && telemetry.isRootAvailable) {
                    item {
                        VaultCard("SYSTEMD // DEBIAN SERVICES", AccentGreen) {
                            Text(
                                text = if (serviceRunningMap.isEmpty()) "systemd unavailable or loading"
                                else "Autostart applies when RootTerm starts Debian.",
                                color = Color(0xFFB0BEC5),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            if (serviceRunningMap.isEmpty()) {
                                VaultActionBtn("SETUP / RETRY SYSTEMD", AccentCyan,
                                    enabled = !operationState.isRunning, onClick = onSetupSystemd)
                            }
                            ServiceAutostartDatabase.ALLOWED_SERVICES.forEach { svc ->
                                val isUp = serviceRunningMap[svc] == true
                                val isAuto = serviceAutostartMap[svc] == true
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1A222D))
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = svc,
                                            color = Color.White,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = if (svc !in serviceRunningMap) "unknown" else if (isUp) "active" else "inactive",
                                            color = if (isUp) AccentGreen else Color.Gray,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        MiniTextBtn(if (isUp) "STOP" else "START", if (isUp) ErrorRed else AccentGreen) {
                                            onServiceAction(svc, if (isUp) "stop" else "start")
                                        }
                                        MiniTextBtn(if (isAuto) "AUTO:ON" else "AUTO:OFF", if (isAuto) AccentCyan else Color.Gray) {
                                            onToggleAutostart(svc, !isAuto)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Host Telemetry & Process Monitor
                item {
                    VaultCard("HOST TELEMETRY & PROCESSES", Amber) {
                        StatusRow("Kernel", telemetry.kernelVersion, Color.White)
                        StatusRow("RAM", "${telemetry.ramUsedMb} / ${telemetry.ramTotalMb} MiB", AccentGreen)
                        StatusRow("Storage", String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], "%.1f / %.1f GB", telemetry.storageUsedGb, telemetry.storageTotalGb), AccentCyan)
                        if (processLines.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            Spacer(Modifier.height(4.dp))
                            processLines.take(10).forEach { pLine ->
                                Text(
                                    text = pLine,
                                    color = Color(0xFFB0BEC5),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun VaultCard(title: String, accent: Color, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardBg)
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            color = accent,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp
        )
        Spacer(Modifier.height(2.dp))
        content()
    }
}

@Composable
private fun StatusRow(label: String, value: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.Gray, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        Text(value, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}

@Composable
private fun VaultActionBtn(label: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) color.copy(alpha = 0.16f) else Color(0xFF1A1F26))
            .border(1.dp, (if (enabled) color else Color.Gray).copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (enabled) color else Color.Gray,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp
        )
    }
}

@Composable
private fun MiniTextBtn(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFF11161D))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(5.dp))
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

@Composable
private fun RemovalCard(enabled: Boolean, onRemove: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val confirm = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val home = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    VaultCard("UNINSTALL", ErrorRed) {
        Text("Pembaruan mempertahankan Debian. Copot lewat Setelan Android untuk menyimpan Debian.",
            color = Color.LightGray, fontSize = 12.sp)
        VaultActionBtn("HAPUS DEBIAN & COPOT APLIKASI", ErrorRed, enabled = enabled) {
            home.value = context.getSystemService(android.app.role.RoleManager::class.java)
                .isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
            confirm.value = true
        }
    }
    if (confirm.value) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm.value = false },
            title = { Text(if (home.value) "Pilih launcher lain dulu" else "Hapus permanen Debian?") },
            text = {
                Text(if (home.value) "Jadikan launcher lain sebagai Home, lalu buka Scara dan kembali ke menu ini. Belum ada data yang dihapus."
                    else "Semua sesi akan ditutup. Akun, file home, database dan paket Debian akan dihapus sebelum dialog pencopotan Android muncul. Membatalkan dialog Android tidak bisa mengembalikan Debian. Cadangkan data dahulu.")
            },
            dismissButton = {
                androidx.compose.material3.TextButton({ confirm.value = false }) { Text("Batal") }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirm.value = false
                    if (home.value) context.startActivity(android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS))
                    else onRemove()
                }, enabled = enabled) {
                    Text(if (home.value) "Setelan Home" else "Hapus permanen", color = ErrorRed)
                }
            }
        )
    }
}
