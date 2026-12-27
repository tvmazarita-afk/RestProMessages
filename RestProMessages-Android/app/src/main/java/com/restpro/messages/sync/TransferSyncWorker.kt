package com.restpro.messages.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.restpro.messages.data.local.TransferDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class TransferSyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences("restpro_messages", Context.MODE_PRIVATE)
        val baseUrl = prefs.getString("server_url", "").orEmpty().trim().trimEnd('/')
        val pairingCode = prefs.getString("pairing_code", "").orEmpty()
        if (baseUrl.isBlank() || pairingCode.length != 8 || !prefs.getBoolean("auto_sync", true)) return@withContext Result.success()

        val dao = TransferDatabase.getInstance(applicationContext).transferDao()
        val pending = dao.getPendingTransfers()
        if (pending.isEmpty()) return@withContext Result.success()

        for (transfer in pending) {
            var connection: HttpURLConnection? = null
            try {
                val endpoint = URL(baseUrl + "/api/messages/transfers")
                connection = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 12000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("X-RestPro-Pairing-Code", pairingCode)
                }
                val payload = JSONObject().apply {
                    put("provider", transfer.provider)
                    put("amount", transfer.amount)
                    put("currency", transfer.currency)
                    put("senderPhone", transfer.senderPhone)
                    put("senderName", transfer.senderName)
                    put("walletNumber", transfer.walletNumber)
                    put("balance", transfer.balance)
                    put("transactionDate", transfer.transactionDate)
                    put("transactionTime", transfer.transactionTime)
                    put("transactionId", transfer.transactionId)
                    put("rawMessage", transfer.rawMessage)
                    put("receivedAt", transfer.receivedAt)
                }
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                if (connection.responseCode in 200..299) dao.updateSyncStatus(transfer.transactionId, "SYNCED")
                else return@withContext Result.retry()
            } catch (_: Exception) {
                return@withContext Result.retry()
            } finally {
                connection?.disconnect()
            }
        }
        Result.success()
    }
}
