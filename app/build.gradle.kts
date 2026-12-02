import java.text.SimpleDateFormat
import java.util.Date
import java.util.Properties
import java.util.TimeZone

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// versionCode = seconds since 2020-01-01 UTC, so every build is newer than the last.
// publish.sh exports the same epoch so latest.json agrees with the APK.
val buildEpochMs: Long =
    (System.getenv("USI_BUILD_EPOCH_MS") ?: System.currentTimeMillis().toString()).toLong()
val epoch2020Sec = 1_577_836_800L
val buildTimeIso: String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'").apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(buildEpochMs))
val buildSha: String = System.getenv("USI_BUILD_SHA") ?: "dev"

// Optional endpoints for self-update and device diagnostics. Not in the repo: set them in
// local.properties (usi.updateManifestUrl=..., usi.devlogUrl=...) or the environment
// (USI_UPDATE_MANIFEST_URL, USI_DEVLOG_URL; publish.sh exports them from publish.local).
// Left empty, the app has no update check and sends no diagnostics.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun endpoint(prop: String, env: String): String =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: localProps.getProperty(prop, "")
val updateManifestUrl = endpoint("usi.updateManifestUrl", "USI_UPDATE_MANIFEST_URL")
val devlogUrl = endpoint("usi.devlogUrl", "USI_DEVLOG_URL")

android {
    namespace = "xyz.usr0.unicodeinput"
    compileSdk = 35

    defaultConfig {
        applicationId = "xyz.usr0.unicodeinput"
        minSdk = 28
        targetSdk = 35
        versionCode = ((buildEpochMs / 1000L) - epoch2020Sec).toInt()
        versionName = buildTimeIso
        buildConfigField("String", "BUILD_SHA", "\"$buildSha\"")
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$updateManifestUrl\"")
        buildConfigField("String", "DEVLOG_URL", "\"$devlogUrl\"")
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        // Unit tests read the bundled Sets/ straight from src/main/assets.
        unitTests.all { it.systemProperty("sets.dir", file("src/main/assets/Sets").absolutePath) }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // The settings screen: Jetpack Compose with Material 3.
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    // Shizuku: `pm install` as the shell user, for updates without the install prompt.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    // android.jar's org.json is a stub in JVM unit tests; use the real one there.
    testImplementation("org.json:json:20240303")
}
