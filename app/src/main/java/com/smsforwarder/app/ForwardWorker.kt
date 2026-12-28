package com.smsforwarder.app

import android.content.Context
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

/** Emails one SMS. Queued on disk, so it survives reboots and waits for a network connection. */
class ForwardWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val sender = inputData.getString("sender") ?: "unknown"
        val body = inputData.getString("body").orEmpty()
        val received = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.LONG)
            .format(Date(inputData.getLong("time", 0)))

        return try {
            Mailer.send(
                Settings(applicationContext).smtp,
                subject = "SMS from $sender",
                body = "$body\n\n--\nFrom: $sender\nReceived: $received\nPhone: ${Build.MANUFACTURER} ${Build.MODEL}\n",
                idempotencyKey = id.toString(),
            )
            ActivityLog.add(applicationContext, "✓ Forwarded SMS from $sender")
            Result.success()
        } catch (e: Exception) {
            val giveUp = runAttemptCount + 1 >= MAX_ATTEMPTS
            val next = if (giveUp) "gave up" else "will retry"
            ActivityLog.add(applicationContext, "✗ SMS from $sender ($next): ${Mailer.describe(e)}")
            if (giveUp) Result.failure() else Result.retry()
        }
    }

    companion object {
        /** 30 s doubling up to 5 h between attempts: keeps trying for roughly two days. */
        private const val MAX_ATTEMPTS = 20

        fun enqueue(context: Context, sender: String, body: String, time: Long) {
            val request = OneTimeWorkRequest.Builder(ForwardWorker::class.java)
                .setInputData(
                    Data.Builder().putString("sender", sender).putString("body", body).putLong("time", time).build()
                )
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            // Before Android 12 expedited work would need a foreground service and notification.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            // Wait for the disk write: the process may be killed once the receiver returns.
            WorkManager.getInstance(context).enqueue(request.build()).result.get(8, TimeUnit.SECONDS)
        }
    }
}
