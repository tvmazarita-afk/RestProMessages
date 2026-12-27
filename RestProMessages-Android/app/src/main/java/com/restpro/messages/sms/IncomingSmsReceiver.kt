package com.restpro.messages.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.restpro.messages.data.local.TransferDatabase
import com.restpro.messages.RestProMessagesApp
import com.restpro.messages.data.local.TransferEntity
import com.restpro.messages.sync.PairedTransferSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class IncomingSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isEmpty()) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = TransferDatabase.getInstance(appContext).transferDao()
                val grouped = messages.groupBy { it.originatingAddress.orEmpty() }
                var insertedAny = false

                for ((sender, parts) in grouped) {
                    val body = parts.joinToString("") { it.messageBody.orEmpty() }
                    if (body.isBlank()) continue
                    val parsed = TransferMessageParser.parse(sender, body) ?: continue
                    val transactionId = parsed.transactionId?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val entity = TransferEntity(
                        provider = parsed.provider,
                        amount = parsed.amount,
                        senderPhone = parsed.senderPhone.orEmpty(),
                        senderName = parsed.senderName.orEmpty(),
                        walletNumber = parsed.walletNumber.orEmpty(),
                        balance = parsed.balance.orEmpty(),
                        transactionDate = parsed.date.orEmpty(),
                        transactionTime = parsed.time.orEmpty(),
                        transactionId = transactionId,
                        rawMessage = parsed.originalBody,
                        receivedAt = parts.maxOfOrNull { it.timestampMillis } ?: System.currentTimeMillis(),
                        syncStatus = "PENDING"
                    )
                    val id = dao.insert(entity)
                    if (id != -1L) {
                        insertedAny = true
                        Log.i("RestProMessages", "Incoming transfer saved: " + parsed.provider)
                    } else {
                        Log.i("RestProMessages", "Duplicate transfer ignored: " + transactionId)
                    }
                }

                if (insertedAny) {
                    val app = appContext as RestProMessagesApp
                    val prefs = appContext.getSharedPreferences("restpro_messages", Context.MODE_PRIVATE)
                    // Pairing credentials are stored in PairingStore, not the legacy server_url preference.
                    // Queue the paired worker immediately after saving a newly received transfer.
                    if (prefs.getBoolean("auto_sync", true) && app.pairingStore.loadPairing() != null) {
                        PairedTransferSyncWorker.enqueueImmediate(appContext)
                    }
                }
            } catch (e: Exception) {
                Log.e("RestProMessages", "Failed to save incoming transfer", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
