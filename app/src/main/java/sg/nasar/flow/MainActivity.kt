package sg.nasar.flow

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import sg.nasar.flow.engine.TranscriptionEngine
import sg.nasar.flow.model.ModelManager
import sg.nasar.flow.ui.AppNavigationBar
import sg.nasar.flow.ui.AppTab
import sg.nasar.flow.data.DictionaryStore
import sg.nasar.flow.data.HistoryItem
import sg.nasar.flow.data.HistoryStore
import sg.nasar.flow.ui.dictionary.DictionaryScreen
import sg.nasar.flow.ui.home.HomeScreen
import sg.nasar.flow.ui.onboarding.Onboarding
import sg.nasar.flow.ui.onboarding.OnboardingScreen
import sg.nasar.flow.ui.home.HomeState
import sg.nasar.flow.ui.settings.SettingsScreen
import sg.nasar.flow.ui.theme.NasarFlowTheme

/**
 * Real functional test screen: download the Singlish model, record real microphone audio, and
 * transcribe it with the real whisper.cpp engine via [TranscriptionEngine] - the fastest way to
 * prove the whole pipeline works before it also has to work inside the more constrained IME (see
 * `NasarFlowInputMethodService`, which shares this exact same `TranscriptionEngine` singleton, and
 * therefore the exact same loaded model, once this screen has loaded it).
 *
 * Replaces the earlier placeholder `HomeScreen` ("Android build - in progress") now that there is
 * an actual feature to show. Also what `res/xml/method.xml`'s `android:settingsActivity` opens
 * when the gear icon next to "Nasar Flow" is tapped in the system's Languages & input screen, and
 * what `NasarFlowInputMethodService` sends the user to if the mic is tapped before the model has
 * been downloaded (see that class's `onMicTapToStart`) - both land here on purpose, since this is
 * now the one place in the app that can actually get the model downloaded.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NasarFlowTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val context = LocalContext.current
                    var onboarded by remember { mutableStateOf(Onboarding.isDone(context)) }
                    if (onboarded) {
                        TranscribeTestScreen()
                    } else {
                        OnboardingScreen(onFinish = {
                            Onboarding.markDone(context)
                            onboarded = true
                        })
                    }
                }
            }
        }
    }
}

internal sealed interface ModelUiState {
    data object Checking : ModelUiState
    data object NotDownloaded : ModelUiState
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : ModelUiState
    data object Verifying : ModelUiState
    data object PreparingEngine : ModelUiState
    data object Ready : ModelUiState
    data class Failed(val message: String) : ModelUiState
}

internal enum class RecordingUiState { IDLE, RECORDING, TRANSCRIBING }

/**
 * No `@Preview` here on purpose, unlike `KeyboardScreen`'s pure-function previews: this screen's
 * state is driven by real async work against `Context`/network/native code
 * (`ModelManager`/`TranscriptionEngine`), not plain parameters a static preview can meaningfully
 * exercise.
 */
@Composable
private fun TranscribeTestScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var modelState by remember { mutableStateOf<ModelUiState>(ModelUiState.Checking) }
    var recordingState by remember { mutableStateOf(RecordingUiState.IDLE) }
    var transcript by remember { mutableStateOf("") }
    var rawTranscript by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(HistoryStore.load(context)) }
    var dictionary by remember { mutableStateOf(DictionaryStore.load(context)) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    suspend fun prepareEngine() {
        modelState = ModelUiState.PreparingEngine
        modelState = when (val result = TranscriptionEngine.prepare(context.applicationContext)) {
            TranscriptionEngine.ReadyState.Ready -> ModelUiState.Ready
            TranscriptionEngine.ReadyState.ModelNotDownloaded -> ModelUiState.NotDownloaded
            is TranscriptionEngine.ReadyState.LoadFailed -> ModelUiState.Failed(result.message)
        }
    }

    // Runs once per screen visit: if an earlier run already downloaded+verified the model, skip
    // straight to loading it - this is the "skip straight to ready if already downloaded" path
    // from the brief.
    LaunchedEffect(Unit) {
        if (ModelManager.isModelReady(context.applicationContext)) {
            prepareEngine()
        } else {
            modelState = ModelUiState.NotDownloaded
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            transcript = ""
            recordingState = RecordingUiState.RECORDING
            TranscriptionEngine.startRecording()
        }
    }

    fun onDownloadClick() {
        scope.launch {
            ModelManager.download(context.applicationContext).collect { state ->
                when (state) {
                    is ModelManager.DownloadState.Progress ->
                        modelState = ModelUiState.Downloading(state.bytesDownloaded, state.totalBytes)
                    ModelManager.DownloadState.Verifying ->
                        modelState = ModelUiState.Verifying
                    ModelManager.DownloadState.Complete ->
                        prepareEngine()
                    is ModelManager.DownloadState.Failed ->
                        modelState = ModelUiState.Failed(state.message)
                }
            }
        }
    }

    fun onMicClick() {
        when (recordingState) {
            RecordingUiState.IDLE -> {
                if (!hasMicPermission) {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    transcript = ""
                    recordingState = RecordingUiState.RECORDING
                    TranscriptionEngine.startRecording()
                }
            }
            RecordingUiState.RECORDING -> {
                recordingState = RecordingUiState.TRANSCRIBING
                scope.launch {
                    val result = TranscriptionEngine.stopAndTranscribe()
                    transcript = result.fold(
                        onSuccess = { raw ->
                            if (raw.isBlank()) {
                                "(no speech detected)"
                            } else {
                                // Dictionary fixes the text; the raw decode is kept in history.
                                val fixed = DictionaryStore.apply(context.applicationContext, raw)
                                rawTranscript = raw
                                history = HistoryStore.add(
                                    context.applicationContext,
                                    HistoryItem(System.currentTimeMillis(), raw, fixed),
                                )
                                fixed
                            }
                        },
                        onFailure = { e -> "Transcription failed: ${e.message}" },
                    )
                    recordingState = RecordingUiState.IDLE
                }
            }
            RecordingUiState.TRANSCRIBING -> Unit
        }
    }

    val homeState = HomeState(
        model = modelState,
        recording = recordingState,
        transcript = transcript,
        rawTranscript = rawTranscript,
        hasMicPermission = hasMicPermission,
        history = history,
    )
    var tab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { AppNavigationBar(selected = tab, onSelect = { tab = it }) },
    ) { inner ->
        when (tab) {
            AppTab.HOME -> HomeScreen(
                state = homeState,
                onDownloadClick = ::onDownloadClick,
                onMicClick = ::onMicClick,
                onClearTranscript = { transcript = ""; rawTranscript = "" },
                modifier = Modifier.padding(inner),
            )
            AppTab.DICTIONARY -> DictionaryScreen(
                entries = dictionary,
                onChange = {
                    dictionary = it
                    DictionaryStore.save(context.applicationContext, it)
                },
                modifier = Modifier.padding(inner),
            )
            AppTab.SETTINGS -> SettingsScreen(
                modelState = modelState,
                onDownloadClick = ::onDownloadClick,
                modifier = Modifier.padding(inner),
            )
        }
    }
}
