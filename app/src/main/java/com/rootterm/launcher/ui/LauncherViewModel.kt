package com.rootterm.launcher.ui

import android.app.ActivityManager
import android.app.Application
import androidx.core.content.edit
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rootterm.launcher.LinuxAppActivity
import com.rootterm.launcher.data.ActiveLinuxWindow
import com.rootterm.launcher.data.AppInfo
import com.rootterm.launcher.data.AppRepository
import com.rootterm.launcher.data.LinuxAppInfo
import com.rootterm.launcher.data.LinuxWindowRegistry
import com.rootterm.launcher.data.ServiceAutostartDatabase
import com.rootterm.launcher.shell.AndroidBridgeServer
import com.rootterm.launcher.shell.DebianChrootManager
import com.rootterm.launcher.shell.InstallProfile
import com.rootterm.launcher.shell.ShellManager
import com.rootterm.launcher.shell.ShellMode
import com.rootterm.launcher.shell.ShizukuManager
import com.rootterm.launcher.shell.ShizukuStatus
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal const val VAULT_INDEX = -1

@Immutable
data class WorkspaceInfo(
    val id: Int,
    val defaultLabel: String,
    val label: String,
    val mode: ShellMode
)

@Immutable
data class OperationState(
    val isRunning: Boolean = false,
    val title: String = "",
    val logs: List<String> = emptyList(),
    val isSuccess: Boolean? = null
)

@Immutable
data class TelemetryState(
    val isRootAvailable: Boolean = false,
    val shellMode: ShellMode = ShellMode.ANDROID_USER,
    val isDebianInstalled: Boolean = false,
    val kernelVersion: String = System.getProperty("os.version") ?: "Linux",
    val osText: String = "Android ${Build.VERSION.RELEASE}",
    val cpuText: String = "",
    val gpuText: String = "Detecting...",
    val ramUsedMb: Long = 0,
    val ramTotalMb: Long = 0,
    val storageUsedGb: Double = 0.0,
    val storageTotalGb: Double = 0.0,
    val shellText: String = "sh",
    val accessText: String = "shell"
)

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val appRepository = AppRepository(application)
    private val serviceDb = ServiceAutostartDatabase(application)
    private val shellManager = ShellManager()
    private val debianManager = DebianChrootManager(application)
    val shizukuManager = ShizukuManager(application)

    private val workspaceSessions = mutableListOf<TerminalSession>()
    private val _workspaces = MutableStateFlow<List<WorkspaceInfo>>(emptyList())
    val workspaces: StateFlow<List<WorkspaceInfo>> = _workspaces.asStateFlow()

    private val _activeWorkspaceIndex = MutableStateFlow(0)


    private val _activeSession = MutableStateFlow<TerminalSession?>(null)
    val activeSession: StateFlow<TerminalSession?> = _activeSession.asStateFlow()

    private val _screenUpdateTick = MutableStateFlow(0L)
    val screenUpdateTick: StateFlow<Long> = _screenUpdateTick.asStateFlow()
    private val frameUpdatePending = AtomicBoolean(false)
    private val previewUpdatePending = AtomicBoolean(false)

    private val _ctrlActive = MutableStateFlow(false)
    val ctrlActive: StateFlow<Boolean> = _ctrlActive.asStateFlow()

    private val _altActive = MutableStateFlow(false)
    val altActive: StateFlow<Boolean> = _altActive.asStateFlow()

    private val _fnActive = MutableStateFlow(false)
    val fnActive: StateFlow<Boolean> = _fnActive.asStateFlow()

    private val _isDrawerOpen = MutableStateFlow(false)
    val isDrawerOpen: StateFlow<Boolean> = _isDrawerOpen.asStateFlow()

    private val _isVaultOpen = MutableStateFlow(false)
    val isVaultOpen: StateFlow<Boolean> = _isVaultOpen.asStateFlow()
    // Keep the PTY index intact while the virtual workspace is visible.
    val activeWorkspaceIndex = combine(_activeWorkspaceIndex, isVaultOpen) { terminal, vault ->
        if (vault) VAULT_INDEX else terminal
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private val _showDebianSetup = MutableStateFlow(false)
    val showDebianSetup: StateFlow<Boolean> = _showDebianSetup.asStateFlow()

    private val _isSettingUpDebian = MutableStateFlow(false)
    val isSettingUpDebian: StateFlow<Boolean> = _isSettingUpDebian.asStateFlow()

    private val _drawerSearchQuery = MutableStateFlow("")
    val drawerSearchQuery: StateFlow<String> = _drawerSearchQuery.asStateFlow()

    private val _timeText = MutableStateFlow("")
    val timeText: StateFlow<String> = _timeText.asStateFlow()

    val activeLinuxWindows: StateFlow<List<ActiveLinuxWindow>> = LinuxWindowRegistry.activeWindows
        .map { windows -> windows.filterNot { it.desktopPath == "home:kitty" } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val windowPreviews: StateFlow<Map<Int, ImageBitmap>> = LinuxWindowRegistry.windowPreviews

    private val previewHelper = TerminalPreviewHelper(application)
    private var termViewportW = 0
    private var termViewportH = 0
    @Volatile
    private var isDrawerScrolling = false

    private val _workspacePreviews = MutableStateFlow<Map<Int, ImageBitmap>>(emptyMap())
    val workspacePreviews: StateFlow<Map<Int, ImageBitmap>> = _workspacePreviews.asStateFlow()

    private val _snapSupport = MutableStateFlow<List<String>>(emptyList())
    val snapSupport = _snapSupport.asStateFlow()

    private val _isGuiInstalled = MutableStateFlow(false)
    val isGuiInstalled: StateFlow<Boolean> = _isGuiInstalled.asStateFlow()

    private val _isLamppInstalled = MutableStateFlow(false)
    val isLamppInstalled: StateFlow<Boolean> = _isLamppInstalled.asStateFlow()

    private val _serviceRunningMap = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val serviceRunningMap: StateFlow<Map<String, Boolean>> = _serviceRunningMap.asStateFlow()

    private val _serviceAutostartMap = MutableStateFlow(serviceDb.getAllStates())
    val serviceAutostartMap: StateFlow<Map<String, Boolean>> = _serviceAutostartMap.asStateFlow()

    private val _operationState = MutableStateFlow(OperationState())
    val operationState: StateFlow<OperationState> = _operationState.asStateFlow()

    private val _processSnapshot = MutableStateFlow<List<String>>(emptyList())
    val processSnapshot: StateFlow<List<String>> = _processSnapshot.asStateFlow()

    private val _androidApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val filteredAndroidApps: StateFlow<List<AppInfo>> =
        combine(_androidApps, _drawerSearchQuery) { apps, query ->
            val q = query.trim().lowercase()
            if (q.isEmpty()) apps
            else apps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _linuxApps = MutableStateFlow<List<LinuxAppInfo>>(emptyList())
    val filteredLinuxApps: StateFlow<List<LinuxAppInfo>> =
        combine(_linuxApps, _drawerSearchQuery) { apps, query ->
            val q = query.trim().lowercase()
            if (q.isEmpty()) apps
            else apps.filter {
                it.name.lowercase().contains(q) || it.execCommand.lowercase().contains(q)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _telemetry = MutableStateFlow(
        TelemetryState(
            cpuText = detectCpuInfo(),
            kernelVersion = System.getProperty("os.version") ?: "Linux"
        )
    )
    val telemetry: StateFlow<TelemetryState> = _telemetry.asStateFlow()

    private var lastAppRefreshTime = 0L
    private var hostOsName = "Android ${Build.VERSION.RELEASE}"

    private val bridgeServer: AndroidBridgeServer = AndroidBridgeServer(
        scope = viewModelScope,
        shizukuManager = shizukuManager,
        serviceDb = serviceDb,
        onTryLaunchApp = { query -> tryLaunchAppByQuery(query) },
        onOpenDrawer = { openDrawer() },
        onMonitor = { appendWorkspace(ShellMode.DEBIAN, monitor = it) },
        onGuiArgs = { name, command ->
            launchLinuxAppInOwnWindow(name, command, "argv:$name")
        },
        onOpenDesktop = { cmd -> launchQuickGui(cmd) },
        onSetupGui = { setupGuiPackages() },
        onServicesChanged = { _serviceAutostartMap.value = serviceDb.getAllStates() },
        onRefreshEnvironment = {
            runBlocking {
                debianManager.ensureMountedAndConfigured(bridgeServer.sessionToken, force = true)
                refreshApps(force = true)
                refreshTelemetryAndShizuku()
            }
            "[OK] Environment, apps, and telemetry refreshed."
        },
        onLockOrSleep = {
            runBlocking { shellManager.sleepScreen(shizukuManager) }
        },
        onHostReboot = { target ->
            runBlocking {
                debianManager.stopAllDisplays()
                debianManager.stopAllManagedServices()
                shellManager.rebootHost(target)
            }
        },
        onHostShutdown = {
            runBlocking {
                debianManager.stopAllDisplays()
                debianManager.stopAllManagedServices()
                shellManager.shutdownHost()
            }
        }
    )

    private val monitorOrigins = mutableMapOf<TerminalSession, TerminalSession>()

    private val sessionClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
            if (changedSession === _activeSession.value) {
                scheduleTerminalFrameUpdate()
            }
            if (_isDrawerOpen.value && !isDrawerScrolling) {
                scheduleSingleWorkspacePreview(changedSession)
            }
            checkAndroidShellRunningCmd(changedSession)
        }

        override fun onTitleChanged(changedSession: TerminalSession) {
            val rawTitle = changedSession.title ?: return
            val idx = workspaceSessions.indexOfFirst { it === changedSession }
            if (idx == -1) return
            val list = _workspaces.value.toMutableList()
            val cur = list[idx]
            val nextLabel = when {
                rawTitle == "__RT_IDLE__" -> cur.defaultLabel
                rawTitle.startsWith("__RT_CMD__:") -> {
                    rawTitle.removePrefix("__RT_CMD__:").trim().take(14).ifEmpty { cur.defaultLabel }
                }
                // Abaikan judul otomatis Oh-My-Zsh/Bash berupa user@host atau path direktori
                rawTitle.contains("@") || rawTitle.contains(":/") || rawTitle.startsWith("/") || rawTitle.startsWith("~") -> {
                    cur.defaultLabel
                }
                else -> rawTitle.trim().take(14).ifEmpty { cur.defaultLabel }
            }
            if (cur.label != nextLabel) {
                list[idx] = cur.copy(label = nextLabel)
                _workspaces.value = list
            }
        }

        override fun onSessionFinished(finishedSession: TerminalSession) {
            val index = workspaceSessions.indexOf(finishedSession)
            val origin = monitorOrigins.remove(finishedSession)
            if (origin != null && index >= 0 && workspaceSessions.size > 1) {
                val restore = finishedSession === _activeSession.value && !_isVaultOpen.value
                closeWorkspace(index)
                val previous = workspaceSessions.indexOf(origin)
                if (restore && previous >= 0) switchWorkspace(previous)
                return
            }
            if (index >= 0) {
                val list = _workspaces.value.toMutableList()
                list[index] = list[index].copy(label = "Exited · restart")
                _workspaces.value = list
            }
            if (finishedSession === _activeSession.value) {
                scheduleTerminalFrameUpdate()
            }
        }

        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
            if (text.isNullOrEmpty()) return
            val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Scara Linterm", text))
        }

        override fun onPasteTextFromClipboard(session: TerminalSession?) {
            val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(getApplication())?.toString()
            if (!text.isNullOrEmpty()) session?.write(text)
        }

        override fun onBell(session: TerminalSession) {}

        override fun onColorsChanged(session: TerminalSession) {
            if (session === _activeSession.value) {
                scheduleTerminalFrameUpdate()
            }
        }

        override fun onTerminalCursorStateChange(state: Boolean) {}
        override fun getTerminalCursorStyle(): Int = TerminalEmulator.DEFAULT_TERMINAL_CURSOR_STYLE
        override fun logError(tag: String?, message: String?) {}
        override fun logWarn(tag: String?, message: String?) {}
        override fun logInfo(tag: String?, message: String?) {}
        override fun logDebug(tag: String?, message: String?) {}
        override fun logVerbose(tag: String?, message: String?) {}
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
        override fun logStackTrace(tag: String?, e: Exception?) {}
    }

    init {
        shizukuManager.register()
        bridgeServer.start()
        loadGpuInfo()
        initializeEnvironment()
        refreshApps(force = true)
        startTelemetryLoop()
        startPreviewRefreshLoop()
    }

    override fun onCleared() {
        shizukuManager.unregister()
        bridgeServer.stop()
        workspaceSessions.forEach { it.finishIfRunning() }
    }

    // UX-02: Gabungkan pembaruan terminal agar tidak memicu recomposition berlebih saat burst output
    private fun scheduleTerminalFrameUpdate() {
        if (frameUpdatePending.compareAndSet(false, true)) {
            viewModelScope.launch {
                frameUpdatePending.set(false)
                _screenUpdateTick.value = _screenUpdateTick.value + 1
            }
        }
    }

    private fun detectCpuInfo(): String {
        val soc = if (Build.SOC_MODEL != Build.UNKNOWN && Build.SOC_MODEL.isNotBlank()) Build.SOC_MODEL else Build.HARDWARE
        val cores = Runtime.getRuntime().availableProcessors()
        return "$soc (${cores}c)"
    }

    private fun loadGpuInfo() {
        viewModelScope.launch {
            val gpu = withContext(Dispatchers.IO) { detectGpuRenderer() }
            _telemetry.value = _telemetry.value.copy(gpuText = gpu)
        }
    }

    private fun detectGpuRenderer(): String {
        return try {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return Build.HARDWARE
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return Build.HARDWARE

            val configAttrib = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            EGL14.eglChooseConfig(display, configAttrib, 0, configs, 0, 1, numConfig, 0)
            val config = configs[0] ?: run {
                EGL14.eglTerminate(display)
                return Build.HARDWARE
            }

            val surfaceAttrib = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            val surface = EGL14.eglCreatePbufferSurface(display, config, surfaceAttrib, 0)
            val ctxAttrib = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            val context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttrib, 0)

            EGL14.eglMakeCurrent(display, surface, surface, context)
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER)?.trim()

            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)

            renderer?.takeIf { it.isNotEmpty() } ?: Build.HARDWARE
        } catch (_: Exception) {
            Build.HARDWARE
        }
    }

    private fun initializeEnvironment() {
        viewModelScope.launch {
            hostOsName = shellManager.detectHostOsName()
            val hasRoot = shellManager.checkRootAvailable()
            if (!hasRoot) {
                shizukuManager.refreshState()
                val mode = if (shizukuManager.isConnected()) ShellMode.SHIZUKU_ADB else ShellMode.ANDROID_USER
                initInitialWorkspaces(hasRoot = false, debianInstalled = false, defaultMode = mode)
                return@launch
            }

            val installed = debianManager.isInstalled()
            if (installed) {
                val (mounted, reason) = debianManager.ensureMountedAndConfigured(bridgeServer.sessionToken)
                if (!mounted) _operationState.value = OperationState(
                    title = "Debian startup", logs = listOf(reason), isSuccess = false
                )
                val targetMode = if (mounted) ShellMode.DEBIAN else ShellMode.ANDROID_ROOT
                initInitialWorkspaces(hasRoot = true, debianInstalled = true, defaultMode = targetMode)
                if (mounted) {
                    if (!debianManager.isIdentityConfigured()) {
                        _showDebianSetup.value = true
                    }
                    // FR-09 / AC-10: Start enabled allowlist services from SQLite on launcher init
                    debianManager.startAutostartServices(serviceDb.getEnabledServices())?.let { error ->
                        _operationState.value = OperationState(
                            title = "Debian autostart", logs = listOf(error), isSuccess = false
                        )
                    }
                    refreshVaultStatus()
                }
                refreshApps(force = true)
            } else {
                initInitialWorkspaces(true, false, ShellMode.ANDROID_USER)
                if (debianManager.isArm64Device() && !setupPrefs.getBoolean("skipped", false)) {
                    installDebianTrixie()
                }
            }
        }
    }

    private fun initInitialWorkspaces(hasRoot: Boolean, debianInstalled: Boolean, defaultMode: ShellMode) {
        workspaceSessions.forEach { it.finishIfRunning() }
        workspaceSessions.clear()

        val ws1 = createPtySession(defaultMode)
        val ws2 = createPtySession(defaultMode)
        val ws3 = createPtySession(if (hasRoot) ShellMode.ANDROID_ROOT else ShellMode.ANDROID_USER)
        workspaceSessions.addAll(listOf(ws1, ws2, ws3))

        _workspaces.value = listOf(
            WorkspaceInfo(1, "WS 1", "WS 1", defaultMode),
            WorkspaceInfo(2, "WS 2", "WS 2", defaultMode),
            WorkspaceInfo(3, "WS 3", "WS 3", if (hasRoot) ShellMode.ANDROID_ROOT else ShellMode.ANDROID_USER)
        )
        _activeWorkspaceIndex.value = 0
        _activeSession.value = ws1
        updateModeState(hasRoot, debianInstalled, defaultMode)
        if (defaultMode == ShellMode.DEBIAN) detectTerminals(true)
    }

    private fun createPtySession(mode: ShellMode, command: String? = null, monitor: String? = null): TerminalSession {
        val (shellPath, args) = shellManager.buildPtyArgs(mode, getApplication(), bridgeServer.sessionToken, command, monitor)
        val envMap = HashMap(System.getenv())
        if (envMap["PATH"].isNullOrBlank()) {
            envMap["PATH"] = "/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin:/system_ext/bin:/system/bin:/system/xbin:/odm/bin:/vendor/bin:/sbin:/debug_ramdisk:/data/adb/ksu/bin"
        }
        envMap["TERM"] = "xterm-256color"
        envMap["COLORTERM"] = "truecolor"
        envMap["LANG"] = "C.UTF-8"
        val home = Environment.getExternalStorageDirectory().absolutePath
        envMap["HOME"] = home
        val env = envMap.entries.map { "${it.key}=${it.value}" }.toTypedArray()

        return TerminalSession(
            shellPath,
            home,
            args,
            env,
            TerminalEmulator.DEFAULT_TERMINAL_TRANSCRIPT_ROWS,
            sessionClient
        )
    }

    fun switchWorkspace(index: Int) {
        if (index == VAULT_INDEX) return openVault()
        val list = _workspaces.value
        if (index !in list.indices) return
        closeVault()
        if (workspaceSessions[index].pid == -1) {
            workspaceSessions[index] = createPtySession(list[index].mode, fishCommand.takeIf { list[index].id == 1 && fishActive })
            _workspaces.value = list.toMutableList().apply {
                this[index] = list[index].copy(label = list[index].defaultLabel)
            }
        }
        _activeWorkspaceIndex.value = index
        _activeSession.value = workspaceSessions[index]
        scheduleTerminalFrameUpdate()
        // FR-04: Perpindahan workspace tidak menghentikan layanan
        updateModeState(
            hasRoot = _telemetry.value.isRootAvailable,
            debianInstalled = _telemetry.value.isDebianInstalled,
            mode = list[index].mode
        )
    }

    // FR-04 & AC-07: Navigasi workspace TIDAK berputar dari ujung ke ujung
    fun nextWorkspace() {
        if (_isVaultOpen.value) return switchWorkspace(0)
        val cur = _activeWorkspaceIndex.value
        if (cur < _workspaces.value.lastIndex) {
            switchWorkspace(cur + 1)
        }
    }

    fun prevWorkspace() {
        val cur = _activeWorkspaceIndex.value
        if (!_isVaultOpen.value) switchWorkspace(cur - 1)
    }

    fun closeWorkspace(index: Int) {
        val list = _workspaces.value
        if (index !in list.indices) return
        if (list[index].id == 1) { releaseKitty(); fishActive = false; homeTerminal.value = "TTY" }
        if (list.size <= 1) {
            // Jika tinggal 1 workspace, reset bersih sebagai WS 1 baru
            val old = workspaceSessions[0]
            val mode = list[0].mode
            val fresh = createPtySession(mode)
            workspaceSessions[0] = fresh
            _workspaces.value = listOf(WorkspaceInfo(1, "WS 1", "WS 1", mode))
            _activeWorkspaceIndex.value = 0
            _activeSession.value = fresh
            old.finishIfRunning()
            captureAllWorkspacePreviews()
            return
        }

        val removed = list[index]
        val removedSession = workspaceSessions.removeAt(index)
        monitorOrigins.remove(removedSession)
        removedSession.finishIfRunning()

        val newList = list.toMutableList().apply { removeAt(index) }
        _workspaces.value = newList

        val nextPreviews = _workspacePreviews.value.toMutableMap()
        nextPreviews.remove(removed.id)
        previewHelper.releaseWorkspace(removed.id)
        _workspacePreviews.value = nextPreviews

        val curIdx = _activeWorkspaceIndex.value
        val newActiveIdx = when {
            curIdx > index -> curIdx - 1
            curIdx == index -> index.coerceAtMost(newList.lastIndex)
            else -> curIdx
        }
        switchWorkspace(newActiveIdx)
    }

    fun addWorkspace() = appendWorkspace(_telemetry.value.shellMode)

    private fun appendWorkspace(mode: ShellMode, command: String? = null, monitor: String? = null) {
        val newId = (_workspaces.value.maxOfOrNull { it.id } ?: 0) + 1
        val session = createPtySession(mode, command, monitor)
        if (monitor != null) _activeSession.value?.let { monitorOrigins[session] = it }
        workspaceSessions.add(session)
        _workspaces.value = _workspaces.value + WorkspaceInfo(newId, "WS $newId", monitor ?: "WS $newId", mode)
        switchWorkspace(workspaceSessions.lastIndex)
        closeDrawer()
    }

    private fun updateModeState(hasRoot: Boolean, debianInstalled: Boolean, mode: ShellMode) {
        val osLabel = if (mode == ShellMode.DEBIAN) "Debian Trixie / $hostOsName" else hostOsName
        val accessLabel = when (mode) {
            ShellMode.DEBIAN -> "chroot-root"
            ShellMode.ANDROID_ROOT -> "superuser"
            ShellMode.SHIZUKU_ADB -> "shizuku-adb"
            ShellMode.ANDROID_USER -> "shell"
        }
        val hostKernel = System.getProperty("os.version") ?: "Linux"

        _telemetry.value = _telemetry.value.copy(
            isRootAvailable = hasRoot,
            isDebianInstalled = debianInstalled,
            shellMode = mode,
            osText = osLabel,
            kernelVersion = if (mode == ShellMode.DEBIAN) _telemetry.value.kernelVersion else hostKernel,
            accessText = accessLabel
        )

        viewModelScope.launch {
            if (mode == ShellMode.DEBIAN) {
                val (debUser, debShell) = shellManager.detectDebianUserAndShell()
                val debKernel = shellManager.detectDebianKernelInfo()
                if (_telemetry.value.shellMode == ShellMode.DEBIAN) {
                    _telemetry.value = _telemetry.value.copy(
                        shellText = debShell,
                        kernelVersion = debKernel,
                        accessText = if (debUser == "root") "chroot-root" else "chroot-user ($debUser)"
                    )
                }
            } else {
                if (_telemetry.value.shellMode == mode) {
                    _telemetry.value = _telemetry.value.copy(
                        shellText = "sh",
                        kernelVersion = hostKernel,
                        accessText = accessLabel
                    )
                }
            }
        }
    }

    fun isArm64Device(): Boolean = debianManager.isArm64Device()

    fun refreshTelemetryAndShizuku() {
        shizukuManager.refreshState()
        updateModeState(
            hasRoot = _telemetry.value.isRootAvailable,
            debianInstalled = _telemetry.value.isDebianInstalled,
            mode = _telemetry.value.shellMode
        )
        if (_isVaultOpen.value) refreshVaultStatus()
    }

    fun refreshVaultStatus() {
        viewModelScope.launch {
            val debOk = _telemetry.value.isRootAvailable && debianManager.isInstalled()
            _isGuiInstalled.value = if (debOk) debianManager.isGuiInstalled() else false
            _isLamppInstalled.value = if (debOk) debianManager.isLamppInstalled() else false
            _serviceRunningMap.value = if (debOk) debianManager.getServiceStatuses() else emptyMap()
            if (_isVaultOpen.value) _snapSupport.value = if (debOk) debianManager.snapSupport() else emptyList()
            _serviceAutostartMap.value = serviceDb.getAllStates()
            val psOut = withContext(Dispatchers.IO) {
                try {
                    val p = ProcessBuilder("/system/bin/sh", "-c", "ps -eo pid,user,pcpu,pmem,comm 2>/dev/null | head -n 12").start()
                    p.inputStream.bufferedReader().readLines().also { p.waitFor() }
                } catch (_: Exception) {
                    emptyList()
                }
            }
            _processSnapshot.value = psOut
        }
    }

    fun refreshApps(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && _androidApps.value.isNotEmpty() && (now - lastAppRefreshTime) < 15_000L) return
        lastAppRefreshTime = now
        if (force) appRepository.invalidateIcons()
        viewModelScope.launch {
            _androidApps.value = appRepository.loadInstalledApps()
            if (_telemetry.value.isRootAvailable && debianManager.isInstalled()) {
                _linuxApps.value = appRepository.loadDebianApps()
            } else {
                _linuxApps.value = emptyList()
            }
        }
    }

    private fun startTelemetryLoop() {
        val ctx = getApplication<Application>()
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

        viewModelScope.launch(Dispatchers.IO) {
            var tick = 0
            while (isActive) {
                _timeText.value = timeFmt.format(Date())
                if (tick % 4 == 0) {
                    val memInfo = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(memInfo)
                    val totalMb = memInfo.totalMem / (1024 * 1024)
                    val availMb = memInfo.availMem / (1024 * 1024)
                    val usedMb = (totalMb - availMb).coerceAtLeast(0)

                    val stat = StatFs(Environment.getDataDirectory().path)
                    val totalBytes = stat.blockCountLong * stat.blockSizeLong
                    val availBytes = stat.availableBlocksLong * stat.blockSizeLong
                    val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)
                    val bytesPerGb = 1024.0 * 1024.0 * 1024.0

                    _telemetry.update { it.copy(
                        ramUsedMb = usedMb,
                        ramTotalMb = totalMb,
                        storageUsedGb = usedBytes / bytesPerGb,
                        storageTotalGb = totalBytes / bytesPerGb
                    ) }
                }
                tick++
                delay(1000L)
            }
        }
    }

    fun updateTerminalViewport(widthPx: Int, heightPx: Int) {
        if (widthPx > 100 && heightPx > 100) {
            termViewportW = widthPx
            termViewportH = heightPx
        }
    }

    fun setDrawerScrolling(scrolling: Boolean) {
        isDrawerScrolling = scrolling
        if (!scrolling && _isDrawerOpen.value) {
            captureAllWorkspacePreviews()
        }
    }

    private fun startPreviewRefreshLoop() {
        // Preview diperbarui secara event-driven saat onTextChanged tanpa polling delay
    }

    private var lastProcCheckMs = 0L

    private fun checkAndroidShellRunningCmd(session: TerminalSession) {
        val idx = workspaceSessions.indexOfFirst { it === session }
        if (idx == -1) return
        val ws = _workspaces.value.getOrNull(idx) ?: return
        if (ws.mode == ShellMode.DEBIAN) return // Debian sudah ditangani instan oleh preexec/precmd

        val now = System.currentTimeMillis()
        if (now - lastProcCheckMs < 180L) return
        lastProcCheckMs = now

        val pid = session.pid
        viewModelScope.launch {
            val activeCmd = shellManager.detectForegroundCommandForPid(pid)
            val list = _workspaces.value.toMutableList()
            val cur = list.getOrNull(idx) ?: return@launch
            val nextLabel = activeCmd?.take(14) ?: cur.defaultLabel
            if (cur.label != nextLabel) {
                list[idx] = cur.copy(label = nextLabel)
                _workspaces.value = list
            }
        }
    }

    private fun scheduleSingleWorkspacePreview(session: TerminalSession) {
        if (termViewportW <= 0 || termViewportH <= 0) return
        if (previewUpdatePending.compareAndSet(false, true)) {
            viewModelScope.launch {
                previewUpdatePending.set(false)
                if (!_isDrawerOpen.value || isDrawerScrolling) return@launch
                val idx = workspaceSessions.indexOfFirst { it === session }
                val ws = _workspaces.value.getOrNull(idx) ?: return@launch
                val img = previewHelper.captureSessionPreview(ws.id, session, termViewportW, termViewportH)
                if (img != null) {
                    val updated = _workspacePreviews.value.toMutableMap()
                    updated[ws.id] = img
                    _workspacePreviews.value = updated
                }
            }
        }
    }

    private fun captureAllWorkspacePreviews() {
        val wsList = _workspaces.value
        val result = HashMap<Int, ImageBitmap>(wsList.size)
        wsList.forEachIndexed { idx, ws ->
            val session = workspaceSessions.getOrNull(idx) ?: return@forEachIndexed
            val img = previewHelper.captureSessionPreview(ws.id, session, termViewportW, termViewportH)
            if (img != null) result[ws.id] = img
        }
        _workspacePreviews.value = result
    }

    fun toggleCtrl() { _ctrlActive.value = !_ctrlActive.value }
    fun toggleAlt() { _altActive.value = !_altActive.value }
    fun toggleFn() { _fnActive.value = !_fnActive.value }
    fun resetModifiers() {
        _ctrlActive.value = false
        _altActive.value = false
        _fnActive.value = false
    }

    fun sendRawToPty(data: String) { _activeSession.value?.takeIf { it.pid > 0 }?.write(data) }
    fun clearPtyScreen() { sendRawToPty("\u000C") }

    fun cycleShellMode() {
        val origin = _activeSession.value ?: return
        val cur = _telemetry.value.shellMode
        viewModelScope.launch {
            val hasRoot = shellManager.checkRootAvailable()
            shizukuManager.refreshState()
            val installed = if (hasRoot) debianManager.isInstalled() else false

            if (_activeSession.value !== origin) return@launch
            val next = when (cur) {
                ShellMode.DEBIAN -> {
                    // AC-10: Berpindah mode shell dari Debian ke Android mencoba menghentikan layanan app-managed
                    debianManager.stopAllManagedServices()
                    refreshVaultStatus()
                    if (hasRoot) ShellMode.ANDROID_ROOT else ShellMode.ANDROID_USER
                }
                ShellMode.ANDROID_ROOT -> {
                    if (shizukuManager.isConnected()) ShellMode.SHIZUKU_ADB else ShellMode.ANDROID_USER
                }
                ShellMode.SHIZUKU_ADB -> ShellMode.ANDROID_USER
                ShellMode.ANDROID_USER -> {
                    if (hasRoot) {
                        if (installed && debianManager.ensureMountedAndConfigured(bridgeServer.sessionToken).first) {
                            ShellMode.DEBIAN
                        } else {
                            ShellMode.ANDROID_ROOT
                        }
                    } else {
                        when (shizukuManager.status.value) {
                            ShizukuStatus.CONNECTED -> ShellMode.SHIZUKU_ADB
                            ShizukuStatus.NEED_PERMISSION -> {
                                shizukuManager.requestPermission()
                                Toast.makeText(getApplication(), "Grant Shizuku permission to unlock ADB shell mode.", Toast.LENGTH_SHORT).show()
                                return@launch
                            }
                            ShizukuStatus.UNAVAILABLE -> {
                                Toast.makeText(getApplication(), "Root unavailable. Start Shizuku for ADB shell mode.", Toast.LENGTH_LONG).show()
                                return@launch
                            }
                        }
                    }
                }
            }

            val idx = _activeWorkspaceIndex.value
            if (workspaceSessions.getOrNull(idx) !== origin) return@launch
            if (idx in workspaceSessions.indices) {
                val old = workspaceSessions[idx]
                if (_workspaces.value[idx].id == 1) { releaseKitty(); fishActive = false; homeTerminal.value = "TTY" }
                val fresh = createPtySession(next)
                workspaceSessions[idx] = fresh
                _activeSession.value = fresh
                val updated = _workspaces.value.toMutableList()
                updated[idx] = updated[idx].copy(mode = next)
                _workspaces.value = updated
                old.finishIfRunning()
            }
            updateModeState(hasRoot = hasRoot, debianInstalled = installed, mode = next)
        }
    }

    // --- Long-running operations (FR-12 / UX-05: off main thread with streaming progress) ---

    private val operationLock = kotlinx.coroutines.sync.Mutex()

    private fun provision(title: String, install: Boolean = false, action: suspend () -> Boolean) {
        viewModelScope.launch {
            if (!operationLock.tryLock()) return@launch
            var success = false
            try {
                _operationState.value = OperationState(isRunning = true, title = title)
                check(shellManager.checkRootAvailable()) { "Root access unavailable" }
                if (!install) check(debianManager.isInstalled()) { "Debian is not installed" }
                success = action()
                refreshVaultStatus()
                if (success) refreshApps(force = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                appendOperationLog("[ERROR] ${e.message}")
            } finally {
                _operationState.update { it.copy(isRunning = false, isSuccess = success) }
                operationLock.unlock()
            }
        }
    }

    private val setupPrefs by lazy { getApplication<Application>().getSharedPreferences("provisioning", 0) }
    val showInstaller = MutableStateFlow(false)
    fun installDebianTrixie() {
        if (_operationState.value.isRunning) return
        clearOperationLog()
        showInstaller.value = true
    }

    fun leaveInstaller() {
        if (_operationState.value.isRunning) return
        showInstaller.value = false
        setupPrefs.edit { putBoolean("skipped", true) }
        closeVault()
        if (_operationState.value.isSuccess == true) initializeEnvironment()
        else if (_telemetry.value.isDebianInstalled) openVault()
    }

    fun startInstall(profile: InstallProfile, password: String) = provision("Offline Debian ARM64", install = true) {
        debianManager.installDebianTrixie(bridgeServer.sessionToken, profile, password, ::appendOperationLog)
    }

    fun removeDebianAndUninstall() = provision("Remove Debian") {
        val app = getApplication<Application>()
        val roles = app.getSystemService(android.app.role.RoleManager::class.java)
        check(!roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) { "Select another Home app first" }
        appendOperationLog("Closing sessions and detaching Android storage…")
        embeddedKitty.value = null
        fishActive = false
        homeTerminal.value = "TTY"
        initInitialWorkspaces(true, true, ShellMode.ANDROID_USER)
        val (ok, reason) = debianManager.removeConfirmedInstallation()
        check(ok) { reason.ifBlank { "Cleanup stopped. Reopen the launcher and check Debian mounts." } }
        setupPrefs.edit { putBoolean("skipped", true) }
        LinuxWindowRegistry.clearAll()
        _linuxApps.value = emptyList()
        updateModeState(true, false, ShellMode.ANDROID_USER)
        appendOperationLog("Debian removed. Confirm Android uninstall.")
        appRepository.uninstallApp(app.packageName)
        true
    }

    fun setupSystemd() = provision("Debian systemd") {
        val ready = debianManager.setupSystemd(bridgeServer.sessionToken, ::appendOperationLog)
        if (ready) {
            appendWorkspace(ShellMode.DEBIAN)
            if (!debianManager.isIdentityConfigured()) _showDebianSetup.value = true
        }
        ready
    }

    fun setupGuiPackages() = provision("X11 GUI Runtime Setup") {
        debianManager.setupGuiStreaming(::appendOperationLog)
    }

    fun setupLamppStack() = provision("LAMPP Loopback Stack Setup") {
        debianManager.setupLamppStreaming(::appendOperationLog)
    }

    fun clearOperationLog() {
        _operationState.value = OperationState()
    }

    private fun appendOperationLog(line: String) {
        val current = _operationState.value
        _operationState.value = current.copy(logs = (current.logs + line).takeLast(50))
    }

    fun controlService(serviceName: String, action: String) {
        viewModelScope.launch {
            val (ok, msg) = debianManager.controlService(serviceName, action)
            Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            if (!ok) appendOperationLog("[ERROR] $msg")
            refreshVaultStatus()
        }
    }

    fun toggleServiceAutostart(serviceName: String, enabled: Boolean) {
        serviceDb.setServiceEnabled(serviceName, enabled)
        _serviceAutostartMap.value = serviceDb.getAllStates()
    }

    fun openIdentitySetupDialog() { _showDebianSetup.value = true }
    fun dismissDebianSetup() { _showDebianSetup.value = false }

    fun submitDebianSetup(
        hostname: String,
        username: String,
        userPass: String,
        rootPass: String,
        defaultAsUser: Boolean
    ) {
        if (_isSettingUpDebian.value) return
        viewModelScope.launch {
            _isSettingUpDebian.value = true
            val (ok, msg) = debianManager.configureDebianIdentity(
                hostname = hostname,
                username = username,
                userPassword = userPass,
                rootPassword = rootPass,
                defaultAsUser = defaultAsUser
            )
            _isSettingUpDebian.value = false
            Toast.makeText(getApplication(), msg, Toast.LENGTH_LONG).show()
            if (ok) {
                _showDebianSetup.value = false
                // Existing terminals keep their identity until explicitly closed.
                appendWorkspace(ShellMode.DEBIAN)
            }
        }
    }

    fun launchQuickGui(cmd: String?) {
        val targetCmd = cmd?.takeIf { it.isNotBlank() } ?: "xterm"
        val title = cmd?.substringBefore(' ')?.replaceFirstChar { it.uppercase() } ?: "Linux Window"
        launchLinuxAppInOwnWindow(title, targetCmd, "quick_$targetCmd")
    }

    fun openActiveLinuxWindow(window: ActiveLinuxWindow) {
        closeDrawer()
        startLinuxWindowActivity(window)
    }

    fun closeLinuxWindow(displayNum: Int) {
        viewModelScope.launch {
            if (!debianManager.stopDisplay(displayNum))
                Toast.makeText(getApplication(), "Close failed. Please retry.", Toast.LENGTH_LONG).show()
        }
    }

    fun handleWmButton() {
        val activeWin = activeLinuxWindows.value.lastOrNull()
        if (activeWin != null) startLinuxWindowActivity(activeWin) else openDrawer()
    }

    private fun launchLinuxAppInOwnWindow(appName: String, execCmd: String, desktopPath: String) {
        viewModelScope.launch {
            if (!debianManager.isInstalled()) {
                Toast.makeText(getApplication(), "Debian Trixie chroot is not installed.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (!debianManager.isGuiInstalled()) {
                openVault()
                setupGuiPackages()
                return@launch
            }
            val dm = getApplication<Application>().resources.displayMetrics
            val isLand = dm.widthPixels > dm.heightPixels
            val safeW = dm.widthPixels
            val safeH = (dm.heightPixels - (if (isLand) 40 else 110)).coerceAtLeast(480)
            val ratio = safeW.toFloat() / safeH.toFloat()
            val w = if (isLand) (((840 * ratio).toInt() / 2) * 2).coerceIn(900, 2160) else 840
            val h = if (isLand) 840 else (((840 / ratio).toInt() / 2) * 2).coerceIn(900, 2160)

            val (win, msg) = debianManager.launchDedicatedAppWindow(appName, execCmd, desktopPath, w, h)
            if (win != null) {
                startLinuxWindowActivity(win)
            } else {
                Toast.makeText(getApplication(), msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun startLinuxWindowActivity(window: ActiveLinuxWindow) {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, LinuxAppActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "rootterm://linux/${window.displayNum}".toUri()
            putExtra(LinuxAppActivity.EXTRA_DISPLAY_NUM, window.displayNum)
            putExtra(LinuxAppActivity.EXTRA_PORT, window.port)
            putExtra(LinuxAppActivity.EXTRA_TITLE, window.name)
            putExtra(LinuxAppActivity.EXTRA_ICON_KEY, window.desktopPath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        }
        ctx.startActivity(intent)
    }

    fun onDrawerSearchChange(query: String) { _drawerSearchQuery.value = query }

    fun openDrawer() {
        _isVaultOpen.value = false
        _drawerSearchQuery.value = ""
        _isDrawerOpen.value = true
        LinuxWindowRegistry.isOverviewOpen = true
        captureAllWorkspacePreviews()
        refreshApps(force = false)
    }

    fun closeDrawer() {
        _isDrawerOpen.value = false
        LinuxWindowRegistry.isOverviewOpen = false
        _drawerSearchQuery.value = ""
    }

    private val terminalPrefs by lazy { getApplication<Application>().getSharedPreferences("home_terminal", 0) }
    val terminalChoices by lazy { MutableStateFlow(listOf("TTY")) }
    val homeTerminal = MutableStateFlow("TTY")
    val embeddedKitty = MutableStateFlow<ActiveLinuxWindow?>(null)
    private var launchingKitty = false
    private var fishActive = false
    private val fishCommand = "exec /usr/bin/fish -il -C 'set -gx PATH /usr/local/lib/rootterm/home \$PATH'"

    private fun detectTerminals(restore: Boolean) {
        viewModelScope.launch {
            val enter = DebianChrootManager.ENTER
            val installed = shellManager.runRootQuick(
                "$enter /bin/sh -c 'if test -x /usr/bin/kitty; then echo Kitty; fi; if test -x /usr/bin/fish; then echo Fish; fi'"
            ).second.lines()
            val choices = listOf("TTY") + listOf("Kitty", "Fish").filter { it in installed }
            terminalChoices.value = choices
            if (restore) {
                val saved = terminalPrefs.getString("choice", null) ?: choices.getOrNull(1)
                if (saved in choices) selectTerminal(saved!!, false)
            } else if (homeTerminal.value !in choices) selectTerminal("TTY", false)
        }
    }

    fun selectTerminal(choice: String, explicit: Boolean = true) {
        if (choice !in terminalChoices.value || launchingKitty) return
        val idx = _workspaces.value.indexOfFirst { it.id == 1 && it.mode == ShellMode.DEBIAN }
        if (idx < 0) {
            Toast.makeText(getApplication(), "Use Debian in WS 1 first", Toast.LENGTH_SHORT).show()
            return
        }
        if (explicit) {
            terminalPrefs.edit { putString("choice", choice) }
            switchWorkspace(idx)
        }
        if (choice == homeTerminal.value) return
        if (choice == "Kitty") {
            launchingKitty = true
            viewModelScope.launch {
                val (win, msg) = debianManager.launchDedicatedAppWindow(
                    "Kitty", "/usr/bin/env LIBGL_ALWAYS_SOFTWARE=1 ROOTTERM_HOME=1 /usr/bin/kitty -o linux_display_server=x11 -o font_size=16",
                    "home:kitty", 840, 1100
                )
                launchingKitty = false
                if (win == null) {
                    Toast.makeText(getApplication(), "Kitty unavailable · $msg".take(140), Toast.LENGTH_LONG).show()
                } else if (_workspaces.value.none { it.id == 1 && it.mode == ShellMode.DEBIAN }) {
                    closeLinuxWindow(win.displayNum)
                } else {
                    embeddedKitty.value = win
                    homeTerminal.value = choice
                }
            }
            return
        }
        releaseKitty()
        if ((choice == "Fish") != fishActive) {
            fishActive = choice == "Fish"
            val old = workspaceSessions[idx]
            val fresh = createPtySession(ShellMode.DEBIAN, if (fishActive) fishCommand else null)
            workspaceSessions[idx] = fresh
            if (_activeWorkspaceIndex.value == idx) _activeSession.value = fresh
            old.finishIfRunning()
        }
        homeTerminal.value = choice
    }

    private fun releaseKitty() {
        embeddedKitty.value?.let { closeLinuxWindow(it.displayNum) }
        embeddedKitty.value = null
    }

    fun kittyDisconnected(port: Int) {
        viewModelScope.launch {
            if (embeddedKitty.value?.port == port) {
                releaseKitty()
                homeTerminal.value = if (fishActive) "Fish" else "TTY"
            }
        }
    }

    fun resizeKitty(display: Int, w: Int, h: Int) {
        viewModelScope.launch { debianManager.resizeDisplay(display, 840, (840L * h / w).toInt().coerceIn(240, 2400)) }
    }

    fun openVault() {
        detectTerminals(false)
        _isDrawerOpen.value = false
        LinuxWindowRegistry.isOverviewOpen = false
        _isVaultOpen.value = true
        refreshTelemetryAndShizuku()
    }

    fun closeVault() {
        _isVaultOpen.value = false
    }

    private fun tryLaunchAppByQuery(query: String): String? {
        val q = query.trim().lowercase()
        val list = _androidApps.value
        if (q.isBlank()) return null
        val match = list.firstOrNull { it.packageName.equals(q, ignoreCase = true) }
            ?: list.firstOrNull { it.label.lowercase() == q }
            ?: list.firstOrNull { it.label.lowercase().startsWith(q) }
            ?: if (q.length >= 3) list.firstOrNull { it.label.lowercase().contains(q) } else null
        return if (match != null && appRepository.launchApp(match.packageName)) match.label else null
    }

    fun lockScreen() {
        viewModelScope.launch { shellManager.lockScreen(shizukuManager) }
    }

    fun launchLinuxApp(app: LinuxAppInfo) {
        closeDrawer()
        if (app.isTerminalApp) {
            val origin = _activeSession.value ?: return
            viewModelScope.launch {
                val (mounted, message) = debianManager.ensureMountedAndConfigured(bridgeServer.sessionToken)
                if (_activeSession.value !== origin) return@launch
                if (!mounted) {
                    Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
                    return@launch
                }
                // Pass the command at exec time, never inject input into a live PTY.
                appendWorkspace(ShellMode.DEBIAN, app.execCommand)
            }
        } else {
            val browser = app.execCommand.substringBefore(' ').substringAfterLast('/') in listOf("firefox", "firefox-esr")
            launchLinuxAppInOwnWindow(app.name, app.execCommand, if (browser) "argv:firefox" else app.desktopFilePath)
        }
    }

    fun launchAppFromDrawer(app: AppInfo) {
        closeDrawer()
        appRepository.launchApp(app.packageName)
    }

    fun openAppInfoFromDrawer(app: AppInfo) {
        closeDrawer()
        appRepository.openAppInfo(app.packageName)
    }

    fun forceStopFromDrawer(app: AppInfo) {
        viewModelScope.launch {
            val (_, msg) = shellManager.forceStopApp(app.packageName, shizukuManager)
            Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
        }
    }

    fun freezeFromDrawer(app: AppInfo) {
        viewModelScope.launch {
            val (_, msg) = if (app.frozen) shellManager.unfreezeApp(app.packageName, shizukuManager)
                else shellManager.freezeApp(app.packageName, shizukuManager)
            Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            refreshApps(force = true)
        }
    }

    fun uninstallFromDrawer(app: AppInfo) {
        closeDrawer()
        appRepository.uninstallApp(app.packageName)
    }
}
