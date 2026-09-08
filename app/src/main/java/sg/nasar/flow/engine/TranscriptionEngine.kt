package sg.nasar.flow.engine

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import sg.nasar.flow.audio.AudioRecorder
import sg.nasar.flow.model.ModelManager
import sg.nasar.flow.whisper.WhisperBridge

/**
 * Owns the ONE loaded whisper.cpp context this pass ships - the Singlish/English model, see
 * [ModelManager]'s doc comment for scope - and exposes a small prepare / start-recording /
 * stop-and-transcribe API on top of [AudioRecorder] and [WhisperBridge].
 *
 * A plain Kotlin `object` singleton, not a class needing its own `Application`-subclass lifecycle
 * or any cross-process hand-off: unlike the iOS app - where the keyboard extension is a genuinely
 * separate OS process from the main app, needing an App Group + Darwin-notification hand-off just
 * to share a "recording is in progress" flag - an Android `InputMethodService` and its host app's
 * `Activity` run in the SAME process by default. Nothing in this app's `AndroidManifest.xml` sets
 * a separate `android:process` for `NasarFlowInputMethodService`, so a single in-memory object is
 * genuinely enough to share one loaded model between `MainActivity`'s test screen and the
 * keyboard. Building any cross-process hand-off here would be solving a problem this platform
 * doesn't have.
 *
 * ## Future work: multi-model auto-routing
 *
 * This object only ever loads the Singlish model. `sg.nasar.flow.routing.LanguageRouter` already
 * exists and is unit-tested, but it classifies already-transcribed *text* and picks between THREE
 * models (Singlish/Malay/Arabic - see `WhisperModelType`); wiring it in for real would mean
 * downloading and juggling three ~190MB files and loading/unloading multiple `whisper_context`s,
 * which is deliberately out of scope for this pass (see this project's README). The plug-in point
 * for that, when it happens, is right after [stopAndTranscribe] produces text: run
 * `LanguageRouter.classify(text)` on the result, and if it recommends a model other than whichever
 * is currently loaded, re-transcribe with that model's context instead of returning this first
 * pass's text directly - mirroring the iOS app's own two-pass
 * `WhisperService.transcribeWithAutoRouting` (see `LanguageRouter.kt`'s doc comment for the
 * details of that iOS-side orchestration).
 */
object TranscriptionEngine {

    private const val TAG = "TranscriptionEngine"

    sealed interface ReadyState {
        data object Ready : ReadyState
        data object ModelNotDownloaded : ReadyState
        data class LoadFailed(val message: String) : ReadyState
    }

    // Guards contextPtr's one-time init below AND serializes every fullTranscribe() call against
    // it - whisper.cpp contexts aren't safe to drive from more than one thread at a time (the
    // vendored examples/whisper.android sample's own WhisperContext makes the same point in its
    // doc comment, and serializes access with a single-thread executor for the same reason).
    private val stateMutex = Mutex()

    @Volatile private var contextPtr: Long = 0L

    private val recorder = AudioRecorder()

    // Process-lifetime scope for the recording coroutine AudioRecorder.start() launches. Each
    // individual recording session is short-lived and explicitly joined by stopAndTranscribe()/
    // cancelRecording(), so an unscoped, never-cancelled parent here - rather than tying it to one
    // Activity/Service's lifecycle - is deliberate: a recording started from the keyboard must not
    // be torn down just because, say, MainActivity happens to be rotating at the same moment.
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** True once a whisper_context is actually loaded and usable. */
    val isModelLoaded: Boolean get() = contextPtr != 0L

    /**
     * Ensures the Singlish model is loaded into a live `whisper_context`, loading it from disk on
     * first call. Idempotent and cheap to call before every recording (not just once at app
     * start): [isModelLoaded] short-circuits before touching disk once a context is already
     * loaded, so repeat calls after the first successful one are essentially free.
     */
    suspend fun prepare(context: Context): ReadyState {
        if (isModelLoaded) return ReadyState.Ready
        return stateMutex.withLock {
            if (isModelLoaded) return@withLock ReadyState.Ready

            val appContext = context.applicationContext
            if (!ModelManager.isModelReady(appContext)) {
                return@withLock ReadyState.ModelNotDownloaded
            }

            val path = ModelManager.modelFile(appContext).absolutePath
            // Diagnostic checkpoints either side of the actual JNI call, not decoration: a real
            // hang was traced on an emulator (full ART thread dump, not guessed) to this exact
            // call never returning. If "calling" appears in logcat but "returned" never does on
            // a real device, the hang is confirmed inside native code (see jni.c's own matching
            // checkpoint) rather than anywhere in this Kotlin/coroutine layer.
            Log.i(TAG, "Calling WhisperBridge.initContext($path)")
            val ptr = withContext(Dispatchers.Default) { WhisperBridge.initContext(path) }
            Log.i(TAG, "WhisperBridge.initContext returned ptr=$ptr")
            if (ptr == 0L) {
                ReadyState.LoadFailed("whisper.cpp could not load the model file at $path")
            } else {
                contextPtr = ptr
                ReadyState.Ready
            }
        }
    }

    /**
     * Starts capturing microphone audio. Call [prepare] first and only proceed once it returns
     * [ReadyState.Ready] - this throws if the model isn't loaded yet, since every caller in this
     * app is expected to have already gated on that (see `NasarFlowInputMethodService.onMicClick`
     * and the main app's test screen).
     */
    fun startRecording() {
        check(isModelLoaded) { "startRecording() called before prepare() returned Ready" }
        recorder.start(engineScope)
    }

    /**
     * Stops capturing and runs the captured audio through whisper.cpp on a background dispatcher
     * (`whisper_full` blocks synchronously - see `WhisperBridge.fullTranscribe`'s doc comment, and
     * [preferredThreadCount] below for the CPU-bound reasoning behind `Dispatchers.Default`).
     * Returns the concatenated text of every segment whisper.cpp produced (trimmed; empty if
     * nothing was captured), or a failure if transcription couldn't run at all - e.g. [prepare]
     * was never called successfully.
     */
    suspend fun stopAndTranscribe(): Result<String> {
        val audio = recorder.stop()
        if (audio.isEmpty()) return Result.success("")

        val ptr = contextPtr
        if (ptr == 0L) {
            return Result.failure(IllegalStateException("stopAndTranscribe() called before prepare() succeeded"))
        }

        return stateMutex.withLock {
            withContext(Dispatchers.Default) {
                runCatching {
                    WhisperBridge.fullTranscribe(ptr, preferredThreadCount(), audio)
                    val segmentCount = WhisperBridge.getTextSegmentCount(ptr)
                    buildString {
                        for (i in 0 until segmentCount) {
                            append(WhisperBridge.getTextSegment(ptr, i))
                        }
                    }.trim()
                }
            }
        }
    }

    /** Abandons an in-progress recording without transcribing it - see `AudioRecorder.cancel()`. */
    fun cancelRecording() {
        recorder.cancel()
    }

    /**
     * Matches whisper.cpp's own CLI default (`examples/common.h`:
     * `std::min(4, hardware_concurrency())` in the vendored `third_party/whisper.cpp` submodule),
     * floored at 2 the same way the vendored Android sample's `WhisperCpuConfig` is. Deliberately
     * simpler than that sample's full big.LITTLE `/proc/cpuinfo`-based core detection - a
     * reasonable fixed heuristic for this pass rather than porting that whole scheme for a
     * prototype.
     */
    private fun preferredThreadCount(): Int =
        Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
}
