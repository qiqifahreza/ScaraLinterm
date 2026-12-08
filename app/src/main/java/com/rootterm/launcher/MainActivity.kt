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
                val debianIdentity by viewModel.debianIdentity.collectAsState()
                val shizukuStatus by viewModel.shizukuStatus.collectAsState()
                val activeWindows by viewModel.activeLinuxWindows.collectAsState()
                val windowPreviews by viewModel.windowPreviews.collectAsState()
                val linuxApps by viewModel.filteredLinuxApps.collectAsState()
                val androidApps by viewModel.filteredAndroidApps.collectAsState()
                val drawerSearchQuery by viewModel.drawerSearchQuery.collectAsState()
                val showDebianSetup by viewModel.showDebianSetup.collectAsState()
                val isSettingUpDebian by viewModel.isSettingUpDebian.collectAsState()

                BackHandler(enabled = true) {
                    when {
                        isDrawerOpen -> viewModel.closeDrawer()
                        isVaultOpen -> viewModel.closeVault()
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    TerminalHomeScreen(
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
                        onInstallDebian = viewModel::installDebianTrixie,
                        onWmClick = viewModel::handleWmButton,
                        onClear = viewModel::clearPtyScreen,
                        onDoubleTapLock = viewModel::lockScreen,
                        onTerminalViewportChanged = viewModel::updateTerminalViewport,
                        onOpenDrawer = viewModel::openDrawer
                    )

                    AppVaultScreen(
                        visible = isVaultOpen,
                        telemetry = telemetry,
                        timeFlow = viewModel.timeText,
                        dateFlow = viewModel.dateText,
                        htopFlow = viewModel.htopSnapshot,
                        debianIdentity = debianIdentity,
                        shizukuStatus = shizukuStatus,
                        workspaces = workspaces,
                        activeWorkspaceIndex = activeWorkspaceIndex,
                        linuxApps = linuxApps,
                        androidApps = androidApps,
                        onCloseVault = viewModel::closeVault,
                        onSelectWorkspace = viewModel::switchWorkspace,
                        onAddWorkspace = viewModel::addWorkspace,
                        onRenameWorkspace = viewModel::renameWorkspace,
                        onRemoveWorkspace = viewModel::removeWorkspace,
                        onOpenDebianSetup = viewModel::openDebianSetupWizard,
                        onInstallDebian = {
                            viewModel.closeVault()
                            viewModel.installDebianTrixie()
                        },
                        onRemountDebian = viewModel::remountDebian,
                        onSetupGui = {
                            viewModel.closeVault()
                            viewModel.setupGuiPackages()
                        },
                        onAddDebianUser = viewModel::addDebianUser,
                        onRenameDebianUser = viewModel::renameDebianUser,
                        onSetDefaultDebianUser = viewModel::setDefaultDebianUser,
                        onToggleService = viewModel::toggleDebianService,
                        onRequestShizuku = viewModel::requestShizukuPermission,
                        onRunInTerminal = viewModel::runCommandInTerminal,
                        onRefreshHtop = viewModel::refreshHtopNow,
                        onOpenDrawer = viewModel::openDrawer,
                        onLockScreen = viewModel::lockScreen,
                        onOpenSettings = viewModel::openAndroidSettings,
                        onLaunchLinuxApp = { app ->
                            viewModel.closeVault()
                            viewModel.launchLinuxApp(app)
                        },
                        onLaunchAndroidApp = { app ->
                            viewModel.closeVault()
                            viewModel.launchAppFromDrawer(app)
                        }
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
                        onAddWorkspace = { viewModel.addWorkspace() },
                        onOpenWindow = viewModel::openActiveLinuxWindow,
                        onCloseWindow = viewModel::closeLinuxWindow,
                        onRefresh = { viewModel.refreshApps(force = true) },
                        onClose = viewModel::closeDrawer,
                        onLinuxAppClick = viewModel::launchLinuxApp,
                        onAndroidAppClick = viewModel::launchAppFromDrawer,
                        onAppInfo = viewModel::openAppInfoFromDrawer,
                        onForceStop = viewModel::forceStopFromDrawer,
                        onFreeze = viewModel::freezeFromDrawer,
                        onUninstall = viewModel::uninstallFromDrawer
                    )

                    DebianSetupDialog(
                        visible = showDebianSetup,
                        isSubmitting = isSettingUpDebian,
                        initialHostname = debianIdentity.hostname,
                        initialUsername = if (debianIdentity.defaultUser != "root") {
                            debianIdentity.defaultUser
                        } else {
                            debianIdentity.users.firstOrNull() ?: "scara"
                        },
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
