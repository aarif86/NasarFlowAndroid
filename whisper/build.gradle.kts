import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    // No org.jetbrains.kotlin.android plugin here either - AGP 9.0+'s built-in Kotlin
    // support (default-on) compiles WhisperBridge.kt without it. See app/build.gradle.kts.
}

android {
    namespace = "sg.nasar.flow.whisper"
    // Kept in lockstep with app/build.gradle.kts's compileSdk - see the comment there.
    compileSdk = 37

    // Matches the NDK pinned in app/build.gradle.kts, so both modules build
    // against the exact same NDK toolchain.
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 26

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// The whisper.cpp JNI bridge lives in:
//   - src/main/cpp/CMakeLists.txt      native build; builds libwhisper.so
//                                       from the //third_party/whisper.cpp
//                                       git submodule by relative path
//   - src/main/cpp/jni.c               JNIEXPORT functions
//   - src/main/java/sg/nasar/flow/whisper/WhisperBridge.kt
//                                       external fun declarations +
//                                       System.loadLibrary("whisper")
