package com.restpro.messages.ui

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.restpro.messages.BuildConfig
import com.restpro.messages.RestProMessagesApp
import com.restpro.messages.network.ApiResult
import com.restpro.messages.network.DiscoveredRestProServer
import com.restpro.messages.network.PairingConfirmRequest
import com.restpro.messages.network.PairingInitiateRequest
import com.restpro.messages.security.DeviceRemoteConfig
import com.restpro.messages.security.PairingCredentials
import com.restpro.messages.sync.PairedTransferSyncWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ActivePairingSession(
    val baseUrl: String, val serverId: String, val serverName: String,
    val fingerprint: String, val sessionId: String, val verificationCode: String,
    val phoneConfirmed: Boolean = false
)
data class MessagesUiState(
    val pairing: PairingCredentials? = null,
    val config: DeviceRemoteConfig = DeviceRemoteConfig(),
    val host: String = "", val code: String = "", val deviceName: String = "",
    val activeSession: ActivePairingSession? = null,
    val busy: Boolean = false, val status: String? = null, val error: String? = null,
    val connected: Boolean = false, val lastSync: Long = 0L, val lastError: String? = null
)

class MessagesViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RestProMessagesApp
    private val store = app.pairingStore
    private val api = app.apiClient
    private val _state = MutableStateFlow(MessagesUiState(
        pairing = store.loadPairing(), config = store.loadConfig(),
        host = store.getManualHost(), deviceName = store.getDeviceName(),
        lastSync = store.getLastSync(), lastError = store.getLastError()
    ))
    val state = _state.asStateFlow()
    val discoveredServers = app.mdnsDiscovery.servers

    init {
        if (store.loadPairing() == null) app.mdnsDiscovery.startDiscovery() else refreshConnection()
    }
    override fun onCleared() { app.mdnsDiscovery.stopDiscovery(); super.onCleared() }

    fun updateHost(v: String) { _state.value = _state.value.copy(host = v) }
    fun updateCode(v: String) { _state.value = _state.value.copy(code = v.filter(Char::isDigit).take(8)) }
    fun updateDeviceName(v: String) { _state.value = _state.value.copy(deviceName = v) }
    fun selectServer(server: DiscoveredRestProServer) {
        val host = "${server.host}:${server.port}"
        store.setManualHost(host)
        _state.value = _state.value.copy(host = host, status = "تم العثور على الكمبيوتر: ${server.serviceName}")
    }
    private fun baseUrl(): String? = _state.value.host.trim()
        .removePrefix("https://").removePrefix("http://").trimEnd('/')
        .takeIf { it.isNotBlank() }?.let { "https://$it" }

    fun initiatePairing() {
        if (_state.value.activeSession != null) {
            _state.value = _state.value.copy(error = "يوجد طلب اقتران قيد الانتظار بالفعل.")
            return
        }
        if (store.loadPairing() != null) { _state.value = _state.value.copy(error = "الهاتف مقترن بالفعل."); return }
        val url = baseUrl()
        if (url == null) { _state.value = _state.value.copy(error = "أدخل IP والمنفذ أو اختر الكمبيوتر المكتشف."); return }
        val code = _state.value.code
        if (code.length != 8) { _state.value = _state.value.copy(error = "كود الاقتران يجب أن يتكون من 8 أرقام."); return }
        store.setManualHost(_state.value.host)
        if (_state.value.deviceName.isNotBlank()) store.setDeviceName(_state.value.deviceName)
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, error = null, status = "جاري التحقق من الكمبيوتر...")
            val healthResult = api.checkHealthForPairing(url) {}
            val (health, fingerprint) = when (healthResult) {
                is ApiResult.Success -> healthResult.data
                is ApiResult.HttpError -> { _state.value = _state.value.copy(busy = false, error = healthResult.message); return@launch }
                is ApiResult.NetworkError -> { _state.value = _state.value.copy(busy = false, error = healthResult.message); return@launch }
            }
            if (!health.status.equals("OK", true) || health.serverId.isBlank() || health.protocolVersion != "2.0") {
                _state.value = _state.value.copy(busy = false, error = "إصدار RestPro غير متوافق؛ المطلوب API v2.0.")
                return@launch
            }
            val request = PairingInitiateRequest(
                pairingCode = code, deviceId = store.getOrCreateDeviceId(),
                deviceName = store.getDeviceName(), deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                appVersion = BuildConfig.VERSION_NAME
            )
            when (val result = api.initiatePairing(url, fingerprint, request)) {
                is ApiResult.Success -> {
                    val d = result.data
                    if (d.serverId != health.serverId || d.serverId.isBlank()) {
                        _state.value = _state.value.copy(busy = false, error = "هوية الخادم غير متطابقة.")
                    } else {
                        _state.value = _state.value.copy(busy = false, activeSession = ActivePairingSession(
                            url, d.serverId, d.serverName.ifBlank { health.serverName },
                            fingerprint, d.pairingSessionId, d.verificationCode
                        ), status = "راجع كود التحقق وأكّد الاقتران من الكمبيوتر والهاتف.")
                    }
                }
                is ApiResult.HttpError -> _state.value = _state.value.copy(busy = false, error = result.message)
                is ApiResult.NetworkError -> _state.value = _state.value.copy(busy = false, error = result.message)
            }
        }
    }

    fun confirmOnPhone(approved: Boolean) {
        val s = _state.value.activeSession ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, error = null)
            when (val result = api.confirmPairing(s.baseUrl, s.fingerprint,
                PairingConfirmRequest(s.sessionId, store.getOrCreateDeviceId(), s.verificationCode, approved))) {
                is ApiResult.Success -> {
                    if (!approved) { _state.value = _state.value.copy(busy = false, activeSession = null, status = "تم إلغاء طلب الاقتران."); return@launch }
                    val d = result.data
                    if (d.status == "APPROVED" && !d.deviceToken.isNullOrBlank()) {
                        finishPairing(s, d.deviceId ?: store.getOrCreateDeviceId(), d.deviceToken, d.config)
                    } else {
                        _state.value = _state.value.copy(busy = false, activeSession = s.copy(phoneConfirmed = true), status = "تم تأكيد الهاتف. في انتظار موافقة الكمبيوتر...")
                        pollApproval(s)
                    }
                }
                is ApiResult.HttpError -> _state.value = _state.value.copy(busy = false, error = result.message)
                is ApiResult.NetworkError -> _state.value = _state.value.copy(busy = false, error = result.message)
            }
        }
    }

    private fun pollApproval(s: ActivePairingSession) {
        viewModelScope.launch {
            repeat(60) {
                delay(2000)
                if (_state.value.activeSession?.sessionId != s.sessionId) return@launch
                when (val r = api.pollPairingStatus(s.baseUrl, s.fingerprint, s.sessionId)) {
                    is ApiResult.Success -> {
                        val d = r.data
                        if (d.status == "APPROVED" && !d.deviceToken.isNullOrBlank()) {
                            if (d.serverId != s.serverId || d.deviceId != store.getOrCreateDeviceId()) {
                                _state.value = _state.value.copy(busy = false, activeSession = null, error = "بيانات جلسة الاقتران غير متطابقة.")
                                return@launch
                            }
                            finishPairing(s, d.deviceId ?: store.getOrCreateDeviceId(), d.deviceToken, d.config)
                            return@launch
                        }
                        if (d.status == "REJECTED" || d.status == "EXPIRED") {
                            _state.value = _state.value.copy(busy = false, activeSession = null, error = if (d.status == "EXPIRED") "انتهت صلاحية الاقتران." else "تم رفض الاقتران.")
                            return@launch
                        }
                    }
                    else -> Unit
                }
            }
            if (_state.value.activeSession?.sessionId == s.sessionId)
                _state.value = _state.value.copy(busy = false, error = "انتهت مهلة انتظار موافقة الكمبيوتر.")
        }
    }

    private fun finishPairing(s: ActivePairingSession, deviceId: String, token: String,
        config: com.restpro.messages.network.RemoteDeviceConfigDto?) {
        val credentials = PairingCredentials(deviceId, store.getDeviceName(), token, s.serverId,
            s.serverName, s.baseUrl, s.fingerprint, System.currentTimeMillis())
        store.savePairing(credentials)
        if (config != null) store.saveConfig(DeviceRemoteConfig(transfersEnabled = config.transfersEnabled, configVersion = config.configVersion, updatedAtEpochMs = System.currentTimeMillis()))
        store.setLastSync(System.currentTimeMillis()); store.setLastError(null)
        app.mdnsDiscovery.stopDiscovery()
        _state.value = _state.value.copy(pairing = credentials, config = store.loadConfig(),
            activeSession = null, code = "", busy = false, connected = true,
            lastSync = store.getLastSync(), lastError = null, status = "تم اقتران الهاتف بنجاح.", error = null)
        PairedTransferSyncWorker.enqueueImmediate(app)
    }

    fun refreshConnection() {
        viewModelScope.launch {
            val p = store.loadPairing() ?: return@launch
            _state.value = _state.value.copy(busy = true)
            when (val r = api.fetchDeviceStatus(p.serverBaseUrl, p.serverCertSha256Pin, p.deviceToken)) {
                is ApiResult.Success -> {
                    val d = r.data
                    if (d.deviceId != p.deviceId || d.serverId != p.serverId) {
                        _state.value = _state.value.copy(busy = false, connected = false, error = "بيانات الكمبيوتر لا تطابق الاقتران.")
                    } else if (d.status.equals("REVOKED", true) || d.unpairCommand) {
                        store.clearPairingFromAuthorizedServerRevocation()
                        _state.value = _state.value.copy(busy = false, pairing = null, connected = false, status = "تم إلغاء الاقتران من الكمبيوتر.")
                        app.mdnsDiscovery.startDiscovery()
                    } else {
                        d.config?.let { store.saveConfig(DeviceRemoteConfig(transfersEnabled = it.transfersEnabled, configVersion = it.configVersion, updatedAtEpochMs = System.currentTimeMillis())) }
                        _state.value = _state.value.copy(busy = false, connected = d.status.equals("ACTIVE", true),
                            config = store.loadConfig(), lastSync = store.getLastSync(), lastError = store.getLastError(), error = null)
                        PairedTransferSyncWorker.enqueueImmediate(app)
                    }
                }
                is ApiResult.HttpError -> {
                    if (r.code == 401 && r.errorCode == "DEVICE_REVOKED") {
                        store.clearPairingFromAuthorizedServerRevocation()
                        _state.value = _state.value.copy(busy = false, pairing = null, connected = false, status = "تم إلغاء الاقتران من الكمبيوتر.")
                        app.mdnsDiscovery.startDiscovery()
                    } else _state.value = _state.value.copy(busy = false, connected = false, error = r.message)
                }
                is ApiResult.NetworkError -> _state.value = _state.value.copy(busy = false, connected = false, error = r.message)
            }
        }
    }
    fun syncNow() { PairedTransferSyncWorker.enqueueImmediate(app); refreshConnection() }
}
