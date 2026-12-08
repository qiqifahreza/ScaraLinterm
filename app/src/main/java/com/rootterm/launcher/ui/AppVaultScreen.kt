package com.rootterm.launcher.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootterm.launcher.data.AppInfo
import com.rootterm.launcher.data.LinuxAppInfo
import com.rootterm.launcher.shell.DebianIdentityInfo
import com.rootterm.launcher.shell.ShellMode
import com.rootterm.launcher.shell.ShizukuStatus
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

private val VaultBg = Color(0xEC070A0F)
private val CardBg = Color(0xCC0D131B)
private val SubCardBg = Color(0xFF141C26)
private val MatrixGreen = Color(0xFF00FF66)
private val NeonCyan = Color(0xFF00E5FF)
private val DebianPink = Color(0xFFD70A53)
private val VmOrange = Color(0xFFFF9100)
private val AdbAmber = Color(0xFFFFD740)

@Composable
fun AppVaultScreen(
    visible: Boolean,
    telemetry: TelemetryState,
    timeFlow: StateFlow<String>,
    dateFlow: StateFlow<String>,
    htopFlow: StateFlow<HtopSnapshot>,
    debianIdentity: DebianIdentityInfo,
    shizukuStatus: ShizukuStatus,
    workspaces: List<WorkspaceInfo>,
    activeWorkspaceIndex: Int,
    linuxApps: List<LinuxAppInfo>,
    androidApps: List<AppInfo>,
    onCloseVault: () -> Unit,
    onSelectWorkspace: (Int) -> Unit,
    onAddWorkspace: (ShellMode, String?) -> Unit,
    onRenameWorkspace: (Int, String) -> Unit,
    onRemoveWorkspace: (Int) -> Unit,
    onOpenDebianSetup: () -> Unit,
    onInstallDebian: () -> Unit,
    onRemountDebian: () -> Unit,
    onSetupGui: () -> Unit,
    onAddDebianUser: (String, String, Boolean) -> Unit,
    onRenameDebianUser: (String, String) -> Unit,
    onSetDefaultDebianUser: (String) -> Unit,
    onToggleService: (String, String) -> Unit,
    onRequestShizuku: () -> Unit,
    onRunInTerminal: (String, Boolean) -> Unit,
    onRefreshHtop: () -> Unit,
    onOpenDrawer: () -> Unit,
    onLockScreen: () -> Unit,
    onOpenSettings: (String) -> Unit,
    onLaunchLinuxApp: (LinuxAppInfo) -> Unit,
    onLaunchAndroidApp: (AppInfo) -> Unit
) {
    var showAddWorkspaceDialog by remember { mutableStateOf(false) }
    var renameWorkspaceTarget by remember { mutableStateOf<Pair<Int, WorkspaceInfo>?>(null) }
    var showAddUserDialog by remember { mutableStateOf(false) }
    var showRenameUserDialog by remember { mutableStateOf(false) }
    var showServiceInputDialog by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(
            animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            initialOffsetX = { -it }
        ),
        exit = slideOutHorizontally(
            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
            targetOffsetX = { -it }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VaultBg)
                .windowInsetsPadding(WindowInsets.systemBars)
                .imePadding()
                .pointerInput(Unit) {
                    var totalX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalX = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            totalX += dragAmount
                            if (totalX < -85f) {
                                totalX = 0f
                                onCloseVault()
                            }
                        }
                    )
                }
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "APP VAULT",
                        color = NeonCyan,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Discover, Telemetry & System Settings  •  Swipe ← to return",
                        color = Color(0xFF8B99A8),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onLockScreen, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = "Lock Screen",
                            tint = AdbAmber,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = { onOpenSettings(Settings.ACTION_SETTINGS) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Android Settings",
                            tint = NeonCyan,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(onClick = onCloseVault, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close Vault",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            // Quick Workspace Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VaultPill("VAULT", NeonCyan, active = true) {}
                workspaces.forEachIndexed { idx, ws ->
                    val wsCol = vaultModeColor(ws.mode)
                    VaultPill(ws.label, wsCol, active = false) {
                        onSelectWorkspace(idx)
                    }
                }
                VaultPill("+ WS", MatrixGreen, active = false) {
                    showAddWorkspaceDialog = true
                }
            }

            HorizontalDivider(
                color = Color.White.copy(alpha = 0.08f),
                modifier = Modifier.padding(top = 4.dp)
            )

            // Scrollable Discover & Settings Widgets
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. CLOCK & STATUS WIDGET
                item(key = "clock_widget") {
                    ClockAndStatusWidget(
                        timeFlow = timeFlow,
                        dateFlow = dateFlow,
                        htopFlow = htopFlow,
                        telemetry = telemetry,
                        shizukuStatus = shizukuStatus,
                        onOpenDrawer = onOpenDrawer,
                        onRequestShizuku = onRequestShizuku,
                        onHomeSettings = { onOpenSettings(Settings.ACTION_HOME_SETTINGS) }
                    )
                }

                // 2. LIVE HTOP MONITOR WIDGET
                item(key = "htop_widget") {
                    HtopMonitorWidget(
                        telemetry = telemetry,
                        htopFlow = htopFlow,
                        onRefresh = onRefreshHtop,
                        onLaunchFullHtop = {
                            if (telemetry.isDebianInstalled && telemetry.isRootAvailable) {
                                onRunInTerminal("htop || top", true)
                            } else {
                                onRunInTerminal("top", false)
                            }
                        },
                        onLaunchBtop = {
                            onRunInTerminal("btop || htop || top", true)
                        }
                    )
                }

                // 3. WORKSPACE MANAGER (ADD / RENAME / DELETE)
                item(key = "workspace_manager") {
                    WorkspaceManagerWidget(
                        workspaces = workspaces,
                        activeWorkspaceIndex = activeWorkspaceIndex,
                        onSelectWorkspace = onSelectWorkspace,
                        onAddClick = { showAddWorkspaceDialog = true },
                        onRenameClick = { idx, ws -> renameWorkspaceTarget = idx to ws },
                        onRemoveClick = onRemoveWorkspace
                    )
                }

                // 4. LINUX USER & IDENTITY SETTINGS (RECONFIGURE / ADD / RENAME USER)
                item(key = "identity_settings") {
                    DebianIdentityWidget(
                        telemetry = telemetry,
                        identity = debianIdentity,
                        onOpenSetupWizard = onOpenDebianSetup,
                        onInstallDebian = onInstallDebian,
                        onRemountDebian = onRemountDebian,
                        onSetupGui = onSetupGui,
                        onAddUserClick = { showAddUserDialog = true },
                        onRenameUserClick = { showRenameUserDialog = true },
                        onSetDefaultUser = onSetDefaultDebianUser
                    )
                }

                // 5. Debian app-managed services
                if (telemetry.isRootAvailable) {
                    item(key = "debian_services") {
                        VmAndServicesWidget(
                            isDebianInstalled = telemetry.isDebianInstalled,
                            enabledServices = debianIdentity.enabledServices,
                            runningServices = debianIdentity.runningServices,
                            onToggleService = onToggleService,
                            onAddCustomService = { showServiceInputDialog = true }
                        )
                    }
                }

                // 6. DISCOVER & QUICK TOOLS
                item(key = "discover_tools") {
                    DiscoverToolsWidget(
                        telemetry = telemetry,
                        linuxApps = linuxApps,
                        androidApps = androidApps,
                        onRunInTerminal = onRunInTerminal,
                        onOpenDrawer = onOpenDrawer,
                        onOpenHomeSettings = { onOpenSettings(Settings.ACTION_HOME_SETTINGS) },
                        onLaunchLinuxApp = onLaunchLinuxApp,
                        onLaunchAndroidApp = onLaunchAndroidApp
                    )
                }
            }
        }
    }

    // DIALOG: Add Workspace
    if (showAddWorkspaceDialog) {
        AddWorkspaceDialog(
            telemetry = telemetry,
            shizukuStatus = shizukuStatus,
            onDismiss = { showAddWorkspaceDialog = false },
            onConfirm = { mode, label ->
                showAddWorkspaceDialog = false
                onAddWorkspace(mode, label)
            }
        )
    }

    // DIALOG: Rename Workspace
    renameWorkspaceTarget?.let { (idx, ws) ->
        RenameTextDialog(
            title = "RENAME WORKSPACE",
            accent = NeonCyan,
            label = "Workspace Label",
            initialValue = ws.label,
            onDismiss = { renameWorkspaceTarget = null },
            onConfirm = { newName ->
                renameWorkspaceTarget = null
                onRenameWorkspace(idx, newName)
            }
        )
    }

    // DIALOG: Add Debian User
    if (showAddUserDialog) {
        AddLinuxUserDialog(
            onDismiss = { showAddUserDialog = false },
            onConfirm = { user, pass, asDefault ->
                showAddUserDialog = false
                onAddDebianUser(user, pass, asDefault)
            }
        )
    }

    // DIALOG: Rename Debian User
    if (showRenameUserDialog) {
        RenameLinuxUserDialog(
            users = debianIdentity.users,
            onDismiss = { showRenameUserDialog = false },
            onConfirm = { oldU, newU ->
                showRenameUserDialog = false
                onRenameDebianUser(oldU, newU)
            }
        )
    }

    // DIALOG: Custom Service Control
    if (showServiceInputDialog) {
        CustomServiceDialog(
            onDismiss = { showServiceInputDialog = false },
            onAction = { svc, act ->
                showServiceInputDialog = false
                onToggleService(svc, act)
            }
        )
    }
}

@Composable
private fun ClockAndStatusWidget(
    timeFlow: StateFlow<String>,
    dateFlow: StateFlow<String>,
    htopFlow: StateFlow<HtopSnapshot>,
    telemetry: TelemetryState,
    shizukuStatus: ShizukuStatus,
    onOpenDrawer: () -> Unit,
    onRequestShizuku: () -> Unit,
    onHomeSettings: () -> Unit
) {
    val timeText by timeFlow.collectAsState()
    val dateText by dateFlow.collectAsState()
    val htop by htopFlow.collectAsState()

    VaultCard(accentColor = NeonCyan) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = timeText.ifEmpty { "--:--:--" },
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 30.sp
                )
                Text(
                    text = "$dateText  •  Up ${htop.uptimeText}",
                    color = NeonCyan,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }

            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = telemetry.osText,
                    color = Color(0xFFB0BEC5),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = telemetry.cpuText,
                    color = Color(0xFF78909C),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatusChip(
                label = if (telemetry.isRootAvailable) "ROOT: OK" else "ROOT: OFF",
                color = if (telemetry.isRootAvailable) MatrixGreen else Color(0xFF78909C)
            )
            StatusChip(
                label = when (shizukuStatus) {
                    ShizukuStatus.CONNECTED -> "SHIZUKU: ADB"
                    ShizukuStatus.NEED_PERMISSION -> "SHIZUKU: GRANT"
                    ShizukuStatus.UNAVAILABLE -> "SHIZUKU: OFF"
                },
                color = when (shizukuStatus) {
                    ShizukuStatus.CONNECTED -> AdbAmber
                    ShizukuStatus.NEED_PERMISSION -> VmOrange
                    ShizukuStatus.UNAVAILABLE -> Color(0xFF78909C)
                },
                onClick = if (shizukuStatus == ShizukuStatus.NEED_PERMISSION) onRequestShizuku else null
            )
            StatusChip(
                label = if (telemetry.isDebianInstalled) "DEBIAN: READY" else "DEBIAN: NONE",
                color = if (telemetry.isDebianInstalled) DebianPink else Color(0xFF78909C)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("App Drawer", NeonCyan, onClick = onOpenDrawer)
            ActionChip("Default Launcher", MatrixGreen, onClick = onHomeSettings)
        }
    }
}

@Composable
private fun HtopMonitorWidget(
    telemetry: TelemetryState,
    htopFlow: StateFlow<HtopSnapshot>,
    onRefresh: () -> Unit,
    onLaunchFullHtop: () -> Unit,
    onLaunchBtop: () -> Unit
) {
    val htop by htopFlow.collectAsState()
    val ramFrac = if (telemetry.ramTotalMb > 0) {
        (telemetry.ramUsedMb.toFloat() / telemetry.ramTotalMb.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val swapFrac = if (htop.swapTotalMb > 0) {
        (htop.swapUsedMb.toFloat() / htop.swapTotalMb.toFloat()).coerceIn(0f, 1f)
    } else 0f

    VaultCard(accentColor = MatrixGreen) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "HTOP // SYSTEM MONITOR",
                    color = MatrixGreen,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = "Load: ${htop.loadAvg}  •  Tasks: ${htop.tasksText}",
                    color = Color(0xFF90A4AE),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Refresh htop",
                        tint = MatrixGreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
                ActionChip("htop", MatrixGreen, onClick = onLaunchFullHtop)
                if (telemetry.isDebianInstalled) {
                    ActionChip("btop", NeonCyan, onClick = onLaunchBtop)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Per-core CPU bars in 2 columns
        if (htop.cpuCores.isNotEmpty()) {
            val pairs = htop.cpuCores.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                pairs.forEachIndexed { rowIdx, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEachIndexed { colIdx, frac ->
                            val coreIdx = rowIdx * 2 + colIdx
                            HtopMeterBar(
                                label = String.format(Locale.US, "C%d", coreIdx),
                                fraction = frac,
                                valueText = String.format(Locale.US, "%3d%%", (frac * 100).toInt()),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        HtopMeterBar(
            label = "Mem",
            fraction = ramFrac,
            valueText = "${telemetry.ramUsedMb}/${telemetry.ramTotalMb}M",
            barColorOverride = NeonCyan
        )
        if (htop.swapTotalMb > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            HtopMeterBar(
                label = "Swp",
                fraction = swapFrac,
                valueText = "${htop.swapUsedMb}/${htop.swapTotalMb}M",
                barColorOverride = AdbAmber
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Process Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF14241B))
                .padding(horizontal = 6.dp, vertical = 3.dp)
        ) {
            Text("PID", color = MatrixGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, modifier = Modifier.width(46.dp))
            Text("USER", color = MatrixGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, modifier = Modifier.width(62.dp))
            Text("CPU%", color = MatrixGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, modifier = Modifier.width(40.dp))
            Text("MEM%", color = MatrixGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, modifier = Modifier.width(40.dp))
            Text("COMMAND", color = MatrixGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, modifier = Modifier.weight(1f))
        }

        if (htop.processes.isEmpty()) {
            Text(
                text = "Sampling process telemetry...",
                color = Color(0xFF78909C),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                modifier = Modifier.padding(vertical = 6.dp)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 2.dp)) {
                htop.processes.forEach { proc ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(proc.pid, color = Color(0xFFB0BEC5), fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, modifier = Modifier.width(46.dp), maxLines = 1)
                        Text(proc.user, color = NeonCyan, fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, modifier = Modifier.width(62.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(proc.cpuPct, color = AdbAmber, fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, modifier = Modifier.width(40.dp), maxLines = 1)
                        Text(proc.memPct, color = Color(0xFFCE93D8), fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, modifier = Modifier.width(40.dp), maxLines = 1)
                        Text(proc.command, color = Color(0xFFE6EDF3), fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun HtopMeterBar(
    label: String,
    fraction: Float,
    valueText: String,
    modifier: Modifier = Modifier,
    barColorOverride: Color? = null
) {
    val barColor = barColorOverride ?: when {
        fraction > 0.8f -> DebianPink
        fraction > 0.5f -> AdbAmber
        else -> MatrixGreen
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = NeonCyan,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 9.5.sp,
            modifier = Modifier.width(28.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF1A222C))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                    .background(barColor)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = valueText,
            color = Color(0xFFDCE4EC),
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp
        )
    }
}

@Composable
private fun WorkspaceManagerWidget(
    workspaces: List<WorkspaceInfo>,
    activeWorkspaceIndex: Int,
    onSelectWorkspace: (Int) -> Unit,
    onAddClick: () -> Unit,
    onRenameClick: (Int, WorkspaceInfo) -> Unit,
    onRemoveClick: (Int) -> Unit
) {
    VaultCard(accentColor = NeonCyan) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "WORKSPACES (${workspaces.size})",
                color = NeonCyan,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            ActionChip("+ Add Workspace", MatrixGreen, onClick = onAddClick)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            workspaces.forEachIndexed { idx, ws ->
                val isActive = idx == activeWorkspaceIndex
                val col = vaultModeColor(ws.mode)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isActive) col.copy(alpha = 0.14f) else SubCardBg)
                        .border(
                            1.dp,
                            if (isActive) col.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f),
                            RoundedCornerShape(8.dp)
                        )
                        .clickable { onSelectWorkspace(idx) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ws.label,
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = ws.mode.name,
                        color = col,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    IconButton(
                        onClick = { onRenameClick(idx, ws) },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Rename",
                            tint = NeonCyan,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (workspaces.size > 1) {
                        IconButton(
                            onClick = { onRemoveClick(idx) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Remove",
                                tint = Color(0xFFFF5252),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebianIdentityWidget(
    telemetry: TelemetryState,
    identity: DebianIdentityInfo,
    onOpenSetupWizard: () -> Unit,
    onInstallDebian: () -> Unit,
    onRemountDebian: () -> Unit,
    onSetupGui: () -> Unit,
    onAddUserClick: () -> Unit,
    onRenameUserClick: () -> Unit,
    onSetDefaultUser: (String) -> Unit
) {
    VaultCard(accentColor = DebianPink) {
        Text(
            text = "LINUX IDENTITY & USER SETTINGS",
            color = DebianPink,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(6.dp))

        if (!telemetry.isRootAvailable) {
            Text(
                text = "Root access is required to install or configure Debian Trixie chroot.",
                color = Color(0xFF90A4AE),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp
            )
        } else if (!telemetry.isDebianInstalled) {
            Text(
                text = "Debian Trixie ARM64 chroot is not installed yet.",
                color = Color(0xFFB0BEC5),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            ActionChip("Install Debian Trixie", DebianPink, onClick = onInstallDebian)
        } else {
            Text(
                text = "Hostname: ${identity.hostname}  •  Default: ${identity.defaultUser}",
                color = Color(0xFFE6EDF3),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(6.dp))

            // Switch Default User Pills
            Text(
                text = "Active Login User (tap to switch):",
                color = Color(0xFF90A4AE),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val allAccounts = (listOf("root") + identity.users).distinct()
                allAccounts.forEach { acc ->
                    val active = acc == identity.defaultUser
                    VaultPill(
                        label = acc,
                        color = if (acc == "root") MatrixGreen else DebianPink,
                        active = active
                    ) {
                        if (!active) onSetDefaultUser(acc)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionChip("Reconfigure Setup", DebianPink, onClick = onOpenSetupWizard)
                ActionChip("+ Add User", MatrixGreen, onClick = onAddUserClick)
                if (identity.users.isNotEmpty()) {
                    ActionChip("Rename User", NeonCyan, onClick = onRenameUserClick)
                }
                ActionChip("Remount Chroot", AdbAmber, onClick = onRemountDebian)
                ActionChip("Install X11 GUI", Color(0xFFCE93D8), onClick = onSetupGui)
            }
        }
    }
}

@Composable
private fun VmAndServicesWidget(
    isDebianInstalled: Boolean,
    enabledServices: List<String>,
    runningServices: List<String>,
    onToggleService: (String, String) -> Unit,
    onAddCustomService: () -> Unit
) {
    VaultCard(accentColor = VmOrange) {
        Text(
            text = "DEBIAN APP SERVICES",
            color = VmOrange,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )

        if (isDebianInstalled) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Apache/MariaDB/SSH/Cron • app reload autostart",
                    color = Color(0xFF90A4AE),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp
                )
                ActionChip("Service Control", NeonCyan, onClick = onAddCustomService)
            }
            Spacer(modifier = Modifier.height(6.dp))

            val quickServices = (enabledServices + listOf("apache2", "mariadb", "ssh", "cron")).distinct()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickServices.forEach { svc ->
                    val enabled = enabledServices.contains(svc)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(SubCardBg)
                            .border(
                                1.dp,
                                if (enabled) MatrixGreen.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = svc,
                            color = if (enabled) MatrixGreen else Color.LightGray,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                        Text(
                            text = if (runningServices.contains(svc)) "RUN" else "OFF",
                            color = if (runningServices.contains(svc)) MatrixGreen else Color.Gray,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp
                        )
                        Text(
                            text = "▶",
                            color = MatrixGreen,
                            fontSize = 10.sp,
                            modifier = Modifier.clickable { onToggleService(svc, "start") }
                        )
                        Text(
                            text = "■",
                            color = Color(0xFFFF5252),
                            fontSize = 10.sp,
                            modifier = Modifier.clickable { onToggleService(svc, "stop") }
                        )
                        Text(
                            text = if (enabled) "AUTO✓" else "+AUTO",
                            color = if (enabled) NeonCyan else Color.Gray,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            modifier = Modifier.clickable {
                                onToggleService(svc, if (enabled) "disable" else "enable")
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverToolsWidget(
    telemetry: TelemetryState,
    linuxApps: List<LinuxAppInfo>,
    androidApps: List<AppInfo>,
    onRunInTerminal: (String, Boolean) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenHomeSettings: () -> Unit,
    onLaunchLinuxApp: (LinuxAppInfo) -> Unit,
    onLaunchAndroidApp: (AppInfo) -> Unit
) {
    VaultCard(accentColor = AdbAmber) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DISCOVER // TOOLS & SHORTCUTS",
                color = AdbAmber,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            ActionChip("All Apps →", NeonCyan, onClick = onOpenDrawer)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (telemetry.isDebianInstalled) {
                ActionChip("apt update & upgrade", DebianPink) {
                    onRunInTerminal("sudo apt update && sudo apt upgrade -y", true)
                }
                ActionChip("LAMPP Start", MatrixGreen) {
                    onRunInTerminal("sudo lampp start", true)
                }
                ActionChip("Setup LAMPP", VmOrange) {
                    onRunInTerminal("sudo setup-lampp", true)
                }
                ActionChip("neofetch", NeonCyan) {
                    onRunInTerminal("neofetch || uname -a", true)
                }
            } else {
                ActionChip("uname -a", NeonCyan) {
                    onRunInTerminal("uname -a && id", false)
                }
            }
            ActionChip("Home Launcher", AdbAmber, onClick = onOpenHomeSettings)
        }

        if (linuxApps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Linux Apps (${linuxApps.size})",
                color = DebianPink,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(linuxApps.take(12), key = { "v_lnx_${it.id}" }) { app ->
                    Column(
                        modifier = Modifier
                            .width(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SubCardBg)
                            .clickable { onLaunchLinuxApp(app) }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (app.icon != null) {
                            Image(bitmap = app.icon, contentDescription = app.name, modifier = Modifier.size(34.dp))
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF23111A)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(app.name.take(2).uppercase(), color = DebianPink, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(app.name, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (androidApps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Android Apps (${androidApps.size})",
                color = MatrixGreen,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(androidApps.take(14), key = { "v_and_${it.packageName}" }) { app ->
                    Column(
                        modifier = Modifier
                            .width(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SubCardBg)
                            .clickable { onLaunchAndroidApp(app) }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (app.icon != null) {
                            Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(34.dp))
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1F2933)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(app.label.take(1).uppercase(), color = MatrixGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(app.label, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultCard(
    accentColor: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .border(1.dp, accentColor.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        content()
    }
}

@Composable
private fun VaultPill(
    label: String,
    color: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) color.copy(alpha = 0.22f) else SubCardBg)
            .border(1.dp, if (active) color else Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (active) color else Color(0xFFB0BEC5),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun StatusChip(
    label: String,
    color: Color,
    onClick: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = color,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp
        )
    }
}

@Composable
private fun ActionChip(
    label: String,
    color: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(SubCardBg)
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = color,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp
        )
    }
}

@Composable
private fun AddWorkspaceDialog(
    telemetry: TelemetryState,
    shizukuStatus: ShizukuStatus,
    onDismiss: () -> Unit,
    onConfirm: (ShellMode, String?) -> Unit
) {
    val availableModes = buildList {
        if (telemetry.isRootAvailable && telemetry.isDebianInstalled) add(ShellMode.DEBIAN)
        if (telemetry.isRootAvailable) add(ShellMode.ANDROID_ROOT)
        if (shizukuStatus == ShizukuStatus.CONNECTED) add(ShellMode.SHIZUKU_ADB)
        add(ShellMode.ANDROID_USER)
    }
    var selectedMode by remember { mutableStateOf(availableModes.first()) }
    var customName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E131A),
        title = {
            Text("ADD WORKSPACE", color = MatrixGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VaultInputField("Name (optional)", customName, { customName = it }, placeholder = "e.g. Dev, Server")
                Text("Shell Mode", color = NeonCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.5.sp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    availableModes.forEach { mode ->
                        val col = vaultModeColor(mode)
                        val active = selectedMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) col.copy(alpha = 0.18f) else SubCardBg)
                                .border(1.dp, if (active) col else Color.White.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                                .clickable { selectedMode = mode }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(mode.name, color = if (active) col else Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            ActionChip("CREATE", MatrixGreen) {
                onConfirm(selectedMode, customName.ifBlank { null })
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.Gray, fontFamily = FontFamily.Monospace)
            }
        }
    )
}

@Composable
private fun RenameTextDialog(
    title: String,
    accent: Color,
    label: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E131A),
        title = {
            Text(title, color = accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        },
        text = {
            VaultInputField(label, text, { text = it })
        },
        confirmButton = {
            ActionChip("SAVE", accent) {
                if (text.isNotBlank()) onConfirm(text)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.Gray, fontFamily = FontFamily.Monospace)
            }
        }
    )
}

@Composable
private fun AddLinuxUserDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, Boolean) -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var setDefault by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E131A),
        title = {
            Text("ADD LINUX USER", color = MatrixGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VaultInputField("Username (a-z, 0-9, _-)", username, { username = it }, placeholder = "developer")
                VaultInputField("Password", password, { password = it }, isPassword = true, placeholder = "optional")
                Text(
                    "Blank password: sudo is passwordless. If set, sudo asks for this password.",
                    color = Color(0xFF8B99A8),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { setDefault = !setDefault }
                ) {
                    Checkbox(
                        checked = setDefault,
                        onCheckedChange = { setDefault = it },
                        colors = CheckboxDefaults.colors(checkedColor = MatrixGreen)
                    )
                    Text("Set as default terminal user", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            ActionChip("ADD USER", MatrixGreen) {
                if (username.isNotBlank()) onConfirm(username, password, setDefault)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.Gray, fontFamily = FontFamily.Monospace)
            }
        }
    )
}

@Composable
private fun RenameLinuxUserDialog(
    users: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var selectedOld by remember(users) { mutableStateOf(users.firstOrNull().orEmpty()) }
    var newUsername by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E131A),
        title = {
            Text("RENAME LINUX USER", color = NeonCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Select User", color = NeonCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.5.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    users.forEach { u ->
                        VaultPill(u, DebianPink, active = selectedOld == u) {
                            selectedOld = u
                        }
                    }
                }
                VaultInputField("New Username", newUsername, { newUsername = it }, placeholder = "new_username")
            }
        },
        confirmButton = {
            ActionChip("RENAME", NeonCyan) {
                if (selectedOld.isNotBlank() && newUsername.isNotBlank()) {
                    onConfirm(selectedOld, newUsername)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.Gray, fontFamily = FontFamily.Monospace)
            }
        }
    )
}

@Composable
private fun CustomServiceDialog(
    onDismiss: () -> Unit,
    onAction: (String, String) -> Unit
) {
    var serviceName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E131A),
        title = {
            Text("SERVICE CONTROL", color = VmOrange, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VaultInputField("Service Name", serviceName, { serviceName = it }, placeholder = "e.g. apache2, mariadb, ssh")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    ActionChip("Start", MatrixGreen) { if (serviceName.isNotBlank()) onAction(serviceName, "start") }
                    ActionChip("Stop", Color(0xFFFF5252)) { if (serviceName.isNotBlank()) onAction(serviceName, "stop") }
                    ActionChip("Enable", NeonCyan) { if (serviceName.isNotBlank()) onAction(serviceName, "enable") }
                    ActionChip("Disable", AdbAmber) { if (serviceName.isNotBlank()) onAction(serviceName, "disable") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color.Gray, fontFamily = FontFamily.Monospace)
            }
        }
    )
}

@Composable
private fun VaultInputField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    isPassword: Boolean = false,
    placeholder: String = ""
) {
    Column {
        Text(
            text = label,
            color = NeonCyan,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            cursorBrush = SolidColor(MatrixGreen),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 13.sp),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, color = Color.Gray, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                    inner()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(SubCardBg)
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

private fun vaultModeColor(mode: ShellMode): Color = when (mode) {
    ShellMode.DEBIAN -> DebianPink
    ShellMode.ANDROID_ROOT -> MatrixGreen
    ShellMode.SHIZUKU_ADB -> AdbAmber
    ShellMode.ANDROID_USER -> NeonCyan
}
