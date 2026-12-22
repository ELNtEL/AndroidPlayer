// AGP 9 has Kotlin support built in, so there is no separate "kotlin-android" plugin.
// Listing kotlin-gradle-plugin here only selects which Kotlin version AGP uses.
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
