// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    // No org.jetbrains.kotlin.android entry - see app/build.gradle.kts for why.
    alias(libs.plugins.kotlin.compose) apply false
}
