package sg.nasar.flow.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import sg.nasar.flow.ModelUiState
import sg.nasar.flow.model.ModelManager
import sg.nasar.flow.ui.GroupCard
import sg.nasar.flow.ui.LargeTitle
import sg.nasar.flow.ui.ListRow
import sg.nasar.flow.ui.RowDivider
import sg.nasar.flow.ui.SectionFooter
import sg.nasar.flow.ui.SectionHeader

/**
 * Settings as plain grouped sections. Only the Singlish / English model exists on Android today,
 * so Malay and Arabic say so rather than offering buttons that do nothing.
 */
@Composable
internal fun SettingsScreen(
    modelState: ModelUiState,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val gold = MaterialTheme.colorScheme.secondary
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        LargeTitle("Settings")

        SectionHeader("Languages")
        GroupCard {
            val sizeMb = ModelManager.MODEL_SIZE_BYTES / 1_000_000
            ListRow(
                title = "Singlish and English",
                onClick = if (modelState == ModelUiState.NotDownloaded || modelState is ModelUiState.Failed) onDownloadClick else null,
                trailing = {
                    val (text, color) = when (modelState) {
                        ModelUiState.Checking -> "Checking…" to soft
                        ModelUiState.NotDownloaded -> "Get · $sizeMb MB" to gold
                        is ModelUiState.Downloading -> {
                            val pct = if (modelState.totalBytes > 0) (modelState.bytesDownloaded * 100 / modelState.totalBytes).toInt() else 0
                            "Downloading $pct%" to soft
                        }
                        ModelUiState.Verifying -> "Verifying…" to soft
                        ModelUiState.PreparingEngine -> "Loading…" to soft
                        ModelUiState.Ready -> "Downloaded" to soft
                        is ModelUiState.Failed -> "Retry" to MaterialTheme.colorScheme.error
                    }
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
                },
            )
            if (modelState is ModelUiState.Downloading) {
                val fraction = if (modelState.totalBytes > 0) {
                    (modelState.bytesDownloaded.toFloat() / modelState.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer,
                )
            }
            if (modelState is ModelUiState.Failed) {
                Text(
                    modelState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            RowDivider()
            ListRow("Malay", titleColor = soft, trailing = { Text("Not available yet", style = MaterialTheme.typography.bodyMedium, color = soft) })
            RowDivider()
            ListRow("Arabic", titleColor = soft, trailing = { Text("Not available yet", style = MaterialTheme.typography.bodyMedium, color = soft) })
        }
        SectionFooter("Auto-detect between languages arrives with the Malay and Arabic models.")

        SectionHeader("Output")
        GroupCard {
            ListRow(
                title = "Raw transcript",
                subtitle = "Always one tap away under Raw",
                trailing = { Text("Always kept", style = MaterialTheme.typography.bodyMedium, color = soft) },
            )
        }

        SectionHeader("Keyboard")
        GroupCard {
            ListRow(
                title = "Nasar Flow keyboard",
                subtitle = "Turn it on in Android's keyboard settings",
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
                trailing = { Text("Set up", style = MaterialTheme.typography.bodyMedium, color = gold) },
            )
        }
        SectionFooter("Audio and text never leave this phone. No account. Works in airplane mode.")
        Box(Modifier.height(24.dp))
    }
}
