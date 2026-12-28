package com.smsforwarder.app

import android.content.Context
import java.text.DateFormat
import java.util.Date

/** Last few forwarding results, shown in the app. Never contains message text. */
object ActivityLog {
    const val KEY = "log"
    private const val MAX_LINES = 30

    @Synchronized
    fun add(context: Context, line: String) {
        val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date())
        val prefs = Settings(context).prefs
        val lines = listOf("$time  ${line.replace('\n', ' ')}") + read(context).lines().filter { it.isNotBlank() }
        prefs.edit().putString(KEY, lines.take(MAX_LINES).joinToString("\n")).apply()
    }

    fun read(context: Context): String = Settings(context).prefs.getString(KEY, null).orEmpty()
}
