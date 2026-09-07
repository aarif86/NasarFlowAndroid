package sg.nasar.flow.keyboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import sg.nasar.flow.ui.theme.NasarFlowTheme

/**
 * The "small permission-request Activity" that [NasarFlowInputMethodService] hands off to the
 * first time someone taps the mic key without RECORD_AUDIO already granted.
 *
 * Why this exists at all: an [android.inputmethodservice.InputMethodService] is a bound Service,
 * not an Activity, and `ActivityCompat.requestPermissions()` - the only API that can show the
 * system runtime-permission dialog - requires an Activity host. There is no IME-specific
 * exception to this. Two real, published, open-source Android keyboards that request RECORD_AUDIO
 * from inside the IME confirm the same workaround, independently:
 *
 * - FUTO Voice Input (github.com/futo-org/voice-input, on-device Whisper-based dictation, exactly
 *   the same shape of app as Nasar Flow): its setup screen's button calls
 *   `SettingsActivity.requestPermission()`, i.e. an Activity does the actual asking. After two
 *   denials it falls back to `Settings.ACTION_APPLICATION_DETAILS_SETTINGS`.
 * - whisper-to-input (github.com/j3soon/whisper-to-input, also Whisper + a single
 *   InputMethodService with an inline mic key - the closest real precedent to what this file
 *   does): `WhisperInputService.onStartRecording()` checks
 *   `ContextCompat.checkSelfPermission`, and if it isn't granted, does
 *   `startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))`
 *   rather than trying to request it itself. Its `MainActivity.checkPermissions()` then does the
 *   normal `ActivityCompat.requestPermissions(...)` call, with the same Settings fallback as FUTO
 *   for a hard denial.
 *
 * This activity follows that confirmed pattern exactly, as its own dedicated screen rather than
 * folding it into [sg.nasar.flow.MainActivity] (keeps MainActivity free to become the real app
 * home screen later without this one-off flow tangled into it).
 */
class MicPermissionActivity : ComponentActivity() {

    private enum class Outcome { UNASKED, DENIED }

    private var outcome by mutableStateOf(Outcome.UNASKED)

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) finish() else outcome = Outcome.DENIED
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Covers being relaunched (e.g. mic tapped again) after permission was already granted
        // via some other route - nothing to ask, nothing to show.
        if (hasRecordAudioPermission()) {
            finish()
            return
        }

        enableEdgeToEdge()
        setContent {
            NasarFlowTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PermissionRequestScreen(
                        denied = outcome == Outcome.DENIED,
                        onGrantClick = { requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onOpenSettingsClick = ::openAppSettings,
                        onNotNowClick = ::finish,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Covers the user granting it from the app-settings screen (opened below) and switching
        // back here instead of straight to the keyboard.
        if (hasRecordAudioPermission()) finish()
    }

    private fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    // Same fallback both FUTO Voice Input and whisper-to-input use once the system dialog itself
    // is no longer an option (Android stops showing it after a hard/"don't ask again" denial).
    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        )
    }
}

@Composable
private fun PermissionRequestScreen(
    denied: Boolean,
    onGrantClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    onNotNowClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "Microphone access", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (!denied) {
                "Nasar Flow's keyboard turns speech into text. To do that it needs the " +
                    "microphone while you're typing."
            } else {
                "Microphone access was denied. You can still turn it on from this app's " +
                    "settings page."
            },
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        if (!denied) {
            Button(onClick = onGrantClick) { Text("Allow microphone access") }
        } else {
            Button(onClick = onOpenSettingsClick) { Text("Open app settings") }
        }
        TextButton(onClick = onNotNowClick) { Text("Not now") }
    }
}
