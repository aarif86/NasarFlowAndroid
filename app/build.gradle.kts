import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    // No org.jetbrains.kotlin.android plugin: AGP 9.0+ compiles Kotlin via its own
    // built-in Kotlin support (enabled by default) and errors if that plugin is
    // still applied. See https://kotl.in/gradle/agp-built-in-kotlin.
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "sg.nasar.flow"
    // compileSdk is one step ahead of targetSdk on purpose: androidx.core/androidx.lifecycle
    // already require compiling against API 37 (AAR metadata check), even though API 37 is
    // still Beta and targetSdk/minSdk deliberately stay on the stable, GA API 36 baseline.
    // compileSdk only affects which API stubs are visible at build time - it has no runtime
    // effect on the app - so this is safe and doesn't opt the app into any beta behavior.
    compileSdk = 37
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "sg.nasar.flow"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":whisper"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))

    // Let sg.nasar.flow.keyboard.NasarFlowInputMethodService (an InputMethodService) host
    // Compose UI: it must supply its own LifecycleOwner/ViewModelStoreOwner/SavedStateRegistryOwner
    // for ComposeView, none of which InputMethodService provides on its own. See that class's doc
    // comment.
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.savedstate.ktx)

    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)

    // sg.nasar.flow.audio.AudioRecorder (a live AudioRecord read loop) and
    // sg.nasar.flow.engine.TranscriptionEngine (a blocking native whisper.cpp decode that must
    // stay off the main thread) both need real structured concurrency/cancellation, not raw
    // Thread+Handler - see the version catalog entry for the full justification.
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
