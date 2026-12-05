package sg.nasar.flow.keyboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ServiceLifecycleDispatcher
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import sg.nasar.flow.MainActivity
import sg.nasar.flow.engine.TranscriptionEngine

/**
 * Nasar Flow's custom keyboard (IME) skeleton.
 *
 * ## Why this can do more than the iOS keyboard extension
 *
 * The existing iOS app (see `NasarFlowKeyboard/KeyboardViewController.swift` in the sibling
 * MultilingualWhisper project) is built almost entirely around one restriction: Apple blocks
 * microphone access from keyboard extensions outright, so that keyboard can't record audio
 * itself - it has to hand off to the main app (a "Start Flow" button that backgrounds a
 * long-lived audio session) or, once that session exists, poke it via Darwin notifications.
 *
 * Android's `InputMethodService` has no equivalent restriction. This was verified, not assumed,
 * against two real, published, open-source Android keyboards that record audio directly from
 * inside the IME itself:
 *
 * - **FUTO Voice Input** (github.com/futo-org/voice-input, play.google.com id
 *   `org.futo.voiceinput`) - an on-device, Whisper-based dictation keyboard, i.e. the same shape
 *   of app as this one. Its `VoiceInputMethodService : InputMethodService` records and
 *   transcribes in-process.
 * - **whisper-to-input** (github.com/j3soon/whisper-to-input) - also Whisper-based, and even
 *   closer to this file's shape: a single `WhisperInputService : InputMethodService` with the
 *   mic control built directly into its own key row (no separate voice-only IME subtype), backed
 *   by `android.permission.RECORD_AUDIO` declared in its manifest next to the standard
 *   `BIND_INPUT_METHOD`-protected `<service>` entry - the same two manifest pieces this app
 *   declares for [NasarFlowInputMethodService].
 *
 * The one real wrinkle both confirm: an `InputMethodService` is a bound Service, not an
 * Activity, and `ActivityCompat.requestPermissions()` needs an Activity host. See
 * [requestRecordAudioPermission] and [MicPermissionActivity] for the confirmed workaround.
 *
 * ## Compose on top of InputMethodService
 *
 * `ComposeView` refuses to compose into a view hierarchy that doesn't propagate a
 * `LifecycleOwner` (+ `ViewModelStoreOwner` + `SavedStateRegistryOwner`) up the tree, and
 * `InputMethodService` - unlike `ComponentActivity` - doesn't provide any of the three out of the
 * box. This class implements all three itself and attaches them to the IME window's decor view
 * in [onCreateInputView], which is the standard, documented way to host Compose UI inside an IME
 * (mirrors AndroidX's own `LifecycleService` pattern, just for a Service that isn't one).
 */
class NasarFlowInputMethodService :
    InputMethodService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleDispatcher = ServiceLifecycleDispatcher(this)
    override val lifecycle: Lifecycle get() = lifecycleDispatcher.lifecycle
    override val viewModelStore = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    // --- Mic button state --------------------------------------------------------------------
    // Plain Compose state hoisted here rather than a ViewModel - there is exactly one screen and
    // one owner (this service), so a ViewModel would add indirection without buying anything.
    // ViewModelStoreOwner is still implemented above because ComposeView requires it regardless
    // of whether anything in the tree actually calls viewModel().
    private var micState by mutableStateOf(MicUiState.IDLE)
    private var listeningSeconds by mutableIntStateOf(0)

    // The lifecycleScope.launch job backing whichever of onMicTapToStart()/
    // stopListeningAndTranscribe() is currently in flight, if any. lifecycleScope only cancels on
    // full Service destruction (onDestroy) - but the keyboard can be hidden/dismissed (
    // onFinishInputView) or switched away from a text field without the Service dying, and a
    // transcription that finishes AFTER that point must not still commitText() into whatever
    // happens to be focused by then. resetMicState() cancels this unconditionally so that can't
    // happen - see its doc comment.
    private var activeJob: Job? = null

    // Still a plain Handler for the once-a-second "Listening... Ns" tick, not a coroutine -
    // Handler.postDelayed is the simplest fit for "run this once a second" and there's no reason
    // to route that through kotlinx-coroutines too now that the dependency exists. The actual
    // recording/transcription calls below (onMicTapToStart, stopListeningAndTranscribe) DO use
    // lifecycleScope (androidx.lifecycle:lifecycle-runtime-ktx, already a dependency), since those
    // need a suspend call chain (TranscriptionEngine.prepare/stopAndTranscribe) rather than a
    // fire-and-forget delayed callback.
    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            listeningSeconds += 1
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onCreate() {
        lifecycleDispatcher.onServicePreSuperOnCreate()
        super.onCreate()
        savedStateRegistryController.performRestore(null)
    }

    override fun onCreateInputView(): View {
        val composeView = ComposeView(this).apply {
            // Tied to this service's own Lifecycle (DESTROYED only in onDestroy) rather than the
            // view's attach state, because the input view is detached/reattached on every
            // hide/show of the keyboard - disposing the composition each time would throw away
            // and rebuild everything for no reason.
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(lifecycle))
            setContent {
                NasarFlowKeyboardScreen(
                    micState = micState,
                    listeningSeconds = listeningSeconds,
                    onMicClick = ::onMicClick,
                    onKeyClick = ::onLetterKey,
                    onSpace = ::onSpace,
                    onBackspace = ::onBackspace,
                    onEnter = ::onEnter,
                    onSwitchIme = ::onSwitchIme,
                )
            }
        }

        // InputMethodService.getWindow() returns the Dialog hosting the IME; .window on that is
        // the actual android.view.Window. Neither Lifecycle/ViewModelStore/SavedStateRegistry
        // ownership is discoverable via ComposeView's own ancestors unless explicitly attached
        // here - this is what actually fixes the "no ViewTreeLifecycleOwner found" crash.
        window?.window?.decorView?.let { decorView ->
            decorView.setViewTreeLifecycleOwner(this)
            decorView.setViewTreeViewModelStoreOwner(this)
            decorView.setViewTreeSavedStateRegistryOwner(this)
        }

        return composeView
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // Whatever was mid-flight against a previous text field shouldn't carry over - most
        // visibly, a permission-request round trip (see requestRecordAudioPermission) always
        // returns here via onStartInputView, never mid-"listening".
        resetMicState()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        resetMicState()
    }

    // Without this, the system may put this IME into "fullscreen extract mode" in landscape on
    // phones - a separate full-screen edit surface that replaces onCreateInputView's own view
    // entirely. This keyboard has no UI designed for that mode, so it opts out, same as most
    // custom keyboards do.
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onDestroy() {
        // resetMicState() also cancels any in-flight recording via TranscriptionEngine - a
        // defensive no-op if nothing is recording, but a real cleanup if the whole Service is
        // being torn down mid-listen (e.g. the user switched to a different keyboard app) without
        // onFinishInputView having already run.
        resetMicState()
        lifecycleDispatcher.onServicePreSuperOnDestroy()
        super.onDestroy()
    }

    // --- Mic button ----------------------------------------------------------------------------

    private fun onMicClick() {
        when (micState) {
            MicUiState.IDLE -> onMicTapToStart()
            MicUiState.LISTENING -> stopListeningAndTranscribe()
            MicUiState.TRANSCRIBING -> Unit // mid-transcription taps are ignored
        }
    }

    /**
     * Gates on both preconditions a real recording needs before actually starting one:
     * `RECORD_AUDIO` (see [requestRecordAudioPermission]) and a loaded whisper.cpp model (see
     * [TranscriptionEngine.prepare]). `prepare()` is cheap to call on every single tap - it
     * short-circuits immediately once a model is already loaded in this process (see that
     * function's doc comment), so this is not re-verifying a 190MB checksum every time the mic is
     * tapped, only the first time in a given process's lifetime.
     */
    private fun onMicTapToStart() {
        if (!hasRecordAudioPermission()) {
            requestRecordAudioPermission()
            return
        }
        activeJob = lifecycleScope.launch {
            val readyState = TranscriptionEngine.prepare(applicationContext)
            // prepare() suspends (disk + possibly a first-ever native model load), during which
            // the user may have already dismissed the keyboard or moved to a different field -
            // isInputViewShown() re-checks that this tap is still relevant before acting on it,
            // so a slow first prepare() can't start a recording (or pop a Toast/Activity) after
            // the keyboard it was requested from is already gone.
            if (!isInputViewShown()) return@launch
            when (readyState) {
                TranscriptionEngine.ReadyState.Ready -> startListening()
                else -> {
                    // Not downloaded yet, or failed to load - a 190MB download has no business
                    // starting from inside the keyboard's own process. Hand off to MainActivity
                    // instead, same idea as MicPermissionActivity's hand-off above, just for a
                    // different missing precondition (model on disk, not a runtime permission).
                    Toast.makeText(
                        this@NasarFlowInputMethodService,
                        "Download the Nasar Flow model in the app first, then come back here.",
                        Toast.LENGTH_LONG,
                    ).show()
                    startActivity(
                        Intent(this@NasarFlowInputMethodService, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
    }

    private fun startListening() {
        listeningSeconds = 0
        micState = MicUiState.LISTENING
        handler.postDelayed(tickRunnable, 1_000L)
        TranscriptionEngine.startRecording()
    }

    private fun stopListeningAndTranscribe() {
        handler.removeCallbacks(tickRunnable)
        micState = MicUiState.TRANSCRIBING
        activeJob = lifecycleScope.launch {
            val result = TranscriptionEngine.stopAndTranscribe()
            result.onSuccess { text ->
                if (text.isNotBlank()) {
                    currentInputConnection?.commitText(sg.nasar.flow.data.DictionaryStore.apply(applicationContext, text), 1)
                }
            }
            // A failure (e.g. native transcription threw) is deliberately silent beyond this -
            // no crash, nothing inserted, the user can just tap the mic and try again. See this
            // project's brief: reasonable-baseline error handling, not full error-recovery UX.
            resetMicState()
        }
    }

    /**
     * Unconditionally cancels [activeJob] - covers both mid-recording (nothing captured has been
     * transcribed yet, so [TranscriptionEngine.cancelRecording] below also applies) AND
     * mid-transcription (a decode already in flight when the keyboard is dismissed/switched away
     * from). Without this, a transcription that finishes after the keyboard is gone would still
     * run its `onSuccess` continuation and `commitText()` into whatever `currentInputConnection`
     * happens to be at that later point - possibly a different field, or a different app entirely,
     * not the one the user actually dictated into. Cancelling a coroutine that's already on its
     * last line (the common case: this runs as part of stopListeningAndTranscribe's own job
     * finishing normally) is a harmless no-op - there's nothing left in it to interrupt.
     */
    private fun resetMicState() {
        handler.removeCallbacksAndMessages(null)
        activeJob?.cancel()
        activeJob = null
        if (micState == MicUiState.LISTENING) {
            // The keyboard is going away (or switching to a new text field) mid-recording -
            // abandon whatever's been captured so far rather than leaving AudioRecord/the mic
            // held open with nothing waiting on the result.
            TranscriptionEngine.cancelRecording()
        }
        micState = MicUiState.IDLE
        listeningSeconds = 0
    }

    private fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Hands off to [MicPermissionActivity] instead of requesting the permission directly, because
     * an `InputMethodService` cannot: see this class's doc comment for the two real apps that
     * confirm the same handoff. `FLAG_ACTIVITY_NEW_TASK` is required (not optional) because
     * `startActivity()` here is being called from a Service context, which has no back stack of
     * its own to start one on.
     */
    private fun requestRecordAudioPermission() {
        startActivity(
            Intent(this, MicPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // --- Key row ---------------------------------------------------------------------------

    private fun onLetterKey(letter: Char) {
        currentInputConnection?.commitText(letter.toString(), 1)
    }

    private fun onSpace() {
        currentInputConnection?.commitText(" ", 1)
    }

    private fun onBackspace() {
        val ic = currentInputConnection ?: return
        val hasSelection = !ic.getSelectedText(0).isNullOrEmpty()
        if (hasSelection) {
            ic.commitText("", 1) // backspace over a selection deletes the selection, not a char before it
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun onEnter() {
        val ic = currentInputConnection ?: return
        val action = (currentInputEditorInfo?.imeOptions ?: EditorInfo.IME_ACTION_NONE) and EditorInfo.IME_MASK_ACTION
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            // A field that declared e.g. "Done"/"Search"/"Send" wants that action, not a newline.
            ic.performEditorAction(action)
        } else {
            // No declared action (typically a multi-line field): a real Enter key event, which
            // is what such fields already know how to turn into a newline.
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    /**
     * Always shows the system input-method picker rather than calling the newer
     * `switchToNextInputMethod(Boolean)` (API 28+). That method - and the
     * `shouldOfferSwitchingToNextInputMethod()` check apps normally gate it behind - both need
     * API 28, but this app's `minSdk` is 26 (see app/build.gradle.kts); `showInputMethodPicker()`
     * has no such floor and needs no version branching. It's also arguably the better fit for a
     * keyboard that only ever declares one subtype (see res/xml/method.xml): "switch to the next
     * subtype/IME" would have nowhere useful to go, whereas the full picker always does.
     */
    private fun onSwitchIme() {
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.showInputMethodPicker()
    }
}
