package com.smsforwarder.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlin.concurrent.thread

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!Settings(context).enabled) return

        // A long SMS arrives as several parts in one broadcast.
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        if (parts.isEmpty()) return
        val sender = parts[0].displayOriginatingAddress ?: "unknown"
        val body = parts.joinToString("") { it.displayMessageBody.orEmpty() }
        val time = System.currentTimeMillis()

        val pending = goAsync()
        thread {
            try {
                ForwardWorker.enqueue(context.applicationContext, sender, body, time)
            } catch (e: Exception) {
                ActivityLog.add(context, "✗ Could not queue SMS from $sender: ${Mailer.describe(e)}")
            } finally {
                pending.finish()
            }
        }
    }
}
