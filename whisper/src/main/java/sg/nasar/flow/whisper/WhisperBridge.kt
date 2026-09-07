package sg.nasar.flow.whisper

/**
 * Thin JNI bridge to the whisper.cpp submodule vendored at
 * //third_party/whisper.cpp (git submodule, see /.gitmodules), built by
 * whisper/src/main/cpp/CMakeLists.txt into libwhisper.so.
 *
 * This is deliberately a 1:1 mirror of the native side in
 * whisper/src/main/cpp/jni.c: every `external fun` below must keep both its
 * name and its JVM signature in sync with the matching
 * `Java_sg_nasar_flow_whisper_WhisperBridge_<name>` JNIEXPORT function, or
 * the native library fails to link at class-load time with an
 * UnsatisfiedLinkError.
 *
 * WhisperBridge is a plain Kotlin `object` (a single top-level class, no
 * companion object involved) so each external fun compiles to a
 * non-static instance method named exactly
 * `Java_sg_nasar_flow_whisper_WhisperBridge_<name>` -- there is no
 * "$Companion" segment to escape in the JNI symbol name, and the C side
 * takes `jobject thiz` (not `jclass`) as its second parameter accordingly.
 *
 * GGML/GGUF model files are not platform-specific: the same fine-tuned
 * Singlish/English, Malay and Arabic .bin files whisper.cpp already loads
 * in the existing iOS app will load unmodified here via [initContext] --
 * they are intentionally not part of this scaffold (large binaries, out of
 * scope tonight), but no conversion or re-export step is needed to reuse
 * them on Android later.
 *
 * Callers are expected to build a small higher-level wrapper on top of this
 * (e.g. a class that owns one contextPtr, runs [fullTranscribe] on a
 * background dispatcher, and calls [freeContext] when done) rather than use
 * these raw external functions directly from UI code.
 */
object WhisperBridge {

    init {
        // Matches the shared library target name in
        // whisper/src/main/cpp/CMakeLists.txt (add_library(whisper SHARED
        // ...)), which the Android Gradle Plugin packages as libwhisper.so.
        System.loadLibrary("whisper")
    }

    /**
     * Loads a whisper.cpp GGML/GGUF model from an absolute file path.
     *
     * @return an opaque native context handle to pass to every other
     *         function below, or 0L if loading failed (invalid path,
     *         corrupt/incompatible model file, etc).
     */
    external fun initContext(modelPath: String): Long

    /**
     * Releases the native whisper_context. Call exactly once per successful
     * [initContext], and do not use `contextPtr` afterwards.
     */
    external fun freeContext(contextPtr: Long)

    /**
     * Runs whisper.cpp's full transcription pipeline synchronously on a
     * mono float32 PCM buffer sampled at 16kHz. This blocks the calling
     * thread for the duration of the transcription -- always call it from a
     * background thread or coroutine dispatcher, never from the main thread.
     *
     * Segment results from this call are read back with
     * [getTextSegmentCount] and [getTextSegment]; they remain valid until
     * the next [fullTranscribe] call on the same context or [freeContext].
     */
    external fun fullTranscribe(contextPtr: Long, numThreads: Int, audioData: FloatArray)

    /** Number of segments produced by the most recent [fullTranscribe] call. */
    external fun getTextSegmentCount(contextPtr: Long): Int

    /**
     * Text of segment [index] (0-based, `< getTextSegmentCount(contextPtr)`)
     * from the most recent [fullTranscribe] call.
     */
    external fun getTextSegment(contextPtr: Long, index: Int): String
}
