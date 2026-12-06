// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    // Android modules use AGP built-in Kotlin; JVM modules use the catalog-pinned Kotlin plugin.
    alias(libs.plugins.android.app) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.compose.compiler) apply false
}
