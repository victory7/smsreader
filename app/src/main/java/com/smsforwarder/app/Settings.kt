package com.smsforwarder.app

import android.content.Context
import android.content.SharedPreferences

data class SmtpConfig(
    val host: String,
    val port: Int,
    val startTls: Boolean,
    val username: String,
    val password: String,
    val from: String,
    val to: String,
) {
    /** Returns what is missing, or null when the config can be used. */
    fun problem(): String? = when {
        host.isBlank() -> "Host is empty"
        port !in 1..65535 -> "Port is invalid"
        username.isBlank() -> "Username is empty"
        password.isBlank() -> "Password / API key is empty"
        from.isBlank() -> "From address is empty"
        to.isBlank() -> "Forward-to address is empty"
        else -> null
    }
}

/** App-private storage. Excluded from backups in the manifest. */
class Settings(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    var smtp: SmtpConfig
        get() = SmtpConfig(
            host = prefs.getString("host", null) ?: "smtp.resend.com",
            port = prefs.getInt("port", 465),
            startTls = prefs.getBoolean("starttls", false),
            username = prefs.getString("username", null) ?: "resend",
            password = prefs.getString("password", null).orEmpty(),
            from = prefs.getString("from", null).orEmpty(),
            to = prefs.getString("to", null).orEmpty(),
        )
        set(c) = prefs.edit()
            .putString("host", c.host).putInt("port", c.port).putBoolean("starttls", c.startTls)
            .putString("username", c.username).putString("password", c.password)
            .putString("from", c.from).putString("to", c.to)
            .apply()
}
