# CMake build for the Nasar Flow whisper.cpp JNI bridge.
#
# This builds libwhisper.so directly from the real whisper.cpp sources
# vendored as a git submodule at //third_party/whisper.cpp (see the
# .gitmodules file at the repo root, pointing at
# https://github.com/ggerganov/whisper.cpp.git). Nothing from that submodule
# is copied into this repo -- every source file below is referenced by
# relative path straight out of the submodule checkout.
#
# Structure follows whisper.cpp's own Android sample as of the commit
# vendored above: examples/whisper.android/lib/src/main/jni/whisper/CMakeLists.txt
# in https://github.com/ggerganov/whisper.cpp -- adapted to this project's
# directory layout and trimmed to the single JNI target this module needs
# (upstream's demo builds 3 differently-named libraries selected at runtime
# by CPU-feature detection on the Kotlin side; WhisperBridge.kt always loads
# one "whisper" library, so this file builds exactly that one target, with
# the same per-ABI compile tuning upstream applies).

cmake_minimum_required(VERSION 3.10)

project(whisper_android)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# This file lives at whisper/src/main/cpp/CMakeLists.txt, so 4 levels up is
# the repo root: cpp -> main -> src -> whisper -> <repo root>.
get_filename_component(
    WHISPER_LIB_DIR
    "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/whisper.cpp"
    ABSOLUTE
)

if(NOT EXISTS "${WHISPER_LIB_DIR}/CMakeLists.txt")
    message(FATAL_ERROR
        "whisper.cpp submodule not found at ${WHISPER_LIB_DIR}. From the "
        "repo root, run: git submodule update --init")
endif()

# Sniff the vendored whisper.cpp version for a compile-time string only
# (WHISPER_VERSION below) -- purely informational, never fatal if upstream's
# CMakeLists.txt ever reformats these lines.
file(READ "${WHISPER_LIB_DIR}/CMakeLists.txt" _WHISPER_ROOT_CMAKE)
string(REGEX MATCH "WHISPER_VERSION_MAJOR ([0-9]+)" _ "${_WHISPER_ROOT_CMAKE}")
set(_WV_MAJOR "${CMAKE_MATCH_1}")
string(REGEX MATCH "WHISPER_VERSION_MINOR ([0-9]+)" _ "${_WHISPER_ROOT_CMAKE}")
set(_WV_MINOR "${CMAKE_MATCH_1}")
string(REGEX MATCH "WHISPER_VERSION_PATCH ([0-9]+)" _ "${_WHISPER_ROOT_CMAKE}")
set(_WV_PATCH "${CMAKE_MATCH_1}")
if(_WV_MAJOR AND _WV_MINOR AND _WV_PATCH)
    set(WHISPER_VERSION "${_WV_MAJOR}.${_WV_MINOR}.${_WV_PATCH}")
else()
    set(WHISPER_VERSION "unknown")
endif()
message(STATUS "nasar-flow-whisper: building against whisper.cpp ${WHISPER_VERSION}")

# Path to an external ggml checkout; OFF uses the copy that lives inside the
# whisper.cpp submodule itself (ggml is a plain subdirectory there, not a
# nested submodule -- verified when vendoring).
option(GGML_HOME "Path to an external ggml source tree" OFF)

add_library(
    whisper
    SHARED
    ${WHISPER_LIB_DIR}/src/whisper.cpp
    ${CMAKE_CURRENT_SOURCE_DIR}/jni.c
)

target_compile_definitions(whisper PUBLIC GGML_USE_CPU)
target_compile_definitions(whisper PRIVATE WHISPER_VERSION="${WHISPER_VERSION}")

# Per-ABI tuning -- same flags as whisper.cpp's own Android sample, applied
# to this module's one "whisper" target (see note at the top of this file).
set(GGML_COMPILE_OPTIONS "")
if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_options(whisper PRIVATE -march=armv8.2-a+fp16)
    set(GGML_COMPILE_OPTIONS -march=armv8.2-a+fp16)
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(whisper PRIVATE -mfpu=neon-vfpv4)
    set(GGML_COMPILE_OPTIONS -mfpu=neon-vfpv4)
endif()

if(NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
    target_compile_options(whisper PRIVATE
        -O3
        -fvisibility=hidden -fvisibility-inlines-hidden
        -ffunction-sections -fdata-sections
    )
    target_link_options(whisper PRIVATE
        -Wl,--gc-sections
        -Wl,--exclude-libs,ALL
    )
endif()

include(FetchContent)
if(GGML_HOME)
    FetchContent_Declare(ggml SOURCE_DIR ${GGML_HOME})
else()
    FetchContent_Declare(ggml SOURCE_DIR ${WHISPER_LIB_DIR}/ggml)
endif()
FetchContent_MakeAvailable(ggml)
target_compile_options(ggml PRIVATE ${GGML_COMPILE_OPTIONS})

find_library(LOG_LIB log)
target_link_libraries(whisper PRIVATE ${LOG_LIB} ggml)

target_include_directories(whisper PRIVATE
    ${WHISPER_LIB_DIR}
    ${WHISPER_LIB_DIR}/src
    ${WHISPER_LIB_DIR}/include
    ${WHISPER_LIB_DIR}/ggml/include
    ${WHISPER_LIB_DIR}/ggml/src
    ${WHISPER_LIB_DIR}/ggml/src/ggml-cpu
)
