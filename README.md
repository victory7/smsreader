# SMS Forwarder

A small Android app that forwards every incoming SMS to your email over SMTP. It is preconfigured for [Resend](https://resend.com) and works with other SMTP servers that use a username and password.

- Android 9 (API 28) and newer
- No server, account or analytics: messages go straight from the phone to your SMTP server
- All settings are entered in the app

## Features

- Forwards long (multi-part) and Unicode messages as one email
- Queues messages on disk: they wait for a connection and survive reboots
- Retries failed sends with increasing delays, for roughly two days
- Runs in deep sleep (Doze), with a silent ongoing notification that keeps the app alive and shows the latest result
- Starts again after a reboot or app update
- Always encrypted: SSL/TLS or required STARTTLS, with certificate and hostname checks
- Buttons to send a test email and to forward the latest SMS

## Setup

1. Install the APK and open the app.
2. Tap each permission button shown:
   - **Allow SMS access**
   - **Allow running in background**
   - **Allow notification** (Android 13 and newer)
3. Fill in the SMTP settings.
4. Tap **Save and send test email**.

If Android says the SMS setting is restricted, open App info → ⋮ → **Allow restricted settings**, then allow SMS under Permissions.

### Resend settings

| Field | Value |
|---|---|
| Host | `smtp.resend.com` |
| Port | `465` or `2465` (SSL/TLS), `587` or `2587` (STARTTLS) |
| Username | `resend` |
| Password | Your Resend API key; one limited to sending is enough |
| From | An address on a domain you verified in Resend |
| Forward to | One or more addresses, separated by commas |

For other providers, use the host, port and credentials they give you. Tick **Use STARTTLS** for ports 25, 587 and 2587.

## Permissions

| Permission | Why |
|---|---|
| `RECEIVE_SMS` | Get new messages as they arrive |
| `READ_SMS` | The "Forward the latest SMS now" button |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Send email when a connection is available |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `WAKE_LOCK` | Send while the phone is asleep |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS` | Keep-alive service and its notification |
| `RECEIVE_BOOT_COMPLETED` | Start again after a reboot |

## Limitations

- MMS and RCS chat messages are not forwarded.
- SMS that arrive after a reboot but before the first unlock are not forwarded.
- **Force stop** in Android settings stops forwarding until the app is opened again.
- Android 17 can delay other apps' access to messages containing one-time codes by three hours. The app targets API 36 to avoid most of this; keep that in mind before raising `targetSdk`.
- Some manufacturers, including Samsung, put apps to sleep on their own. If forwarding stops, remove the app from the phone's list of sleeping apps.

## Privacy and security

- Forwarded messages can include bank and login codes. Check the **Forward to** address and protect that mailbox.
- The SMTP password is stored in the app's private storage and excluded from backups. It is not additionally encrypted.
- Message text is kept in the app's private queue for sending. The activity list shows only the sender and the result.
- Install this only on a phone you own or are authorized to manage.

## Build

You need JDK 17 or newer and the Android SDK with platform 36. Set `ANDROID_HOME`, or put `sdk.dir=/path/to/Android/Sdk` in `local.properties`.

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Signed release

Create a key once:

```bash
keytool -genkeypair -keystore release.jks -alias smsforwarder \
  -keyalg RSA -keysize 3072 -validity 10000
```

Then create `keystore.properties` in the project root:

```properties
storeFile=release.jks
storePassword=...
keyAlias=smsforwarder
keyPassword=...
```

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`. Both signing files are ignored by git. Back them up: Android only accepts updates signed with the same key.

## How it works

| File | Role |
|---|---|
| `SmsReceiver.kt` | Receives an SMS, joins its parts and queues it |
| `ForwardWorker.kt` | Sends one queued message with WorkManager, and retries |
| `Mailer.kt` | Builds and sends the email with JavaMail |
| `KeepAliveService.kt` | Foreground service, its notification, and start after reboot |
| `Settings.kt`, `ActivityLog.kt` | Stored settings and recent results |
| `MainActivity.kt` | The single settings screen |

Each email carries a `Resend-Idempotency-Key` header, so a retry through Resend does not create a duplicate. Other servers ignore it.
