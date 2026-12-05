package sg.nasar.flow.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sg.nasar.flow.ModelUiState
import sg.nasar.flow.model.ModelManager

/**
 * Settings: language mode, keyboard setup, and model management. Only the Singlish / English
 * model exists on Android today, so Malay and Arabic are shown as not available yet rather than
 * given buttons that do nothing.
 */
@Composable
internal fun SettingsScreen(
    modelState: ModelUiState,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
        )

        SectionLabel("Language")
        Group {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Language mode", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Auto-detect arrives with the Malay and Arabic models.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "Singlish / English",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }

        SectionLabel("Keyboard")
        Group {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        context.startActivity(
                            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    .padding(16.dp)
            ) {
                Text("Set up the Nasar Flow keyboard", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary)
                Text(
                    "Turn it on in Android's keyboard settings, then dictate into any app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionLabel("Models")
        Group {
            ModelRow(
                title = "Singlish / English",
                subtitle = "${ModelManager.MODEL_SIZE_BYTES / 1_000_000} MB",
                state = modelState,
                onDownloadClick = onDownloadClick,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PlainModelRow("Malay", "Not available on Android yet")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PlainModelRow("Arabic", "Not available on Android yet")
        }

        Text(
            text = "Everything runs on your phone. Audio and text never leave it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp),
    )
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) { Column { content() } }
}

@Composable
private fun PlainModelRow(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ModelRow(title: String, subtitle: String, state: ModelUiState, onDownloadClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        val status = when (state) {
            ModelUiState.Checking -> "Checking…"
            ModelUiState.NotDownloaded -> "$subtitle · not downloaded"
            is ModelUiState.Downloading -> "Downloading…"
            ModelUiState.Verifying -> "Verifying checksum…"
            ModelUiState.PreparingEngine -> "Loading model…"
            ModelUiState.Ready -> "$subtitle · downloaded and ready"
            is ModelUiState.Failed -> "Failed: ${state.message}"
        }
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = if (state is ModelUiState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state is ModelUiState.Downloading) {
            val fraction = if (state.totalBytes > 0) {
                (state.bytesDownloaded.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else 0f
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
        when (state) {
            ModelUiState.NotDownloaded -> FilledTonalButton(onClick = onDownloadClick) { Text("Download") }
            is ModelUiState.Failed -> OutlinedButton(onClick = onDownloadClick) { Text("Retry download") }
            else -> Unit
        }
    }
}
