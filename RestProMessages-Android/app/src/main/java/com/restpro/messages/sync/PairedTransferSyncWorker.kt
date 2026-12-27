package com.restpro.messages.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.restpro.messages.RestProMessagesApp
import com.restpro.messages.data.local.TransferEntity
import com.restpro.messages.network.ApiResult
import com.restpro.messages.network.RemoteDeviceConfigDto
import com.restpro.messages.network.TransferIngestRequest
import com.restpro.messages.security.DeviceRemoteConfig
import java.time.Instant
import java.util.concurrent.TimeUnit

class PairedTransferSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val outcome = runSync(applicationContext as RestProMessagesApp)
        return if (outcome.second) Result.retry() else Result.success()
    }

    companion object {
        private const val IMMEDIATE = "restpro_messages_sync_immediate"
        private const val PERIODIC = "restpro_messages_sync_periodic"

        fun enqueueImmediate(context: Context) {
            val request = OneTimeWorkRequestBuilder<PairedTransferSyncWorker>()
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        fun ensurePeriodicScheduled(context: Context) {
            val request = PeriodicWorkRequestBuilder<PairedTransferSyncWorker>(15, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }

        private fun applyConfig(app: RestProMessagesApp, dto: RemoteDeviceConfigDto) {
            val current = app.pairingStore.loadConfig()
            if (dto.configVersion >= current.configVersion) {
                app.pairingStore.saveConfig(DeviceRemoteConfig(transfersEnabled = dto.transfersEnabled, configVersion = dto.configVersion, updatedAtEpochMs = System.currentTimeMillis()))
            }
        }

        suspend fun runSync(app: RestProMessagesApp): Pair<Boolean, Boolean> {
            val dao = app.database.transferDao()
            val store = app.pairingStore
            val api = app.apiClient
            val pairing = store.loadPairing() ?: return false to false

            when (val status = api.fetchDeviceStatus(pairing.serverBaseUrl, pairing.serverCertSha256Pin, pairing.deviceToken)) {
                is ApiResult.Success -> {
                    val data = status.data
                    if (data.deviceId != pairing.deviceId || data.serverId != pairing.serverId) {
                        store.setLastError("هوية الكمبيوتر أو الهاتف في استجابة الحالة لا تطابق بيانات الاقتران.")
                        return false to true
                    }
                    if (data.status.equals("REVOKED", true) || data.unpairCommand) {
                        store.clearPairingFromAuthorizedServerRevocation()
                        return true to false
                    }
                    if (!data.status.equals("ACTIVE", true)) {
                        store.setLastError("حالة الجهاز على الكمبيوتر ليست ACTIVE: ${data.status}")
                        return false to true
                    }
                    data.config?.let { applyConfig(app, it) }
                }
                is ApiResult.HttpError -> {
                    if (status.code == 401 && status.errorCode == "DEVICE_REVOKED") {
                        store.clearPairingFromAuthorizedServerRevocation()
                        return true to false
                    }
                    store.setLastError("خطأ فحص حالة الجهاز (${status.code}): ${status.message}")
                    return false to true
                }
                is ApiResult.NetworkError -> {
                    store.setLastError("تعذر الوصول للكمبيوتر: ${status.message}")
                    return false to true
                }
            }

            when (val config = api.fetchDeviceConfig(pairing.serverBaseUrl, pairing.serverCertSha256Pin, pairing.deviceToken)) {
                is ApiResult.Success -> {
                    if (config.data.deviceId != pairing.deviceId) {
                        store.setLastError("معرّف الهاتف في استجابة الإعدادات غير مطابق.")
                        return false to true
                    }
                    if (config.data.status.equals("REVOKED", true) || config.data.unpairCommand) {
                        store.clearPairingFromAuthorizedServerRevocation()
                        return true to false
                    }
                    if (!config.data.status.equals("ACTIVE", true)) {
                        store.setLastError("حالة إعدادات الجهاز ليست ACTIVE.")
                        return false to true
                    }
                    applyConfig(app, config.data.config)
                }
                is ApiResult.HttpError -> {
                    if (config.code == 401 && config.errorCode == "DEVICE_REVOKED") {
                        store.clearPairingFromAuthorizedServerRevocation()
                        return true to false
                    }
                    store.setLastError("تعذر جلب إعدادات الجهاز (${config.code}): ${config.message}")
                    return false to true
                }
                is ApiResult.NetworkError -> {
                    store.setLastError("تعذر جلب إعدادات الجهاز: ${config.message}")
                    return false to true
                }
            }

            if (!store.loadConfig().transfersEnabled) {
                store.setLastSync(System.currentTimeMillis())
                store.setLastError(null)
                return true to false
            }

            var retry = false
            var lastError: String? = null
            for (item in dao.getPendingTransfers()) {
                dao.updateSyncStatus(item.transactionId, "SENDING")
                when (val response = api.sendTransfer(
                    pairing.serverBaseUrl, pairing.serverCertSha256Pin, pairing.deviceToken,
                    item.toIngestRequest(pairing.deviceId, 1)
                )) {
                    is ApiResult.Success -> {
                        val ack = response.data
                        if (ack.transferId == item.transactionId &&
                            (ack.status.equals("ACCEPTED", true) || ack.status.equals("DUPLICATE", true))) {
                            dao.updateSyncStatus(item.transactionId, "SYNCED")
                        } else {
                            dao.updateSyncStatus(item.transactionId, "PENDING")
                            retry = true
                            lastError = "رد تأكيد تحويل غير مطابق: ${ack.transferId} / ${ack.status}"
                        }
                    }
                    is ApiResult.HttpError -> {
                        if (response.code == 401 && response.errorCode == "DEVICE_REVOKED") {
                            store.clearPairingFromAuthorizedServerRevocation()
                            return true to false
                        }
                        dao.updateSyncStatus(item.transactionId, "PENDING")
                        retry = true
                        lastError = "رفض إرسال التحويل (${response.code}): ${response.message}"
                    }
                    is ApiResult.NetworkError -> {
                        dao.updateSyncStatus(item.transactionId, "PENDING")
                        retry = true
                        lastError = "خطأ شبكة أثناء إرسال التحويل: ${response.message}"
                    }
                }
                if (retry) break
            }
            store.setLastSync(System.currentTimeMillis())
            store.setLastError(lastError)
            return true to (retry || dao.getPendingTransfers().isNotEmpty())
        }

        private fun TransferEntity.toIngestRequest(deviceId: String, attempt: Int) = TransferIngestRequest(
            transferId = transactionId,
            sourceApp = provider,
            packageName = "com.restpro.messages",
            amount = amount.toDoubleOrNull(),
            currency = currency,
            senderName = senderName.ifBlank { null },
            senderPhone = senderPhone.ifBlank { null },
            referenceNumber = transactionId,
            occurredAt = Instant.ofEpochMilli(receivedAt).toString(),
            rawTitle = senderName.ifBlank { provider },
            rawText = rawMessage,
            deviceId = deviceId,
            attempt = attempt
        )
    }
}
