package com.smsforwarder.app

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_SMS
import android.Manifest.permission.RECEIVE_SMS
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
import android.provider.Telephony
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import java.util.UUID
import kotlin.concurrent.thread

@SuppressLint("UseSwitchCompatOrMaterialCode")
class MainActivity : Activity() {
    private val settings by lazy { Settings(this) }
    private val smsPermissions = arrayOf(RECEIVE_SMS, READ_SMS)

    // Held in a field: SharedPreferences only keeps a weak reference to listeners.
    private val logListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == ActivityLog.KEY) showLog()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Switch>(R.id.enabled).apply {
            isChecked = settings.enabled
            setOnCheckedChangeListener { _, on -> settings.enabled = on; KeepAliveService.sync(this@MainActivity) }
        }
        if (savedInstanceState == null) showConfig(settings.smtp)

        val port = findViewById<EditText>(R.id.port)
        findViewById<CheckBox>(R.id.starttls).setOnClickListener {
            // Move between the standard ports, but leave a custom port alone.
            val startTls = (it as CheckBox).isChecked
            when (port.text.toString()) {
                "465" -> if (startTls) port.setText("587")
                "2465" -> if (startTls) port.setText("2587")
                "587", "25" -> if (!startTls) port.setText("465")
                "2587" -> if (!startTls) port.setText("2465")
            }
        }

        onClick(R.id.grantSms) { requestPermissions(smsPermissions, 1) }
        onClick(R.id.grantBattery) { requestBatteryExemption() }
        onClick(R.id.grantNotifications) {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(POST_NOTIFICATIONS), 2)
        }
        onClick(R.id.save) { save(); showResult(getString(R.string.saved)) }
        onClick(R.id.test) { sendTest() }
        onClick(R.id.forwardLast) { forwardLatest() }
    }

    override fun onResume() {
        super.onResume()
        settings.prefs.registerOnSharedPreferenceChangeListener(logListener)
        KeepAliveService.sync(this)
        showPermissions()
        showLog()
    }

    override fun onPause() {
        settings.prefs.unregisterOnSharedPreferenceChangeListener(logListener)
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        showPermissions()
        // After repeated denials (or a sideload restriction) Android stops showing the dialog.
        if (code == 1 && results.isNotEmpty() && !hasSms() && smsPermissions.none { shouldShowRequestPermissionRationale(it) }) {
            showResult(getString(R.string.sms_denied))
            startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private fun hasSms() = smsPermissions.all { checkSelfPermission(it) == PERMISSION_GRANTED }

    private fun hasNotifications() =
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(POST_NOTIFICATIONS) == PERMISSION_GRANTED

    private fun hasBattery() =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    @SuppressLint("BatteryLife") // sideloaded app whose whole job is timely background forwarding
    private fun requestBatteryExemption() =
        startActivity(Intent(ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))

    private fun showPermissions() {
        val sms = hasSms()
        val battery = hasBattery()
        val notifications = hasNotifications()
        findViewById<View>(R.id.grantSms).visibility = if (sms) View.GONE else View.VISIBLE
        findViewById<View>(R.id.grantBattery).visibility = if (battery) View.GONE else View.VISIBLE
        findViewById<View>(R.id.grantNotifications).visibility = if (notifications) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.permissionStatus)
            .setText(if (sms && battery && notifications) R.string.permissions_ok else R.string.permissions_missing)
    }

    private fun showConfig(c: SmtpConfig) {
        setText(R.id.host, c.host)
        setText(R.id.port, c.port.toString())
        findViewById<CheckBox>(R.id.starttls).isChecked = c.startTls
        setText(R.id.username, c.username)
        setText(R.id.password, c.password)
        setText(R.id.from, c.from)
        setText(R.id.to, c.to)
    }

    private fun save(): SmtpConfig {
        val config = SmtpConfig(
            host = text(R.id.host),
            port = text(R.id.port).toIntOrNull() ?: 0,
            startTls = findViewById<CheckBox>(R.id.starttls).isChecked,
            username = text(R.id.username),
            password = text(R.id.password),
            from = text(R.id.from),
            to = text(R.id.to),
        )
        settings.smtp = config
        return config
    }

    private fun sendTest() {
        val config = save()
        val button = findViewById<Button>(R.id.test)
        button.isEnabled = false
        showResult(getString(R.string.sending))
        thread {
            val result = try {
                Mailer.send(config, "SMS Forwarder test", "Your SMTP settings work.", UUID.randomUUID().toString())
                getString(R.string.test_ok)
            } catch (e: Exception) {
                "✗ ${Mailer.describe(e)}"
            }
            runOnUiThread {
                button.isEnabled = true
                showResult(result)
            }
        }
    }

    private fun forwardLatest() {
        if (!hasSms()) return showResult(getString(R.string.need_sms))
        save()
        showResult(getString(R.string.sending))
        thread {
            val result = try {
                contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                    null, null, "${Telephony.Sms.DATE} DESC",
                )?.use {
                    if (it.moveToFirst()) {
                        ForwardWorker.enqueue(this, it.getString(0) ?: "unknown", it.getString(1).orEmpty(), it.getLong(2))
                        getString(R.string.queued)
                    } else null
                } ?: getString(R.string.no_sms)
            } catch (e: Exception) {
                "✗ ${Mailer.describe(e)}"
            }
            runOnUiThread { showResult(result) }
        }
    }

    private fun showLog() {
        findViewById<TextView>(R.id.log).text =
            ActivityLog.read(this).ifEmpty { getString(R.string.none_yet) }
    }

    private fun showResult(message: String) {
        findViewById<TextView>(R.id.result).text = message
    }

    private fun onClick(id: Int, action: () -> Unit) = findViewById<View>(id).setOnClickListener { action() }
    private fun text(id: Int) = findViewById<EditText>(id).text.toString().trim()
    private fun setText(id: Int, value: String) = findViewById<EditText>(id).setText(value)
}
