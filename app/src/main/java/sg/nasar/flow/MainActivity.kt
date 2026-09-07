package sg.nasar.flow

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import sg.nasar.flow.engine.TranscriptionEngine
import sg.nasar.flow.model.ModelManager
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
                    TranscribeTestScreen()
                }
            }
        }
    }
}

private sealed interface ModelUiState {
    data object Checking : ModelUiState
    data object NotDownloaded : ModelUiState
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : ModelUiState
    data object Verifying : ModelUiState
    data object PreparingEngine : ModelUiState
    data object Ready : ModelUiState
    data class Failed(val message: String) : ModelUiState
}

private enum class RecordingUiState { IDLE, RECORDING, TRANSCRIBING }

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
                        onSuccess = { text -> text.ifBlank { "(no speech detected)" } },
                        onFailure = { e -> "Transcription failed: ${e.message}" },
                    )
                    recordingState = RecordingUiState.IDLE
                }
            }
            RecordingUiState.TRANSCRIBING -> Unit
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = "Nasar Flow", style = MaterialTheme.typography.headlineMedium)
        Text(
            text = "Real whisper.cpp transcription test – Singlish/English model",
            style = MaterialTheme.typography.bodyMedium,
        )

        HorizontalDivider()

        ModelStatusSection(state = modelState, onDownloadClick = ::onDownloadClick)

        HorizontalDivider()

        Text(text = "Record", style = MaterialTheme.typography.titleMedium)
        Button(
            onClick = ::onMicClick,
            enabled = modelState == ModelUiState.Ready && recordingState != RecordingUiState.TRANSCRIBING,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            if (recordingState == RecordingUiState.TRANSCRIBING) {
                CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
            } else {
                Text(
                    when (recordingState) {
                        RecordingUiState.IDLE -> "Tap to record"
                        RecordingUiState.RECORDING -> "Tap to stop and transcribe"
                        RecordingUiState.TRANSCRIBING -> "Transcribing…"
                    }
                )
            }
        }
        if (!hasMicPermission) {
            Text(
                text = "Microphone permission is required to record.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (transcript.isNotEmpty()) {
            HorizontalDivider()
            Text(text = "Transcript", style = MaterialTheme.typography.titleMedium)
            Text(text = transcript, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun ModelStatusSection(state: ModelUiState, onDownloadClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = "Model", style = MaterialTheme.typography.titleMedium)
        when (state) {
            ModelUiState.Checking -> Text("Checking for a downloaded model…")

            ModelUiState.NotDownloaded -> {
                val sizeMb = ModelManager.MODEL_SIZE_BYTES / 1_000_000
                Text("Not downloaded yet (~$sizeMb MB).")
                OutlinedButton(onClick = onDownloadClick) { Text("Download model") }
            }

            is ModelUiState.Downloading -> {
                val fraction = if (state.totalBytes > 0) {
                    (state.bytesDownloaded.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Text("Downloading… ${(fraction * 100).toInt()}%")
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            }

            ModelUiState.Verifying -> Text("Verifying checksum…")

            ModelUiState.PreparingEngine -> Text("Loading model into whisper.cpp…")

            ModelUiState.Ready -> Text("Ready.")

            is ModelUiState.Failed -> {
                Text("Failed: ${state.message}")
                OutlinedButton(onClick = onDownloadClick) { Text("Retry download") }
            }
        }
    }
}
