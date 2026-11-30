// Nothing's Glyph Developer Kit isn't on Maven and has no stated licence, so it isn't committed
// here; it's fetched from Nothing's own GitHub (pinned to a known commit) the first time you build.
val glyphSdk = file("libs/glyph-matrix-sdk-2.0.aar")
if (!glyphSdk.exists()) {
    glyphSdk.parentFile.mkdirs()
    uri(
        "https://raw.githubusercontent.com/Nothing-Developer-Programme/Glyph-Developer-Kit/" +
            "8ee807a9312a640b0d43051450924e3446bc1d78/sdk/glyph-matrix-sdk-2.0.aar",
    ).toURL().openStream().use { input -> glyphSdk.outputStream().use { input.copyTo(it) } }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "dev.jsvendsli.doq"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.jsvendsli.doq"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // Your own signing key, kept OUT of the repo. Every build signed with it installs over the
    // previous one without losing data. Locally: put the keystore at app/do-signing.keystore and
    // doqKeyPassword=... in ~/.gradle/gradle.properties. On GitHub: two repository secrets (see README).
    // Without them (e.g. someone else building a fork) it falls back to the normal debug key.
    val keystore = file("do-signing.keystore")
    val keyPassword = System.getenv("DOQ_KEY_PASSWORD") ?: (project.findProperty("doqKeyPassword") as String?)
    signingConfigs {
        if (keystore.exists() && keyPassword != null) {
            create("doq") {
                storeFile = keystore
                storePassword = keyPassword
                keyAlias = "doq"
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("doq")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("doq") ?: signingConfigs.getByName("debug")
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.glance:glance-appwidget:1.1.1")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Drag to reorder in a LazyColumn
    implementation("sh.calvin.reorderable:reorderable:2.4.3")

    // Nothing Glyph Developer Kit (lights on the back of Nothing phones)
    implementation(files("libs/glyph-matrix-sdk-2.0.aar"))

    testImplementation("junit:junit:4.13.2")
}
