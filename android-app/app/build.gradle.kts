import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "it.bart.echowrist"
    compileSdk = 36

    defaultConfig {
        applicationId = "it.bart.echowrist"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    // Firma della versione di rilascio: la stessa chiave di Pebble Mouse, fuori dal progetto
    // (mai su git), in Documenti/PebbleMouse-firma/keystore.properties oppure nel file indicato
    // dalla variabile dmbiente PEBBLEMOUSE_KEYSTORE. Senza, la release resta non firmata.
    val ksProps = file(System.getenv("PEBBLEMOUSE_KEYSTORE")
        ?: "${System.getProperty("user.home")}/Documents/PebbleMouse-firma/keystore.properties")
    signingConfigs {
        if (ksProps.exists()) {
            val p = Properties().apply { ksProps.inputStream().use { load(it) } }
            create("release") {
                storeFile = file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Messaggi con l'orologio direttamente dall'app Pebble (come in Pebble Mouse; le 1.3.x vogliono compileSdk 37).
    implementation("io.rebble.pebblekit2:client:1.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}

kotlin {
    jvmToolchain(17)
}
