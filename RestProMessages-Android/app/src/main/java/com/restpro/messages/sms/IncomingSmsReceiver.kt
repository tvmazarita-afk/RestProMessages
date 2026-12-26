package com.restpro.messages.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.restpro.messages.data.local.TransferDatabase
import com.restpro.messages.data.local.TransferEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class IncomingSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            return
        }

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)

        if (messages.isEmpty()) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {

            try {
                val database = TransferDatabase.getInstance(appContext)
                val dao = database.transferDao()

                // تجميع أجزاء الرسالة الواحدة
                val groupedMessages = messages.groupBy {
                    it.originatingAddress.orEmpty()
                }

                for ((sender, parts) in groupedMessages) {

                    val body = parts.joinToString("") {
                        it.messageBody.orEmpty()
                    }

                    if (body.isBlank()) continue

                    // تحليل الرسالة
                    val result = TransferMessageParser.parse(sender, body)
                        ?: continue

                    // لا نحفظ عملية بدون رقم عملية
                    val transactionId = result.transactionId
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: continue

                    val transfer = TransferEntity(

                        provider = result.provider,

                        amount = result.amount,

                        senderPhone = result.senderPhone.orEmpty(),

                        senderName = result.senderName.orEmpty(),

                        walletNumber = result.walletNumber.orEmpty(),

                        balance = result.balance.orEmpty(),

                        transactionDate = result.date.orEmpty(),

                        transactionTime = result.time.orEmpty(),

                        transactionId = transactionId,

                        rawMessage = result.originalBody,

                        receivedAt = parts.maxOfOrNull {
                            it.timestampMillis
                        } ?: System.currentTimeMillis(),

                        syncStatus = "PENDING"
                    )

                    // الحفظ مع منع تكرار رقم العملية
                    val insertedId = dao.insert(transfer)

                    if (insertedId != -1L) {

                        Log.i(
                            "RestProMessages",
                            "Incoming transfer saved: " +
                                "${result.provider}, amount=${result.amount}"
                        )

                    } else {

                        Log.i(
                            "RestProMessages",
                            "Duplicate transfer ignored: $transactionId"
                        )
                    }
                }

            } catch (e: Exception) {

                Log.e(
                    "RestProMessages",
                    "Failed to save incoming transfer",
                    e
                )

            } finally {

                pendingResult.finish()
            }
        }
    }
}
