import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Release signing is optional. To sign release builds with your own key, create keystore.properties (git-ignored) next to
// settings.gradle.kts with these four lines, or pass the same names as Gradle properties or environment variables:
//   SAVAH_STORE_FILE=C:/path/to/savah-release.jks
//   SAVAH_STORE_PASSWORD=...
//   SAVAH_KEY_ALIAS=...
//   SAVAH_KEY_PASSWORD=...
// With none of them set, release builds are signed with the standard Android debug key, so assembleRelease still produces
// an APK that installs on your own phone. Create a dedicated Savah key before you ever share a build.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
fun signingValue(key: String): String? =
    keystoreProps.getProperty(key) ?: providers.gradleProperty(key).orNull ?: System.getenv(key)

val storeFilePath = signingValue("SAVAH_STORE_FILE")
val storePass = signingValue("SAVAH_STORE_PASSWORD")
val keyAliasName = signingValue("SAVAH_KEY_ALIAS")
val keyPass = signingValue("SAVAH_KEY_PASSWORD")
val hasReleaseKey = listOf(storeFilePath, storePass, keyAliasName, keyPass).all { !it.isNullOrBlank() }

android {
    namespace = "savah.assistant"
    compileSdk = 34

    defaultConfig {
        applicationId = "savah.assistant"
        minSdk = 26
        targetSdk = 34
        versionCode = 40
        versionName = "0.0.24-beta.1"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(storeFilePath!!)
                storePassword = storePass
                keyAlias = keyAliasName
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Step 0.2 quality gate: `scripts/quality.ps1` (or .sh) runs lint and the unit tests. Lint errors fail the build; warnings are
    // only reported, so the existing code base does not block you. Tighten this later.
    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        htmlReport = true
        textReport = true
    }
    buildFeatures { compose = true; buildConfig = true; aidl = true }
}

// Step 2.1: Room writes a copy of the table layout of every database version into app/schemas. Commit those files:
// tools/db-checks uses them to catch a changed table without a version bump and a missing migration.
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    // v0.0.3: the system fingerprint / face / screen-lock prompt, and on-device text recognition for "Read screen text".
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.3")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // v0.0.5: the script engine. Mozilla Rhino is a JavaScript interpreter written in Java (MPL-2.0). It runs in interpreted mode (no code
    // generation, which Android cannot do), with no access to Java classes, and every script is counted, limited and permission-checked.
    implementation("org.mozilla:rhino:1.7.15")
    // Step 2.1: the database (tasks, notes, reminders, the action log). Room is Google's wrapper around the phone's own SQLite; no internet.
    val room = "2.8.5"
    implementation("androidx.room:room-runtime:$room")
    ksp("androidx.room:room-compiler:$room")
    // Step 3.3: Shizuku (runs a few fixed commands with adb rights). It talks to the Shizuku app on the phone only; no internet.
    val shizuku = "13.1.5"
    implementation("dev.rikka.shizuku:api:$shizuku")
    implementation("dev.rikka.shizuku:provider:$shizuku")
    // Step 5.2: offline speech to text (Vosk, Apache 2.0) and the JNA bridge it needs. No internet: the person imports the model.
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    // Step 6.2: runs a local AI model on the phone (no internet). Pinned: 0.17 and newer need Kotlin 2.3.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.16.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    debugImplementation("androidx.compose.ui:ui-tooling")
    // Step 0.2 quality gate: reports leaked activities and objects in debug builds only (no code needed, it installs itself).
    debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")
}
