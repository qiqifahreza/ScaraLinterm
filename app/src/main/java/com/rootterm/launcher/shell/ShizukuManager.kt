package com.rootterm.launcher.shell

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.rootterm.launcher.IShizukuShellService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    UNAVAILABLE,
    NEED_PERMISSION,
    CONNECTED
}

class ShizukuManager(private val context: Context) {

    companion object {
        private const val REQ_CODE_SHIZUKU = 4739
    }

    private val _status = MutableStateFlow(ShizukuStatus.UNAVAILABLE)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var shellService: IShizukuShellService? = null
    private var isBound = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShizukuShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_shell")
            .debuggable(false)
            .version(2)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            shellService = IShizukuShellService.Stub.asInterface(service)
            isBound = true
            _status.value = ShizukuStatus.CONNECTED
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shellService = null
            isBound = false
            refreshState()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
        isBound = false
        _status.value = ShizukuStatus.UNAVAILABLE
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQ_CODE_SHIZUKU && grantResult == PackageManager.PERMISSION_GRANTED) {
            bindServiceIfReady()
        } else {
            refreshState()
        }
    }

    fun register() {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
            refreshState()
        } catch (_: Throwable) {
        }
    }

    fun unregister() {
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            if (isBound) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
                isBound = false
            }
        } catch (_: Throwable) {
        }
    }

    fun refreshState() {
        try {
            if (!Shizuku.pingBinder()) {
                _status.value = ShizukuStatus.UNAVAILABLE
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                if (shellService != null) {
                    _status.value = ShizukuStatus.CONNECTED
                } else {
                    bindServiceIfReady()
                }
            } else {
                _status.value = ShizukuStatus.NEED_PERMISSION
            }
        } catch (_: Throwable) {
            _status.value = ShizukuStatus.UNAVAILABLE
        }
    }

    fun isShizukuAppInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun requestPermission() {
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(REQ_CODE_SHIZUKU)
            }
        } catch (_: Throwable) {
        }
    }

    private fun bindServiceIfReady() {
        try {
            if (!isBound && Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            ) {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            }
        } catch (_: Throwable) {
        }
    }

    fun isConnected(): Boolean = shellService != null && _status.value == ShizukuStatus.CONNECTED

    suspend fun runAdbCommand(command: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext false to "Shizuku service is not connected"
        try {
            val out = svc.exec(command)
            true to out.trim()
        } catch (e: Exception) {
            false to (e.message ?: "Shizuku execution failed")
        }
    }
}
