package com.rootterm.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.rootterm.launcher.ui.AppDrawerSheet
import com.rootterm.launcher.ui.AppVaultScreen
import com.rootterm.launcher.ui.DebianSetupDialog
import com.rootterm.launcher.ui.LauncherViewModel
import com.rootterm.launcher.ui.TerminalHomeScreen

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val telemetry by viewModel.telemetry.collectAsState()
                val workspaces by viewModel.workspaces.collectAsState()
                val workspacePreviews by viewModel.workspacePreviews.collectAsState()
                val activeWorkspaceIndex by viewModel.activeWorkspaceIndex.collectAsState()
                val activeSession by viewModel.activeSession.collectAsState()
                val screenUpdateTick by viewModel.screenUpdateTick.collectAsState()
                val ctrlActive by viewModel.ctrlActive.collectAsState()
                val altActive by viewModel.altActive.collectAsState()
                val fnActive by viewModel.fnActive.collectAsState()
                val isDrawerOpen by viewModel.isDrawerOpen.collectAsState()
                val isVaultOpen by viewModel.isVaultOpen.collectAsState()
                val activeWindows by viewModel.activeLinuxWindows.collectAsState()
                val windowPreviews by viewModel.windowPreviews.collectAsState()
                val linuxApps by viewModel.filteredLinuxApps.collectAsState()
                val androidApps by viewModel.filteredAndroidApps.collectAsState()
                val drawerSearchQuery by viewModel.drawerSearchQuery.collectAsState()
                val showDebianSetup by viewModel.showDebianSetup.collectAsState()
                val isSettingUpDebian by viewModel.isSettingUpDebian.collectAsState()
                val shizukuStatus by viewModel.shizukuManager.status.collectAsState()
                val snapSupport by viewModel.snapSupport.collectAsState()
                val isGuiInstalled by viewModel.isGuiInstalled.collectAsState()
                val isLamppInstalled by viewModel.isLamppInstalled.collectAsState()
                val serviceRunningMap by viewModel.serviceRunningMap.collectAsState()
                val serviceAutostartMap by viewModel.serviceAutostartMap.collectAsState()
                val operationState by viewModel.operationState.collectAsState()
                if (operationState.isRunning) {
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        window.addFlags(flag)
                        onDispose { window.clearFlags(flag) }
                    }
                }
                val processSnapshot by viewModel.processSnapshot.collectAsState()

                BackHandler(enabled = true) {
                    when {
                        isVaultOpen -> viewModel.closeVault()
                        isDrawerOpen -> viewModel.closeDrawer()
                    }
                }

                val installing by viewModel.showInstaller.collectAsState()
                if (installing) {
                    com.rootterm.launcher.ui.LinuxInstaller(operationState, viewModel::startInstall, viewModel::leaveInstaller)
                } else Box(modifier = Modifier.fillMaxSize()) {
                    val kitty by viewModel.embeddedKitty.collectAsState()
                    val choices by viewModel.terminalChoices.collectAsState()
                    val terminal by viewModel.homeTerminal.collectAsState()
                    TerminalHomeScreen(
                        kitty = kitty?.takeIf { workspaces.getOrNull(activeWorkspaceIndex)?.id == 1 },
                        resizeKitty = viewModel::resizeKitty,
                        disconnected = viewModel::kittyDisconnected,
                        telemetry = telemetry,
                        timeFlow = viewModel.timeText,
                        workspaces = workspaces,
                        activeWorkspaceIndex = activeWorkspaceIndex,
                        activeSession = activeSession,
                        screenUpdateTick = screenUpdateTick,
                        ctrlActive = ctrlActive,
                        altActive = altActive,
                        fnActive = fnActive,
                        onSelectWorkspace = viewModel::switchWorkspace,
                        onPrevWorkspace = viewModel::prevWorkspace,
                        onNextWorkspace = viewModel::nextWorkspace,
                        onToggleCtrl = viewModel::toggleCtrl,
                        onToggleAlt = viewModel::toggleAlt,
                        onToggleFn = viewModel::toggleFn,
                        onResetModifiers = viewModel::resetModifiers,
                        onSendRaw = viewModel::sendRawToPty,
                        onCycleMode = viewModel::cycleShellMode,
                        onWmClick = viewModel::handleWmButton,
                        onClear = viewModel::clearPtyScreen,
                        onDoubleTapLock = viewModel::lockScreen,
                        onTerminalViewportChanged = viewModel::updateTerminalViewport,
                        onOpenDrawer = viewModel::openDrawer
                    )

                    AppDrawerSheet(
                        visible = isDrawerOpen,
                        workspaces = workspaces,
                        workspacePreviews = workspacePreviews,
                        activeWorkspaceIndex = activeWorkspaceIndex,
                        activeWindows = activeWindows,
                        windowPreviews = windowPreviews,
                        linuxApps = linuxApps,
                        androidApps = androidApps,
                        searchQuery = drawerSearchQuery,
                        onSearchChange = viewModel::onDrawerSearchChange,
                        onScrollingChange = viewModel::setDrawerScrolling,
                        onSelectWorkspace = viewModel::switchWorkspace,
                        onCloseWorkspace = viewModel::closeWorkspace,
                        onAddWorkspace = viewModel::addWorkspace,
                        onOpenWindow = viewModel::openActiveLinuxWindow,
                        onCloseWindow = viewModel::closeLinuxWindow,
                        onOpenVault = viewModel::openVault,
                        onRefresh = { viewModel.refreshApps(force = true) },
                        onClose = viewModel::closeDrawer,
                        onLinuxAppClick = viewModel::launchLinuxApp,
                        onAndroidAppClick = viewModel::launchAppFromDrawer,
                        onAppInfo = viewModel::openAppInfoFromDrawer,
                        onForceStop = viewModel::forceStopFromDrawer,
                        onFreeze = viewModel::freezeFromDrawer,
                        onUninstall = viewModel::uninstallFromDrawer
                    )

                    AppVaultScreen(
                        choices = choices,
                        terminal = terminal,
                        selectTerminal = { viewModel.selectTerminal(it) },
                        visible = isVaultOpen,
                        isArm64 = viewModel.isArm64Device(),
                        telemetry = telemetry,
                        shizukuStatus = shizukuStatus,
                        isGuiInstalled = isGuiInstalled,
                        snapSupport = snapSupport,
                        isLamppInstalled = isLamppInstalled,
                        serviceRunningMap = serviceRunningMap,
                        serviceAutostartMap = serviceAutostartMap,
                        operationState = operationState,
                        processLines = processSnapshot,
                        onClose = viewModel::closeVault,
                        onNextWorkspace = viewModel::nextWorkspace,
                        onRefresh = viewModel::refreshVaultStatus,
                        onRequestShizuku = { viewModel.shizukuManager.requestPermission() },
                        onInstallDebian = viewModel::installDebianTrixie,
                        onRemoveDebian = viewModel::removeDebianAndUninstall,
                        onOpenIdentitySetup = viewModel::openIdentitySetupDialog,
                        onSetupSystemd = viewModel::setupSystemd,
                        onSetupGui = viewModel::setupGuiPackages,
                        onSetupLampp = viewModel::setupLamppStack,
                        onServiceAction = viewModel::controlService,
                        onToggleAutostart = viewModel::toggleServiceAutostart,
                        onClearOperationLog = viewModel::clearOperationLog
                    )

                    DebianSetupDialog(
                        visible = showDebianSetup,
                        isSubmitting = isSettingUpDebian,
                        onDismiss = viewModel::dismissDebianSetup,
                        onSubmit = viewModel::submitDebianSetup
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshTelemetryAndShizuku()
        viewModel.refreshApps(force = false)
    }
}
