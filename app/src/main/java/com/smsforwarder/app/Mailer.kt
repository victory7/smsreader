package com.smsforwarder.app

import java.util.Date
import java.util.Properties
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

object Mailer {
    /** Sends one plain-text email. Blocking; throws on any failure. */
    fun send(config: SmtpConfig, subject: String, body: String, idempotencyKey: String) {
        config.problem()?.let { throw IllegalStateException(it) }

        val protocol = if (config.startTls) "smtp" else "smtps"
        val prefix = "mail.$protocol"
        val props = Properties().apply {
            put("$prefix.auth", "true")
            put("$prefix.connectiontimeout", "20000")
            put("$prefix.timeout", "30000")
            put("$prefix.writetimeout", "30000")
            // JavaMail does not verify the server's hostname unless asked to.
            put("$prefix.ssl.checkserveridentity", "true")
            if (config.startTls) {
                put("$prefix.starttls.enable", "true")
                put("$prefix.starttls.required", "true") // never fall back to plain text
            }
        }
        val session = Session.getInstance(props)
        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(config.from, true))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(config.to, true))
            setSubject(subject.replace(Regex("\\p{Cntrl}"), " "), "UTF-8")
            setText(body, "UTF-8")
            sentDate = Date()
            // Resend drops repeats of the same key, so a retry cannot create a duplicate email.
            setHeader("Resend-Idempotency-Key", idempotencyKey)
            saveChanges()
        }
        session.getTransport(protocol).use { transport ->
            transport.connect(config.host, config.port, config.username, config.password)
            transport.sendMessage(message, message.allRecipients)
        }
    }

    /** Readable one-line reason, including the server's own reply. */
    fun describe(e: Throwable): String =
        generateSequence(e) { it.cause }
            .mapNotNull { it.message?.trim()?.takeIf(String::isNotEmpty) }
            .distinct().take(2).joinToString(" / ")
            .ifEmpty { e.javaClass.simpleName }
}
