package com.restpro.messages.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log

class IncomingSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        for (message in messages) {
            val sender = message.originatingAddress.orEmpty()
            val body = message.messageBody.orEmpty()
            val result = TransferMessageParser.parse(sender, body)
            if (result != null) {
                Log.i(
                    "RestProMessages",
                    "Recognized incoming ${result.provider} transfer: " +
                        "amount=${result.amount}, transactionId=${result.transactionId}"
                )
                // TODO: persist to local database, then sync reliably with RestPro desktop.
            }
        }
    }
}
