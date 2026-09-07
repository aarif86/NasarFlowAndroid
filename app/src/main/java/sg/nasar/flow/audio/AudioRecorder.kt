package sg.nasar.flow.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** whisper.cpp requires exactly this - see WhisperBridge.fullTranscribe's doc comment. */
internal const val WHISPER_SAMPLE_RATE_HZ = 16_000

/**
 * Converts a chunk of signed 16-bit PCM samples (as filled in by [AudioRecord]) into whisper.cpp's
 * expected normalized float32 range of `[-1, 1]`.
 *
 * Divides by `32768.0f` (2^15), not `32767` - the convention whisper.cpp's own real-time-microphone
 * reference uses for exactly this live-chunk conversion
 * (`examples/whisper.objc/whisper.objc/ViewController.m` in the vendored
 * `third_party/whisper.cpp` submodule: `audioBufferF32[i] = (float) audioBufferI16[i] / 32768.0f`).
 * This project's other vendored reference for an Android recorder,
 * `examples/whisper.android/.../media/RiffWaveHelper.kt`'s `decodeWaveFile`, divides by `32767.0f`
 * instead - but that function decodes an already-recorded WAV file after the fact, not a live
 * buffer as it arrives, and has to `.coerceIn(-1f..1f)` afterwards to compensate for the fact that
 * dividing the most negative `Short` by `32767` overshoots past `-1.0f`. Dividing by `32768.0f`
 * needs no such clamp: `Short.MIN_VALUE / 32768f == -1.0f` exactly, and
 * `Short.MAX_VALUE / 32768f ~= 0.999969f` - both already inside whisper.cpp's expected range,
 * which is why the live-capture reference (ViewController.m), not the WAV-file one, is the closer
 * precedent for what this function does.
 */
internal fun pcm16ToFloat32(samples: ShortArray, length: Int = samples.size): FloatArray =
    FloatArray(length) { i -> samples[i] / 32768.0f }

/**
 * Records 16kHz mono 16-bit PCM from the device microphone via [AudioRecord], converting and
 * accumulating it as normalized float32 samples on a dedicated background coroutine - never the
 * caller's (typically main) thread. [start]/[stop] are meant to be called once per utterance; this
 * class holds no long-lived thread of its own beyond one recording session.
 *
 * Shape (dedicated read loop + a stop flag the loop notices on its own + join-on-stop) mirrors
 * whisper.cpp's own Android sample recorder
 * (`examples/whisper.android/app/.../recorder/Recorder.kt` in the vendored
 * `third_party/whisper.cpp` submodule), translated from a raw `Thread` + `AtomicBoolean` into a
 * coroutine [Job] so cancellation composes with the rest of this app's structured concurrency
 * instead of needing its own bespoke stop mechanism. Unlike that reference - which writes
 * interleaved `Short`s to a WAV file for later decoding - this recorder converts each chunk to
 * float32 immediately (see [pcm16ToFloat32]) since the only consumer here,
 * `WhisperBridge.fullTranscribe`, wants a float array directly; there is no need to round-trip
 * through a file just to hand audio to the model.
 */
class AudioRecorder {

    @Volatile private var keepRecording = false
    private var recordingJob: Job? = null

    private val lock = Any()
    private val chunks = mutableListOf<FloatArray>()
    private var totalSamples = 0

    val isRecording: Boolean get() = recordingJob != null

    /**
     * Begins recording on [scope] (launched with `Dispatchers.IO` regardless of [scope]'s own
     * default dispatcher). The caller must already hold `RECORD_AUDIO` -
     * `NasarFlowInputMethodService` and the main app's test screen both check/request it before
     * this is ever called; that's why this can't check it again itself (no `Activity`/`Service`
     * host is available here to request it from if missing).
     */
    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope) {
        check(recordingJob == null) { "AudioRecorder.start() called while already recording" }
        synchronized(lock) {
            chunks.clear()
            totalSamples = 0
        }

        val minBufferSize = AudioRecord.getMinBufferSize(
            WHISPER_SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        require(minBufferSize > 0) {
            "AudioRecord.getMinBufferSize returned $minBufferSize - 16kHz mono PCM16 should be " +
                "supported on every real Android device, so this means something is wrong with " +
                "this specific one"
        }
        // Same 4x-the-minimum sizing whisper.cpp's own Android sample recorder uses, to leave
        // headroom against the reader loop being briefly descheduled.
        val bufferSizeBytes = minBufferSize * 4

        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            WHISPER_SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSizeBytes,
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            error("AudioRecord failed to initialize (state=${record.state})")
        }

        keepRecording = true
        record.startRecording()

        val shortBuffer = ShortArray(bufferSizeBytes / 2)
        recordingJob = scope.launch(Dispatchers.IO) {
            try {
                while (keepRecording) {
                    val read = record.read(shortBuffer, 0, shortBuffer.size)
                    if (read > 0) {
                        val chunk = pcm16ToFloat32(shortBuffer, read)
                        synchronized(lock) {
                            chunks.add(chunk)
                            totalSamples += read
                        }
                    }
                    // read == 0 or a negative AudioRecord.ERROR_* code: loop right back around and
                    // either try again or notice keepRecording has gone false - no special-casing,
                    // same as the reference recorder this is modeled on.
                }
            } finally {
                record.stop()
                record.release()
            }
        }
    }

    /**
     * Stops recording and returns everything captured since [start], as one concatenated
     * normalized float32 buffer ready for `WhisperBridge.fullTranscribe`. Suspends until the
     * background read loop has actually exited and released the [AudioRecord] - safe to
     * immediately call [start] again once this returns.
     */
    suspend fun stop(): FloatArray {
        val job = recordingJob ?: return FloatArray(0)
        keepRecording = false
        job.join()
        recordingJob = null
        return drain()
    }

    /**
     * Abandons an in-progress recording without waiting for it to actually stop - for callers that
     * are not suspend functions and must not block, e.g.
     * `NasarFlowInputMethodService.resetMicState()` when the keyboard is dismissed mid-recording.
     * The background loop notices [keepRecording] went false on its next [AudioRecord.read] and
     * releases the `AudioRecord` itself; whatever audio it already captured is simply discarded.
     */
    fun cancel() {
        keepRecording = false
        recordingJob = null
    }

    private fun drain(): FloatArray = synchronized(lock) {
        val result = FloatArray(totalSamples)
        var offset = 0
        for (chunk in chunks) {
            System.arraycopy(chunk, 0, result, offset, chunk.size)
            offset += chunk.size
        }
        chunks.clear()
        totalSamples = 0
        result
    }
}
