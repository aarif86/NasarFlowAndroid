package sg.nasar.flow.ui.home

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import sg.nasar.flow.ModelUiState
import sg.nasar.flow.RecordingUiState
import sg.nasar.flow.data.HistoryItem
import sg.nasar.flow.model.ModelManager
import sg.nasar.flow.ui.theme.GoldHighlight
import sg.nasar.flow.ui.theme.GoldMid
import sg.nasar.flow.ui.theme.GoldSolid
import sg.nasar.flow.ui.theme.Terracotta
import sg.nasar.flow.ui.theme.WordmarkStyle

internal data class HomeState(
    val model: ModelUiState,
    val recording: RecordingUiState,
    val transcript: String,
    val hasMicPermission: Boolean,
    val history: List<HistoryItem> = emptyList(),
)

/**
 * Home: wordmark, a setup card that only exists until the model is ready, the transcript card
 * with copy/share/clear, and one gold mic. Pure state in, events out; MainActivity owns the real
 * model/recording logic, which this redesign deliberately leaves untouched.
 */
@Composable
internal fun HomeScreen(
    state: HomeState,
    onDownloadClick: () -> Unit,
    onMicClick: () -> Unit,
    onClearTranscript: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Nasar Flow",
            style = WordmarkStyle,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(vertical = 12.dp),
        )

        if (state.model == ModelUiState.Ready) {
            ReadyChip()
        } else {
            SetupCard(state.model, onDownloadClick)
        }

        TranscriptCard(
            transcript = state.transcript,
            recording = state.recording,
            onClear = onClearTranscript,
        )

        Spacer(Modifier.height(8.dp))
        MicButton(
            recording = state.recording,
            enabled = state.model == ModelUiState.Ready,
            onClick = onMicClick,
        )
        Text(
            text = when (state.recording) {
                RecordingUiState.IDLE -> "Tap to dictate"
                RecordingUiState.RECORDING -> "Listening… tap to stop"
                RecordingUiState.TRANSCRIBING -> "Transcribing…"
            },
            style = MaterialTheme.typography.labelLarge,
            color = if (state.recording == RecordingUiState.RECORDING) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        if (!state.hasMicPermission) {
            Text(
                text = "Nasar Flow will ask for microphone access the first time you record.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HistorySection(state.history)
        Text(
            text = "Everything stays on your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
    }
}

@Composable
private fun ReadyChip() {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Text(
            text = "Singlish / English model ready",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun SetupCard(state: ModelUiState, onDownloadClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Set up dictation",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            when (state) {
                ModelUiState.Checking -> Body("Checking for a downloaded model…")
                ModelUiState.NotDownloaded -> {
                    val sizeMb = ModelManager.MODEL_SIZE_BYTES / 1_000_000
                    Body("Download the Singlish / English model once (~$sizeMb MB). After that, dictation works offline.")
                    Button(onClick = onDownloadClick) { Text("Download model") }
                }
                is ModelUiState.Downloading -> {
                    val fraction = if (state.totalBytes > 0) {
                        (state.bytesDownloaded.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    Body("Downloading… ${(fraction * 100).toInt()}%")
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                }
                ModelUiState.Verifying -> Body("Verifying checksum…")
                ModelUiState.PreparingEngine -> Body("Loading model into whisper.cpp…")
                ModelUiState.Ready -> Unit
                is ModelUiState.Failed -> {
                    Text(
                        text = "Failed: ${state.message}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(onClick = onDownloadClick) { Text("Retry download") }
                }
            }
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun TranscriptCard(transcript: String, recording: RecordingUiState, onClear: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val hasText = transcript.isNotEmpty()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (hasText) transcript else when (recording) {
                    RecordingUiState.IDLE -> "Tap the mic and start speaking."
                    RecordingUiState.RECORDING -> "Listening…"
                    RecordingUiState.TRANSCRIBING -> "Transcribing…"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (hasText) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (hasText) {
                val words = transcript.trim().split(Regex("\\s+")).size
                Text(
                    text = "$words ${if (words == 1) "word" else "words"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        scope.launch {
                            clipboard.setClipEntry(
                                ClipData.newPlainText("Nasar Flow transcript", transcript).toClipEntry()
                            )
                        }
                    }) { Text("Copy") }
                    TextButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, transcript)
                        }
                        context.startActivity(Intent.createChooser(send, "Share transcript"))
                    }) { Text("Share") }
                    TextButton(onClick = onClear) { Text("Clear") }
                }
            }
        }
    }
}

/**
 * The one gold mic: a 88dp gold-gradient disc inside a soft halo. Recording turns it terracotta
 * with a stop square. The mic glyph is drawn on a Canvas so no icon library is needed.
 */
@Composable
private fun MicButton(recording: RecordingUiState, enabled: Boolean, onClick: () -> Unit) {
    val recordingNow = recording == RecordingUiState.RECORDING
    val busy = recording == RecordingUiState.TRANSCRIBING
    val fill = if (recordingNow) {
        Brush.linearGradient(listOf(Color(0xFFC4584A), Terracotta))
    } else {
        Brush.linearGradient(listOf(GoldHighlight, GoldMid, GoldSolid))
    }
    val haloColor = (if (recordingNow) Terracotta else GoldMid).copy(alpha = if (enabled) 0.18f else 0.08f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(132.dp)
            .clip(CircleShape)
            .background(haloColor)
            .clickable(
                enabled = enabled && !busy,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics {
                role = Role.Button
                contentDescription = when (recording) {
                    RecordingUiState.IDLE -> "Start dictation"
                    RecordingUiState.RECORDING -> "Stop and transcribe"
                    RecordingUiState.TRANSCRIBING -> "Transcribing"
                }
            }
            .testTag("mic"),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(fill)
                .background(Color.Black.copy(alpha = if (enabled) 0f else 0.25f)),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 3.dp,
                    color = Color.White,
                )
            } else if (recordingNow) {
                Box(Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).background(Color.White))
            } else {
                MicGlyph()
            }
        }
    }
}

@Composable
private fun MicGlyph() {
    Canvas(Modifier.size(34.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.075f, cap = StrokeCap.Round)
        // capsule
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.35f, h * 0.04f),
            size = Size(w * 0.30f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.15f, w * 0.15f),
        )
        // cradle arc
        drawArc(
            color = Color.White,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.20f, h * 0.22f),
            size = Size(w * 0.60f, h * 0.52f),
            style = stroke,
        )
        // stem + base
        drawLine(Color.White, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h * 0.92f), stroke.width, StrokeCap.Round)
        drawLine(Color.White, Offset(w * 0.34f, h * 0.94f), Offset(w * 0.66f, h * 0.94f), stroke.width, StrokeCap.Round)
    }
}

@Composable
private fun HistorySection(items: List<HistoryItem>) {
    if (items.isEmpty()) return
    val fmtDay = remember { java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault()) }
    val fmtTime = remember { java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()) }
    val today = remember { dayStart(System.currentTimeMillis()) }
    val groups = items.groupBy { dayStart(it.timeMillis) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        groups.forEach { (day, list) ->
            Text(
                text = when (day) {
                    today -> "Today"
                    today - 86_400_000L -> "Yesterday"
                    else -> fmtDay.format(java.util.Date(day))
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            list.forEach { item ->
                var showRaw by remember { mutableStateOf(false) }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (showRaw) item.raw else item.text, style = MaterialTheme.typography.bodyLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                fmtTime.format(java.util.Date(item.timeMillis)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (item.raw != item.text) {
                                TextButton(onClick = { showRaw = !showRaw }) { Text(if (showRaw) "Show corrected" else "Show raw") }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun dayStart(millis: Long): Long {
    val c = java.util.Calendar.getInstance().apply {
        timeInMillis = millis
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }
    return c.timeInMillis
}
