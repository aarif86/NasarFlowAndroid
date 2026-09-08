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

    // AGP maps the Gradle "debug" build type to CMAKE_BUILD_TYPE=Debug for the native build by
    // default, which skips CMakeLists.txt's -O3 block entirely (it's gated on
    // `NOT CMAKE_BUILD_TYPE STREQUAL "Debug"`) - fine for typical app code, but this is a
    // numerically-heavy inference library nobody steps through with a native debugger, and an
    // unoptimized whisper.cpp/ggml build is dramatically slower (a real emulator test traced a
    // ~27s clip taking 20+ minutes to decode - not hung, genuinely computing, just unoptimized).
    // Force Release for the native side specifically, regardless of which Gradle build type
    // (debug/release) is building it - this only affects the C/C++ compile flags, not whether
    // the resulting .apk is debuggable, signable, minified, etc.
    buildTypes.configureEach {
        externalNativeBuild {
            cmake {
                arguments += "-DCMAKE_BUILD_TYPE=Release"
            }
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
