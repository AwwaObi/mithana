plugins {
    // AGP 9 compiles Kotlin itself (built-in Kotlin): no separate Kotlin plugin.
    id("com.android.application") version "9.1.1" apply false
    id("com.android.library") version "9.1.1" apply false
    // Compose compiler for the watch app (:wear); same Kotlin as AGP's built-in one.
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}
