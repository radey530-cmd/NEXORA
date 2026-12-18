package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import rikka.shizuku.Shizuku

sealed class ShizukuState {
    data object Offline : ShizukuState()
    data object WaitingPermission : ShizukuState()
    data object Binding : ShizukuState()
    data object Verifying : ShizukuState()
    data class Connected(val uid: Int, val identityLine: String) : ShizukuState()
    data class Failed(val reason: String) : ShizukuState()
}

data class ShizukuProofEntry(
    val command: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val readBack: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class ShizukuSelfCheck(
    val shizukuInstalled: Boolean = false,
    val binderAlive: Boolean = false,
    val permissionGranted: Boolean = false,
    val userServiceBound: Boolean = false,
    val probeExitZero: Boolean = false,
    val summaryReason: String = "Not checked yet"
)

/**
 * Full-surface real Shizuku manager:
 * pingBinder -> checkSelfPermission -> requestPermission -> onResume re-check ->
 * bindUserService (explicit ComponentName) -> probe("id") exit=0 -> Connected.
 */
class ShizukuManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<ShizukuState>(ShizukuState.Offline)
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    private val _proofLogs = MutableStateFlow<List<ShizukuProofEntry>>(emptyList())
    val proofLogs: StateFlow<List<ShizukuProofEntry>> = _proofLogs.asStateFlow()

    private val _selfCheck = MutableStateFlow(ShizukuSelfCheck())
    val selfCheck: StateFlow<ShizukuSelfCheck> = _selfCheck.asStateFlow()

    private var remoteService: INexoraShizukuService? = null
    private var listenersRegistered = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, NexoraShizukuUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("nexora_shizuku")
            .debuggable(BuildConfig.DEBUG)
            .version(1)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        remoteService = null
        _state.value = ShizukuState.Offline
        refreshSelfCheck("Shizuku binder died; waiting for reconnection")
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        evaluateAndBind()
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_PERMISSION_REQ_CODE) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                bindServiceInternal()
            } else {
                _state.value = ShizukuState.Failed("Shizuku permission denied by user")
                refreshSelfCheck("Permission denied")
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) {
                _state.value = ShizukuState.Failed("Null or dead UserService binder")
                refreshSelfCheck("UserService binder dead")
                return
            }
            remoteService = INexoraShizukuService.Stub.asInterface(binder)
            _state.value = ShizukuState.Verifying
            scope.launch {
                verifyConnectionWithProbe()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteService = null
            _state.value = ShizukuState.Offline
            refreshSelfCheck("UserService disconnected")
        }
    }

    fun registerListeners() {
        if (listenersRegistered) return
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
            listenersRegistered = true
        }
    }

    fun unregisterListeners() {
        if (!listenersRegistered) return
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            listenersRegistered = false
        }
    }

    fun isShizukuAppInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        }.getOrDefault(false)
    }

    fun evaluateAndBind() {
        registerListeners()
        val installed = isShizukuAppInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            _state.value = ShizukuState.Offline
            _selfCheck.value = ShizukuSelfCheck(
                shizukuInstalled = installed,
                binderAlive = false,
                summaryReason = if (installed) "Shizuku installed, service not running" else "Shizuku not installed (optional)"
            )
            return
        }

        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!granted) {
            _state.value = ShizukuState.WaitingPermission
            _selfCheck.value = ShizukuSelfCheck(
                shizukuInstalled = installed,
                binderAlive = true,
                permissionGranted = false,
                summaryReason = "Shizuku running — tap Grant Permission"
            )
            return
        }

        if (remoteService == null) {
            bindServiceInternal()
        } else {
            scope.launch { verifyConnectionWithProbe() }
        }
    }

    fun requestShizukuPermission() {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            _state.value = ShizukuState.Offline
            refreshSelfCheck("Cannot request permission while Shizuku binder is offline")
            return
        }
        _state.value = ShizukuState.WaitingPermission
        runCatching { Shizuku.requestPermission(SHIZUKU_PERMISSION_REQ_CODE) }
            .onFailure {
                _state.value = ShizukuState.Failed(it.message ?: "requestPermission failed")
            }
    }

    private fun bindServiceInternal() {
        _state.value = ShizukuState.Binding
        runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }.onFailure { err ->
            _state.value = ShizukuState.Failed("bindUserService failed: ${err.message}")
            refreshSelfCheck("bindUserService error: ${err.message}")
        }
    }

    private fun verifyConnectionWithProbe() {
        val svc = remoteService ?: return
        val resultJson = runCatching { svc.execCommand("id") }.getOrElse { err ->
            _state.value = ShizukuState.Failed("Probe error: ${err.message}")
            refreshSelfCheck("Probe failed: ${err.message}")
            return
        }
        val parsed = runCatching { JSONObject(resultJson) }.getOrNull()
        val exitCode = parsed?.optInt("exitCode", -1) ?: -1
        val stdout = parsed?.optString("stdout")?.trim().orEmpty()
        val stderr = parsed?.optString("stderr")?.trim().orEmpty()
        appendProof(ShizukuProofEntry("id", exitCode, stdout, stderr, readBack = "uid=${runCatching { svc.uid }.getOrDefault(-1)}"))

        if (exitCode == 0) {
            val uid = runCatching { svc.uid }.getOrDefault(-1)
            _state.value = ShizukuState.Connected(uid, stdout)
            _selfCheck.value = ShizukuSelfCheck(
                shizukuInstalled = isShizukuAppInstalled(),
                binderAlive = true,
                permissionGranted = true,
                userServiceBound = true,
                probeExitZero = true,
                summaryReason = "Connected & verified ($stdout)"
            )
        } else {
            _state.value = ShizukuState.Failed("id probe exited with $exitCode: $stderr")
            refreshSelfCheck("Probe exit=$exitCode")
        }
    }

    fun applyDeliveryOptimization() {
        val pkg = context.packageName
        scope.launch {
            runCommandWithReadBack(
                command = "cmd deviceidle whitelist +$pkg",
                readBackCommand = "dumpsys deviceidle whitelist | grep $pkg"
            )
            runCommandWithReadBack(
                command = "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow",
                readBackCommand = "cmd appops get $pkg RUN_ANY_IN_BACKGROUND"
            )
        }
    }

    fun runNetworkDiagnostics() {
        scope.launch {
            runCommandWithReadBack("dumpsys connectivity", "")
            runCommandWithReadBack("dumpsys netstats", "")
        }
    }

    private fun runCommandWithReadBack(command: String, readBackCommand: String) {
        val svc = remoteService ?: run {
            appendProof(ShizukuProofEntry(command, -1, "", "Service not connected"))
            return
        }
        val res = runCatching { JSONObject(svc.execCommand(command)) }.getOrNull()
        val readBack = if (readBackCommand.isNotBlank()) {
            runCatching { JSONObject(svc.execCommand(readBackCommand)).optString("stdout").trim() }.getOrDefault("")
        } else ""
        appendProof(
            ShizukuProofEntry(
                command = command,
                exitCode = res?.optInt("exitCode", -1) ?: -1,
                stdout = res?.optString("stdout")?.trim().orEmpty(),
                stderr = res?.optString("stderr")?.trim().orEmpty(),
                readBack = readBack
            )
        )
    }

    private fun appendProof(entry: ShizukuProofEntry) {
        _proofLogs.value = (listOf(entry) + _proofLogs.value).take(30)
    }

    private fun refreshSelfCheck(reason: String) {
        val binder = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val perm = binder && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        _selfCheck.value = ShizukuSelfCheck(
            shizukuInstalled = isShizukuAppInstalled(),
            binderAlive = binder,
            permissionGranted = perm,
            userServiceBound = remoteService != null,
            probeExitZero = _state.value is ShizukuState.Connected,
            summaryReason = reason
        )
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQ_CODE = 9042
    }
}
