plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    // Step 2.1: KSP runs the Room compiler. The first number must match the Kotlin version (2.2.21).
    id("com.google.devtools.ksp") version "2.2.21-2.0.5" apply false
}
