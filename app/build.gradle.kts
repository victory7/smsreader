import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing: keystore.properties + release.jks live in the project root (git-ignored).
val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.smsforwarder.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.smsforwarder.app"
        minSdk = 28 // Android 9
        // Keep at 36: apps targeting 37+ only see SMS containing OTP codes 3 hours late on Android 17.
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
    }

    signingConfigs {
        if (!signing.isEmpty) create("release") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false // JavaMail loads its providers by reflection
            signingConfig = signingConfigs.findByName("release")
        }
    }

    packaging {
        resources.pickFirsts += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md")
    }
}

dependencies {
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("com.sun.mail:android-mail:1.6.8")
    implementation("com.sun.mail:android-activation:1.6.8")
}
