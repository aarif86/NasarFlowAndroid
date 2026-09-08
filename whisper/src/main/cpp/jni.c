// JNI bridge between sg.nasar.flow.whisper.WhisperBridge (Kotlin) and the
// real whisper.cpp API (vendored as a git submodule at
// //third_party/whisper.cpp -- see CMakeLists.txt in this directory).
//
// Function bodies are adapted from whisper.cpp's own Android sample --
// examples/whisper.android/lib/src/main/jni/whisper/jni.c in
// https://github.com/ggerganov/whisper.cpp -- trimmed to the 5 functions
// this bridge exposes (init from a model file path, free, full-transcribe
// a float PCM buffer, and read back segment count/text). Upstream's extra
// entry points (asset-manager loading, InputStream loading, per-segment
// timestamps, system-info / benchmark strings) are left out for this first
// pass; they follow the exact same JNIEXPORT pattern below if/when needed.
//
// Every JNIEXPORT name is
//   Java_sg_nasar_flow_whisper_WhisperBridge_<methodName>
// i.e. the package with dots replaced by underscores, then the class name,
// then the method name -- because WhisperBridge.kt declares these as plain
// `external fun` members of a top-level Kotlin `object` (a single, non-nested
// class with no companion object), so the JVM emits them as ordinary
// (non-static) native instance methods with no "$Companion" in the class
// name to escape. That is why the second parameter of every function below
// is `jobject thiz`, not `jclass clazz`.

#include <jni.h>
#include <android/log.h>
#include <string.h>

#include "whisper.h"

#define TAG "WhisperBridge"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

// Init a whisper_context from a model file path on disk.
//
// GGML/GGUF model files are not platform-specific: the same .bin whisper.cpp
// loads on iOS loads unmodified here, so the fine-tuned Singlish/English,
// Malay and Arabic models already built for the existing iOS app can be
// reused as-is -- just point `modelPath` at wherever the app has stored
// that file locally (e.g. copied out of assets into internal storage on
// first run).
//
// Returns 0 on failure (checked on the Kotlin side); otherwise a pointer to
// the native whisper_context, opaque to Kotlin, that every other function
// below takes as `contextPtr`.
JNIEXPORT jlong JNICALL
Java_sg_nasar_flow_whisper_WhisperBridge_initContext(
        JNIEnv *env, jobject thiz, jstring model_path_str) {
    (void) thiz;

    const char *model_path_chars = (*env)->GetStringUTFChars(env, model_path_str, NULL);
    LOGI("Loading model from '%s'", model_path_chars);

    struct whisper_context *context = whisper_init_from_file_with_params(
            model_path_chars, whisper_context_default_params());

    // Diagnostic checkpoint, not decoration: a real on-emulator hang was traced (via a full
    // ART thread dump, not guessed) to this exact thread parking in a futex_wait somewhere
    // between the "Loading model from" line above and returning here - almost certainly
    // inside whisper_init_from_file_with_params itself (ggml's own backend/thread-pool setup),
    // since nothing in this file runs between them. If this line never appears after "Loading
    // model from" on a real device, that confirms the hang is inside the vendored whisper.cpp
    // call, not this JNI glue or the Kotlin/JNI boundary - if it DOES appear (even late), the
    // call is just slow, not deadlocked, and the real problem is further down the chain.
    LOGI("whisper_init_from_file_with_params returned, context=%p", (void *) context);

    if (context == NULL) {
        LOGE("Failed to load model from '%s'", model_path_chars);
    }

    (*env)->ReleaseStringUTFChars(env, model_path_str, model_path_chars);
    return (jlong) context;
}

// Free a context returned by initContext. Safe to call once per successful
// initContext; the Kotlin side is responsible for not calling it twice or
// using contextPtr afterwards.
JNIEXPORT void JNICALL
Java_sg_nasar_flow_whisper_WhisperBridge_freeContext(
        JNIEnv *env, jobject thiz, jlong context_ptr) {
    (void) env;
    (void) thiz;

    struct whisper_context *context = (struct whisper_context *) context_ptr;
    whisper_free(context);
}

// Run full transcription synchronously on a mono float32 PCM buffer sampled
// at 16kHz (the sample rate whisper.cpp models expect). Blocks the calling
// thread until done -- callers should invoke this from a background thread
// / coroutine dispatcher, not the main thread.
//
// language is set to "auto" (whisper_full's language auto-detection, see
// whisper.cpp's own handling of params.language) rather than upstream's
// hardcoded "en", since this app's whisper.cpp models are multilingual
// (Singlish/English, Malay, Arabic) and the spoken language is not known
// ahead of time.
JNIEXPORT void JNICALL
Java_sg_nasar_flow_whisper_WhisperBridge_fullTranscribe(
        JNIEnv *env, jobject thiz, jlong context_ptr, jint num_threads, jfloatArray audio_data) {
    (void) thiz;

    struct whisper_context *context = (struct whisper_context *) context_ptr;
    jfloat *audio_data_arr = (*env)->GetFloatArrayElements(env, audio_data, NULL);
    const jsize audio_data_length = (*env)->GetArrayLength(env, audio_data);

    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = true;
    params.print_special = false;
    params.translate = false;
    params.language = "auto";
    params.n_threads = (int) num_threads;
    params.offset_ms = 0;
    params.no_context = true;
    params.single_segment = false;

    whisper_reset_timings(context);

    LOGI("Running whisper_full on %d samples with %d threads", (int) audio_data_length, (int) num_threads);
    if (whisper_full(context, params, audio_data_arr, audio_data_length) != 0) {
        LOGE("whisper_full failed");
    } else {
        whisper_print_timings(context);
    }

    (*env)->ReleaseFloatArrayElements(env, audio_data, audio_data_arr, JNI_ABORT);
}

// Number of segments produced by the most recent fullTranscribe call.
JNIEXPORT jint JNICALL
Java_sg_nasar_flow_whisper_WhisperBridge_getTextSegmentCount(
        JNIEnv *env, jobject thiz, jlong context_ptr) {
    (void) env;
    (void) thiz;

    struct whisper_context *context = (struct whisper_context *) context_ptr;
    return whisper_full_n_segments(context);
}

// Text of segment `index` (0-based, < getTextSegmentCount(contextPtr)) from
// the most recent fullTranscribe call.
JNIEXPORT jstring JNICALL
Java_sg_nasar_flow_whisper_WhisperBridge_getTextSegment(
        JNIEnv *env, jobject thiz, jlong context_ptr, jint index) {
    (void) thiz;

    struct whisper_context *context = (struct whisper_context *) context_ptr;
    const char *text = whisper_full_get_segment_text(context, index);
    return (*env)->NewStringUTF(env, text);
}
