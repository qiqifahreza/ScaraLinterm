package com.rootterm.launcher.ui

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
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
import com.rootterm.launcher.shell.AndroidBridgeServer
import com.rootterm.launcher.shell.DebianChrootManager
import com.rootterm.launcher.shell.DebianIdentityInfo
import com.rootterm.launcher.shell.ShellManager
import com.rootterm.launcher.shell.ShellMode
import com.rootterm.launcher.shell.ShizukuManager
import com.rootterm.launcher.shell.ShizukuStatus
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class WorkspaceInfo(
    val id: Int,
    val label: String,
    val mode: ShellMode
)

@Immutable
data class HtopProcessInfo(
    val pid: String,
    val user: String,
    val cpuPct: String,
    val memPct: String,
    val command: String
)

@Immutable
data class HtopSnapshot(
    val cpuCores: List<Float> = emptyList(),
    val totalCpuPct: Float = 0f,
    val loadAvg: String = "0.00 0.00 0.00",
    val tasksText: String = "-",
    val swapUsedMb: Long = 0,
    val swapTotalMb: Long = 0,
    val uptimeText: String = "00:00:00",
    val processes: List<HtopProcessInfo> = emptyList()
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
    private val shellManager = ShellManager()
    private val debianManager = DebianChrootManager(application)
    val shizukuManager = ShizukuManager(application)

    private val workspaceSessions = mutableListOf<TerminalSession>()
    private val invalidatedDebianWorkspaceIds = mutableSetOf<Int>()
    private val _workspaces = MutableStateFlow<List<WorkspaceInfo>>(emptyList())
    val workspaces: StateFlow<List<WorkspaceInfo>> = _workspaces.asStateFlow()

    private val _activeWorkspaceIndex = MutableStateFlow(0)
    val activeWorkspaceIndex: StateFlow<Int> = _activeWorkspaceIndex.asStateFlow()

    private val _activeSession = MutableStateFlow<TerminalSession?>(null)
    val activeSession: StateFlow<TerminalSession?> = _activeSession.asStateFlow()

    private val _screenUpdateTick = MutableStateFlow(0L)
    val screenUpdateTick: StateFlow<Long> = _screenUpdateTick.asStateFlow()

    private val _ctrlActive = MutableStateFlow(false)
    val ctrlActive: StateFlow<Boolean> = _ctrlActive.asStateFlow()

    private val _altActive = MutableStateFlow(false)
    val altActive: StateFlow<Boolean> = _altActive.asStateFlow()

    private val _fnActive = MutableStateFlow(false)
    val fnActive: StateFlow<Boolean> = _fnActive.asStateFlow()

    private val _showDebianSetup = MutableStateFlow(false)
    val showDebianSetup: StateFlow<Boolean> = _showDebianSetup.asStateFlow()

    private val _isSettingUpDebian = MutableStateFlow(false)
    val isSettingUpDebian: StateFlow<Boolean> = _isSettingUpDebian.asStateFlow()

    @Volatile
    private var isDrawerScrolling = false

    private val _isDrawerOpen = MutableStateFlow(false)
    val isDrawerOpen: StateFlow<Boolean> = _isDrawerOpen.asStateFlow()

    private val _isVaultOpen = MutableStateFlow(false)
    val isVaultOpen: StateFlow<Boolean> = _isVaultOpen.asStateFlow()

    private val _drawerSearchQuery = MutableStateFlow("")
    val drawerSearchQuery: StateFlow<String> = _drawerSearchQuery.asStateFlow()

    private val _timeText = MutableStateFlow("")
    val timeText: StateFlow<String> = _timeText.asStateFlow()

    private val _dateText = MutableStateFlow("")
    val dateText: StateFlow<String> = _dateText.asStateFlow()

    private val _debianIdentity = MutableStateFlow(DebianIdentityInfo())
    val debianIdentity: StateFlow<DebianIdentityInfo> = _debianIdentity.asStateFlow()

    private val _htopSnapshot = MutableStateFlow(HtopSnapshot())
    val htopSnapshot: StateFlow<HtopSnapshot> = _htopSnapshot.asStateFlow()

    val shizukuStatus: StateFlow<ShizukuStatus> = shizukuManager.status

    private val prevCpuTicks = HashMap<String, Pair<Long, Long>>()

    val activeLinuxWindows: StateFlow<List<ActiveLinuxWindow>> = LinuxWindowRegistry.activeWindows
    val windowPreviews: StateFlow<Map<Int, ImageBitmap>> = LinuxWindowRegistry.windowPreviews

    private val previewHelper = TerminalPreviewHelper(application)
    private var termViewportW = 0
    private var termViewportH = 0

    private val _workspacePreviews = MutableStateFlow<Map<Int, ImageBitmap>>(emptyMap())
    val workspacePreviews: StateFlow<Map<Int, ImageBitmap>> = _workspacePreviews.asStateFlow()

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

    private val bridgeServer = AndroidBridgeServer(
        scope = viewModelScope,
        shizukuManager = shizukuManager,
        onTryLaunchApp = { query -> tryLaunchAppByQuery(query) },
        onOpenDrawer = { openDrawer() },
        onOpenDesktop = { cmd -> launchQuickGui(cmd) },
        onStopDesktop = { closeAllLinuxWindows() },
        onSetupGui = { setupGuiPackages() },
        onServiceAutostartRequest = { action, service ->
            debianManager.handleSystemctlAutostartRequest(action, service)
        }
    )

    private val sessionClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
            if (changedSession === _activeSession.value) {
                _screenUpdateTick.value = _screenUpdateTick.value + 1
            }
        }

        override fun onTitleChanged(changedSession: TerminalSession) {}

        override fun onSessionFinished(finishedSession: TerminalSession) {
            if (finishedSession === _activeSession.value) {
                _screenUpdateTick.value = _screenUpdateTick.value + 1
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
            if (!text.isNullOrEmpty()) {
                session?.write(text)
            }
        }

        override fun onBell(session: TerminalSession) {}

        override fun onColorsChanged(session: TerminalSession) {
            if (session === _activeSession.value) {
                _screenUpdateTick.value = _screenUpdateTick.value + 1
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
        startHtopLoop()
    }

    override fun onCleared() {
        shizukuManager.unregister()
        bridgeServer.stop()
        workspaceSessions.forEach { it.finishIfRunning() }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            debianManager.stopAllDisplays()
        }
        super.onCleared()
    }

    private fun detectCpuInfo(): String {
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            Build.SOC_MODEL != Build.UNKNOWN && Build.SOC_MODEL.isNotBlank()
        ) {
            Build.SOC_MODEL
        } else {
            Build.HARDWARE
        }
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
                initInitialWorkspaces(
                    hasRoot = true,
                    debianInstalled = true,
                    defaultMode = ShellMode.ANDROID_ROOT
                )
                refreshApps(force = true)
                val (servicesStarted, servicesMessage) = debianManager.startConfiguredAppServices()
                if (!servicesStarted) {
                    Toast.makeText(getApplication(), servicesMessage, Toast.LENGTH_LONG).show()
                }
            } else {
                initInitialWorkspaces(hasRoot = true, debianInstalled = false, defaultMode = ShellMode.ANDROID_ROOT)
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
            WorkspaceInfo(1, "WS 1", defaultMode),
            WorkspaceInfo(2, "WS 2", defaultMode),
            WorkspaceInfo(3, "WS 3", if (hasRoot) ShellMode.ANDROID_ROOT else ShellMode.ANDROID_USER)
        )
        _activeWorkspaceIndex.value = 0
        _activeSession.value = ws1
        updateModeState(hasRoot, debianInstalled, defaultMode)
    }

    private fun createPtySession(mode: ShellMode): TerminalSession {
        val (shellPath, args) = shellManager.buildPtyArgs(mode, getApplication())
        val envMap = HashMap(System.getenv())
        if (envMap["PATH"].isNullOrBlank()) {
            envMap["PATH"] = "/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin:/system_ext/bin:/system/bin:/system/xbin:/odm/bin:/vendor/bin:/sbin:/debug_ramdisk:/data/adb/ksu/bin"
        }
        envMap["TERM"] = "xterm-256color"
        envMap["COLORTERM"] = "truecolor"
        envMap["LANG"] = "C.UTF-8"
        envMap["HOME"] = "/sdcard"
        val env = envMap.entries.map { "${it.key}=${it.value}" }.toTypedArray()

        return TerminalSession(
            shellPath,
            "/sdcard",
            args,
            env,
            TerminalEmulator.DEFAULT_TERMINAL_TRANSCRIPT_ROWS,
            sessionClient
        )
    }

    fun switchWorkspace(index: Int) {
        val list = _workspaces.value
        if (index !in list.indices) return
        _isVaultOpen.value = false
        _activeWorkspaceIndex.value = index
        _activeSession.value = workspaceSessions[index]
        _screenUpdateTick.value = _screenUpdateTick.value + 1
        updateModeState(
            hasRoot = _telemetry.value.isRootAvailable,
            debianInstalled = _telemetry.value.isDebianInstalled,
            mode = list[index].mode
        )
        val workspace = list[index]
        if (workspace.mode == ShellMode.DEBIAN && workspace.id in invalidatedDebianWorkspaceIds) {
            viewModelScope.launch {
                val (ready, message) = debianManager.ensureMountedAndConfigured()
                if (!ready) {
                    Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
                    return@launch
                }
                if (_activeWorkspaceIndex.value == index) {
                    workspaceSessions[index].finishIfRunning()
                    val session = createPtySession(ShellMode.DEBIAN)
                    workspaceSessions[index] = session
                    _activeSession.value = session
                    invalidatedDebianWorkspaceIds.remove(workspace.id)
                }
            }
        }
    }

    fun nextWorkspace() {
        if (_isVaultOpen.value) {
            closeVault()
            switchWorkspace(0)
            return
        }
        val list = _workspaces.value
        if (list.isEmpty()) return
        val next = _activeWorkspaceIndex.value + 1
        if (next < list.size) switchWorkspace(next)
    }

    fun prevWorkspace() {
        val list = _workspaces.value
        if (list.isEmpty()) return
        if (_activeWorkspaceIndex.value == 0) {
            openVault()
        } else {
            switchWorkspace(_activeWorkspaceIndex.value - 1)
        }
    }

    fun addWorkspace(
        mode: ShellMode = _telemetry.value.shellMode,
        customLabel: String? = null
    ) {
        viewModelScope.launch {
            if (mode == ShellMode.DEBIAN) {
                val (ready, message) = debianManager.ensureMountedAndConfigured()
                if (!ready) {
                    Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
                    return@launch
                }
            }
            val newId = (_workspaces.value.maxOfOrNull { it.id } ?: 0) + 1
            val label = customLabel?.trim()?.take(18)?.ifEmpty { "WS $newId" } ?: "WS $newId"
            val session = createPtySession(mode)
            workspaceSessions.add(session)
            _workspaces.value = _workspaces.value + WorkspaceInfo(newId, label, mode)
            switchWorkspace(workspaceSessions.lastIndex)
            closeDrawer()
            closeVault()
        }
    }

    fun renameWorkspace(index: Int, newLabel: String) {
        val clean = newLabel.trim().take(18)
        if (clean.isEmpty()) return
        val current = _workspaces.value
        if (index !in current.indices) return
        val updated = current.toMutableList()
        updated[index] = updated[index].copy(label = clean)
        _workspaces.value = updated
    }

    fun removeWorkspace(index: Int) {
        val current = _workspaces.value
        if (current.size <= 1 || index !in current.indices) return
        val removedSession = workspaceSessions.removeAt(index)
        removedSession.finishIfRunning()
        val updated = current.toMutableList()
        updated.removeAt(index)
        _workspaces.value = updated

        val active = _activeWorkspaceIndex.value
        val nextIdx = when {
            active == index -> index.coerceAtMost(updated.lastIndex)
            active > index -> active - 1
            else -> active
        }
        _activeWorkspaceIndex.value = nextIdx
        _activeSession.value = workspaceSessions[nextIdx]
        _screenUpdateTick.value = _screenUpdateTick.value + 1
    }

    private fun updateModeState(hasRoot: Boolean, debianInstalled: Boolean, mode: ShellMode) {
        val osLabel = when (mode) {
            ShellMode.DEBIAN -> "Debian Trixie / $hostOsName"
            else -> hostOsName
        }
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

    fun refreshTelemetryAndShizuku() {
        shizukuManager.refreshState()
        updateModeState(
            hasRoot = _telemetry.value.isRootAvailable,
            debianInstalled = _telemetry.value.isDebianInstalled,
            mode = _telemetry.value.shellMode
        )
    }

    fun refreshApps(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && _androidApps.value.isNotEmpty() && (now - lastAppRefreshTime) < 15_000L) {
            return
        }
        lastAppRefreshTime = now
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
        val dateFmt = SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault())

        viewModelScope.launch(Dispatchers.IO) {
            var tick = 0
            while (isActive) {
                val now = Date()
                _timeText.value = timeFmt.format(now)
                _dateText.value = dateFmt.format(now)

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

                    _telemetry.value = _telemetry.value.copy(
                        ramUsedMb = usedMb,
                        ramTotalMb = totalMb,
                        storageUsedGb = usedBytes / bytesPerGb,
                        storageTotalGb = totalBytes / bytesPerGb
                    )
                }
                tick++
                delay(1000L)
            }
        }
    }

    fun toggleCtrl() { _ctrlActive.value = !_ctrlActive.value }
    fun toggleAlt() { _altActive.value = !_altActive.value }
    fun toggleFn() { _fnActive.value = !_fnActive.value }

    fun resetModifiers() {
        _ctrlActive.value = false
        _altActive.value = false
        _fnActive.value = false
    }

    fun sendRawToPty(data: String) {
        _activeSession.value?.write(data)
    }

    fun clearPtyScreen() {
        _activeSession.value?.write("\u000C")
    }

    fun cycleShellMode() {
        viewModelScope.launch {
            val hasRoot = shellManager.checkRootAvailable()
            shizukuManager.refreshState()
            val cur = _telemetry.value.shellMode
            val installed = if (hasRoot) debianManager.isInstalled() else false

            val next = when (cur) {
                ShellMode.DEBIAN -> if (hasRoot) ShellMode.ANDROID_ROOT else ShellMode.ANDROID_USER
                ShellMode.ANDROID_ROOT -> {
                    if (shizukuManager.isConnected()) ShellMode.SHIZUKU_ADB else ShellMode.ANDROID_USER
                }
                ShellMode.SHIZUKU_ADB -> ShellMode.ANDROID_USER
                ShellMode.ANDROID_USER -> {
                    if (hasRoot) {
                        if (installed) {
                            ShellMode.DEBIAN
                        } else {
                            ShellMode.ANDROID_ROOT
                        }
                    } else {
                        when (shizukuManager.status.value) {
                            ShizukuStatus.CONNECTED -> ShellMode.SHIZUKU_ADB
                            ShizukuStatus.NEED_PERMISSION -> {
                                shizukuManager.requestPermission()
                                Toast.makeText(
                                    getApplication(),
                                    "Allow Shizuku access to unlock ADB shell privileges.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@launch
                            }
                            ShizukuStatus.UNAVAILABLE -> {
                                Toast.makeText(
                                    getApplication(),
                                    "Root unavailable. Start Shizuku via Wireless ADB to elevate shell access.",
                                    Toast.LENGTH_LONG
                                ).show()
                                return@launch
                            }
                        }
                    }
                }
            }

            if (cur == ShellMode.DEBIAN && next != ShellMode.DEBIAN) {
                val systemdWasRunning = debianManager.isSystemdRunning()
                val (stopped, message) = if (systemdWasRunning) {
                    debianManager.stopSystemd()
                } else {
                    debianManager.stopRunningAppServices()
                }
                if (!stopped) {
                    Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
                    return@launch
                }
                if (systemdWasRunning) {
                    _workspaces.value.filter { it.mode == ShellMode.DEBIAN }
                        .forEach { invalidatedDebianWorkspaceIds.add(it.id) }
                }
            }
            if (next == ShellMode.DEBIAN && cur != ShellMode.DEBIAN) {
                val (ready, message) = debianManager.ensureMountedAndConfigured()
                if (!ready) {
                    Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
                    return@launch
                }
            }

            val idx = _activeWorkspaceIndex.value
            if (idx in workspaceSessions.indices) {
                val old = workspaceSessions[idx]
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

    fun installDebianTrixie() {
        viewModelScope.launch {
            if (!shellManager.checkRootAvailable()) return@launch
            _activeSession.value?.write("\r\necho '[*] Installing Debian Trixie...'\r\n")
            val ok = debianManager.installDebianTrixie { msg ->
                _activeSession.value?.write("echo '${msg.replace("'", "")}'\r\n")
            }
            if (ok) {
                val (ready, message) = debianManager.ensureMountedAndConfigured()
                if (ready) {
                    initInitialWorkspaces(hasRoot = true, debianInstalled = true, defaultMode = ShellMode.DEBIAN)
                    _showDebianSetup.value = true
                } else {
                    initInitialWorkspaces(hasRoot = true, debianInstalled = true, defaultMode = ShellMode.ANDROID_ROOT)
                    Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
                }
                refreshApps(force = true)
            }
        }
    }

    fun setupGuiPackages() {
        viewModelScope.launch {
            if (activateDebianForActiveWorkspace()) {
                _activeSession.value?.write("apt update && apt install -y openbox tigervnc-standalone-server dbus-x11 x11-xserver-utils\r")
            }
        }
    }

    private suspend fun activateDebianForActiveWorkspace(): Boolean {
        if (!shellManager.checkRootAvailable()) {
            Toast.makeText(getApplication(), "Root access is required for the Debian chroot.", Toast.LENGTH_LONG).show()
            return false
        }
        if (!debianManager.isInstalled()) {
            Toast.makeText(getApplication(), "Install Debian first.", Toast.LENGTH_LONG).show()
            return false
        }
        val (ready, message) = debianManager.ensureMountedAndConfigured()
        if (!ready) {
            Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
            return false
        }
        val index = _activeWorkspaceIndex.value
        if (index !in workspaceSessions.indices) return false
        val workspaceId = _workspaces.value[index].id
        if (_workspaces.value[index].mode != ShellMode.DEBIAN ||
            workspaceId in invalidatedDebianWorkspaceIds
        ) {
            workspaceSessions[index].finishIfRunning()
            val session = createPtySession(ShellMode.DEBIAN)
            workspaceSessions[index] = session
            _activeSession.value = session
            _workspaces.value = _workspaces.value.toMutableList().also {
                it[index] = it[index].copy(mode = ShellMode.DEBIAN)
            }
            invalidatedDebianWorkspaceIds.remove(workspaceId)
        }
        updateModeState(hasRoot = true, debianInstalled = true, mode = ShellMode.DEBIAN)
        return true
    }

    fun launchQuickGui(cmd: String?) {
        val targetCmd = cmd?.takeIf { it.isNotBlank() } ?: "xterm"
        val title = cmd?.substringBefore(' ')?.replaceFirstChar { it.uppercase() } ?: "Linux Window"
        launchLinuxAppInOwnWindow(
            appName = title,
            execCmd = targetCmd,
            desktopPath = "quick_$targetCmd"
        )
    }

    fun openActiveLinuxWindow(window: ActiveLinuxWindow) {
        closeDrawer()
        startLinuxWindowActivity(window)
    }

    fun closeLinuxWindow(displayNum: Int) {
        viewModelScope.launch {
            debianManager.stopDisplay(displayNum)
        }
    }

    fun closeAllLinuxWindows() {
        viewModelScope.launch {
            debianManager.stopAllDisplays()
        }
    }

    fun handleWmButton() {
        val activeWin = activeLinuxWindows.value.lastOrNull()
        if (activeWin != null) {
            startLinuxWindowActivity(activeWin)
        } else {
            openDrawer()
        }
    }

    private fun launchLinuxAppInOwnWindow(appName: String, execCmd: String, desktopPath: String) {
        viewModelScope.launch {
            if (!activateDebianForActiveWorkspace()) return@launch
            if (!debianManager.isGuiInstalled()) {
                _activeSession.value?.write("apt update && apt install -y openbox tigervnc-standalone-server dbus-x11 x11-xserver-utils\r")
                return@launch
            }
            val dm = getApplication<Application>().resources.displayMetrics
            val isLand = dm.widthPixels > dm.heightPixels
            val safeW = dm.widthPixels
            val safeH = (dm.heightPixels - (if (isLand) 40 else 110)).coerceAtLeast(480)
            val ratio = safeW.toFloat() / safeH.toFloat()
            val w = if (isLand) (((840 * ratio).toInt() / 2) * 2).coerceIn(900, 2160) else 840
            val h = if (isLand) 840 else (((840 / ratio).toInt() / 2) * 2).coerceIn(900, 2160)

            val (win, msg) = debianManager.launchDedicatedAppWindow(
                appName = appName,
                execCmd = execCmd,
                desktopPath = desktopPath,
                initWidth = w,
                initHeight = h
            )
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
            data = Uri.parse("rootterm://linux/${window.displayNum}")
            putExtra(LinuxAppActivity.EXTRA_DISPLAY_NUM, window.displayNum)
            putExtra(LinuxAppActivity.EXTRA_PORT, window.port)
            putExtra(LinuxAppActivity.EXTRA_TITLE, window.name)
            putExtra(LinuxAppActivity.EXTRA_ICON_KEY, window.desktopPath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        }
        ctx.startActivity(intent)
    }

    fun onDrawerSearchChange(query: String) { _drawerSearchQuery.value = query }

    fun updateTerminalViewport(widthPx: Int, heightPx: Int) {
        if (widthPx > 100 && heightPx > 100) {
            termViewportW = widthPx
            termViewportH = heightPx
        }
    }

    fun setDrawerScrolling(scrolling: Boolean) {
        isDrawerScrolling = scrolling
    }

    fun dismissDebianSetup() {
        _showDebianSetup.value = false
    }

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
                initInitialWorkspaces(
                    hasRoot = _telemetry.value.isRootAvailable,
                    debianInstalled = true,
                    defaultMode = ShellMode.DEBIAN
                )
            }
        }
    }

    private fun startPreviewRefreshLoop() {
        viewModelScope.launch {
            while (isActive) {
                if (_isDrawerOpen.value && !isDrawerScrolling && termViewportW > 0 && termViewportH > 0) {
                    captureAllWorkspacePreviews()
                }
                delay(1600L)
            }
        }
    }

    private fun captureAllWorkspacePreviews() {
        val wsList = _workspaces.value
        val result = HashMap<Int, ImageBitmap>(wsList.size)
        wsList.forEachIndexed { idx, ws ->
            val session = workspaceSessions.getOrNull(idx) ?: return@forEachIndexed
            val img = previewHelper.captureSessionPreview(session, termViewportW, termViewportH)
            if (img != null) result[ws.id] = img
        }
        _workspacePreviews.value = result
    }

    fun openVault() {
        _isDrawerOpen.value = false
        _isVaultOpen.value = true
        refreshDebianIdentity()
        refreshApps(force = false)
        viewModelScope.launch {
            pollHtopOnce()
        }
    }

    fun closeVault() {
        _isVaultOpen.value = false
    }

    fun refreshDebianIdentity() {
        viewModelScope.launch {
            if (shellManager.checkRootAvailable() && debianManager.isInstalled()) {
                _debianIdentity.value = debianManager.getDebianIdentityInfo()
            } else {
                _debianIdentity.value = DebianIdentityInfo()
            }
        }
    }

    fun openDebianSetupWizard() {
        refreshDebianIdentity()
        _showDebianSetup.value = true
    }

    fun addDebianUser(username: String, password: String, setAsDefault: Boolean) {
        viewModelScope.launch {
            val (ok, msg) = debianManager.addDebianUser(username, password, setAsDefault)
            Toast.makeText(getApplication(), msg, Toast.LENGTH_LONG).show()
            if (ok) {
                refreshDebianIdentity()
                if (setAsDefault) {
                    restartActiveDebianSessionIfNeeded()
                }
                updateModeState(
                    hasRoot = _telemetry.value.isRootAvailable,
                    debianInstalled = _telemetry.value.isDebianInstalled,
                    mode = _telemetry.value.shellMode
                )
            }
        }
    }

    fun renameDebianUser(oldUsername: String, newUsername: String) {
        viewModelScope.launch {
            val (ok, msg) = debianManager.renameDebianUser(oldUsername, newUsername)
            Toast.makeText(getApplication(), msg, Toast.LENGTH_LONG).show()
            if (ok) {
                refreshDebianIdentity()
                restartActiveDebianSessionIfNeeded()
                updateModeState(
                    hasRoot = _telemetry.value.isRootAvailable,
                    debianInstalled = _telemetry.value.isDebianInstalled,
                    mode = _telemetry.value.shellMode
                )
            }
        }
    }

    fun setDefaultDebianUser(username: String) {
        viewModelScope.launch {
            val (ok, msg) = debianManager.setDefaultDebianUser(username)
            Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            if (ok) {
                refreshDebianIdentity()
                restartActiveDebianSessionIfNeeded()
                updateModeState(
                    hasRoot = _telemetry.value.isRootAvailable,
                    debianInstalled = _telemetry.value.isDebianInstalled,
                    mode = _telemetry.value.shellMode
                )
            }
        }
    }

    fun toggleDebianService(serviceName: String, action: String) {
        viewModelScope.launch {
            val (_, msg) = debianManager.toggleDebianService(serviceName, action)
            Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            refreshDebianIdentity()
        }
    }

    fun remountDebian() {
        viewModelScope.launch {
            val (ok, msg) = debianManager.ensureMountedAndConfigured()
            Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            if (ok) {
                refreshDebianIdentity()
                refreshApps(force = true)
            }
        }
    }

    private fun restartActiveDebianSessionIfNeeded() {
        val idx = _activeWorkspaceIndex.value
        val ws = _workspaces.value.getOrNull(idx) ?: return
        if (ws.mode == ShellMode.DEBIAN && idx in workspaceSessions.indices) {
            val old = workspaceSessions[idx]
            val fresh = createPtySession(ShellMode.DEBIAN)
            workspaceSessions[idx] = fresh
            _activeSession.value = fresh
            _screenUpdateTick.value = _screenUpdateTick.value + 1
            old.finishIfRunning()
        }
    }

    fun runCommandInTerminal(command: String, preferDebian: Boolean = false) {
        closeVault()
        closeDrawer()
        viewModelScope.launch {
            if (preferDebian) {
                val normalized = command.trim().removePrefix("sudo ").trim()
                val result = when {
                    normalized == "setup-lampp" -> debianManager.setupXampp()
                    normalized.startsWith("lampp ") -> {
                        val action = normalized.substringAfter(' ').trim()
                        debianManager.runXamppAction(action)
                    }
                    else -> null
                }
                if (result != null) {
                    Toast.makeText(getApplication(), result.second, Toast.LENGTH_LONG).show()
                    refreshDebianIdentity()
                    return@launch
                }
            }
            if (preferDebian && !activateDebianForActiveWorkspace()) {
                return@launch
            }
            _activeSession.value?.write("$command\r")
        }
    }

    fun requestShizukuPermission() {
        shizukuManager.requestPermission()
    }

    fun openAndroidSettings(action: String = Settings.ACTION_SETTINGS) {
        try {
            val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            getApplication<Application>().startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(getApplication(), "Cannot open settings screen", Toast.LENGTH_SHORT).show()
        }
    }

    fun refreshHtopNow() {
        viewModelScope.launch { pollHtopOnce() }
    }

    private fun startHtopLoop() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                if (_isVaultOpen.value) {
                    pollHtopOnce()
                }
                delay(2000L)
            }
        }
    }

    private suspend fun pollHtopOnce() = withContext(Dispatchers.IO) {
        val probeScript = """
            head -n 17 /proc/stat 2>/dev/null
            echo "===LOAD==="
            cat /proc/loadavg 2>/dev/null
            echo "===MEM==="
            grep -E '^(SwapTotal|SwapFree):' /proc/meminfo 2>/dev/null
            echo "===TOP==="
            (top -b -n 1 -q -m 10 -o PID,USER,%CPU,%MEM,ARGS 2>/dev/null || top -b -n 1 2>/dev/null | head -n 22)
        """.trimIndent()

        val raw = when {
            shellManager.checkRootAvailable() -> shellManager.runRootQuick(probeScript).second
            shizukuManager.isConnected() -> shizukuManager.runAdbCommand(probeScript).second
            else -> try {
                val p = ProcessBuilder("/system/bin/sh", "-c", probeScript).start()
                val out = p.inputStream.bufferedReader().readText()
                p.waitFor()
                out
            } catch (_: Exception) {
                ""
            }
        }

        val statPart = raw.substringBefore("===LOAD===").trim()
        val afterLoad = raw.substringAfter("===LOAD===", "")
        val loadPart = afterLoad.substringBefore("===MEM===").trim()
        val afterMem = afterLoad.substringAfter("===MEM===", "")
        val memPart = afterMem.substringBefore("===TOP===").trim()
        val topPart = afterMem.substringAfter("===TOP===", "").trim()

        var totalCpu = 0f
        val coreUsages = mutableListOf<Float>()
        for (line in statPart.lines()) {
            val cols = line.trim().split(Regex("\\s+"))
            if (cols.size >= 5 && cols[0].startsWith("cpu")) {
                val key = cols[0]
                val nums = cols.drop(1).mapNotNull { it.toLongOrNull() }
                if (nums.size >= 4) {
                    val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
                    val total = nums.sum()
                    val prev = prevCpuTicks[key]
                    prevCpuTicks[key] = idle to total
                    val usage = if (prev != null && total > prev.second) {
                        val dt = (total - prev.second).toFloat()
                        val di = (idle - prev.first).toFloat()
                        ((dt - di) / dt).coerceIn(0f, 1f)
                    } else 0f
                    if (key == "cpu") {
                        totalCpu = usage * 100f
                    } else {
                        coreUsages.add(usage)
                    }
                }
            }
        }

        if (coreUsages.isEmpty()) {
            val cores = Runtime.getRuntime().availableProcessors().coerceAtMost(12)
            for (i in 0 until cores) {
                val cur = java.io.File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
                    .takeIf { it.canRead() }?.readText()?.trim()?.toFloatOrNull()
                val max = java.io.File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
                    .takeIf { it.canRead() }?.readText()?.trim()?.toFloatOrNull()
                val ratio = if (cur != null && max != null && max > 0f) (cur / max).coerceIn(0.05f, 1f) else 0f
                coreUsages.add(ratio)
            }
            if (coreUsages.isNotEmpty()) {
                totalCpu = (coreUsages.sum() / coreUsages.size) * 100f
            }
        }

        val loadCols = loadPart.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val loadAvg = if (loadCols.size >= 3) "${loadCols[0]} ${loadCols[1]} ${loadCols[2]}" else "-"
        val tasksText = loadCols.getOrNull(3) ?: "-"

        var swapTotalKb = 0L
        var swapFreeKb = 0L
        for (line in memPart.lines()) {
            val cols = line.trim().split(Regex("\\s+"))
            if (cols.size >= 2) {
                when (cols[0]) {
                    "SwapTotal:" -> swapTotalKb = cols[1].toLongOrNull() ?: 0L
                    "SwapFree:" -> swapFreeKb = cols[1].toLongOrNull() ?: 0L
                }
            }
        }
        val swapTotalMb = swapTotalKb / 1024L
        val swapUsedMb = ((swapTotalKb - swapFreeKb).coerceAtLeast(0L)) / 1024L

        val upSec = SystemClock.elapsedRealtime() / 1000L
        val days = upSec / 86400L
        val hrs = (upSec % 86400L) / 3600L
        val mins = (upSec % 3600L) / 60L
        val secs = upSec % 60L
        val uptimeText = if (days > 0) {
            String.format(Locale.US, "%dd %02d:%02d:%02d", days, hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
        }

        val procs = mutableListOf<HtopProcessInfo>()
        for (line in topPart.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || !trimmed[0].isDigit()) continue
            val cols = trimmed.split(Regex("\\s+"))
            if (cols.size >= 5) {
                val pid = cols[0]
                val user = cols[1]
                val (cpuPct, memPct, cmd) = if (cols.size >= 12 && cols[8].contains(".")) {
                    Triple(cols[8], cols[9], cols.drop(11).joinToString(" "))
                } else {
                    Triple(cols[2], cols[3], cols.drop(4).joinToString(" "))
                }
                procs.add(HtopProcessInfo(pid, user, cpuPct, memPct, cmd.ifBlank { "?" }))
                if (procs.size >= 8) break
            }
        }

        _htopSnapshot.value = HtopSnapshot(
            cpuCores = coreUsages,
            totalCpuPct = totalCpu,
            loadAvg = loadAvg,
            tasksText = tasksText,
            swapUsedMb = swapUsedMb,
            swapTotalMb = swapTotalMb,
            uptimeText = uptimeText,
            processes = procs
        )
    }

    fun openDrawer() {
        _isVaultOpen.value = false
        _drawerSearchQuery.value = ""
        _isDrawerOpen.value = true
        captureAllWorkspacePreviews()
        refreshApps(force = false)
    }

    fun closeDrawer() {
        _isDrawerOpen.value = false
        _drawerSearchQuery.value = ""
    }

    private fun tryLaunchAppByQuery(query: String): String? {
        val q = query.trim().lowercase()
        val list = _androidApps.value
        val match = list.firstOrNull { it.label.lowercase() == q }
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
            viewModelScope.launch {
                if (activateDebianForActiveWorkspace()) {
                    _activeSession.value?.write("${app.execCommand}\r")
                }
            }
        } else {
            launchLinuxAppInOwnWindow(
                appName = app.name,
                execCmd = app.execCommand,
                desktopPath = app.desktopFilePath
            )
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
        viewModelScope.launch { shellManager.forceStopApp(app.packageName, shizukuManager) }
    }

    fun freezeFromDrawer(app: AppInfo) {
        viewModelScope.launch {
            shellManager.freezeApp(app.packageName, shizukuManager)
            refreshApps(force = true)
        }
    }

    fun uninstallFromDrawer(app: AppInfo) {
        closeDrawer()
        appRepository.uninstallApp(app.packageName)
    }
}
