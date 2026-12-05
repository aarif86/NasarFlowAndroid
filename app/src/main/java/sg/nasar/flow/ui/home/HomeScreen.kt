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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sg.nasar.flow.ModelUiState
import sg.nasar.flow.RecordingUiState
import sg.nasar.flow.data.HistoryItem
import sg.nasar.flow.model.ModelManager
import sg.nasar.flow.ui.GroupCard
import sg.nasar.flow.ui.LangBadge
import sg.nasar.flow.ui.LargeTitle
import sg.nasar.flow.ui.ListRow
import sg.nasar.flow.ui.RowDivider
import sg.nasar.flow.ui.SectionFooter
import sg.nasar.flow.ui.SectionHeader
import sg.nasar.flow.ui.theme.GoldSolid
import sg.nasar.flow.ui.theme.GoldSolidTop
import sg.nasar.flow.ui.theme.Terracotta

internal data class HomeState(
    val model: ModelUiState,
    val recording: RecordingUiState,
    val transcript: String,
    val rawTranscript: String,
    val hasMicPermission: Boolean,
    val history: List<HistoryItem> = emptyList(),
)

/**
 * Home: large title, a setup card until the model is ready, one record card (gold mic, result,
 * Clean / Raw control) and a grouped history list. Pure state in, events out; MainActivity owns
 * the real model/recording logic.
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
            .padding(horizontal = 16.dp),
    ) {
        LargeTitle("Nasar Flow")

        if (state.model != ModelUiState.Ready) {
            SetupCard(state.model, onDownloadClick)
            Box(Modifier.height(12.dp))
        }

        RecordCard(state, onMicClick, onClearTranscript)

        HistorySection(state.history)

        SectionFooter("Audio and text never leave this phone.")
        Box(Modifier.height(24.dp))
    }
}

@Composable
private fun SetupCard(state: ModelUiState, onDownloadClick: () -> Unit) {
    GroupCard {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Set up dictation", style = MaterialTheme.typography.titleMedium)
            when (state) {
                ModelUiState.Checking -> Body("Checking for a downloaded model…")
                ModelUiState.NotDownloaded -> {
                    val sizeMb = ModelManager.MODEL_SIZE_BYTES / 1_000_000
                    Body("Download the Singlish / English model once (~$sizeMb MB). After that, dictation works offline.")
                    Button(onClick = onDownloadClick, modifier = Modifier.padding(top = 4.dp)) { Text("Download model") }
                }
                is ModelUiState.Downloading -> {
                    val fraction = if (state.totalBytes > 0) {
                        (state.bytesDownloaded.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    Body("Downloading… ${(fraction * 100).toInt()}%")
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.primaryContainer,
                    )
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
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RecordCard(state: HomeState, onMicClick: () -> Unit, onClear: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val hasText = state.transcript.isNotEmpty()
    val canSwitch = hasText && state.rawTranscript.isNotEmpty() && state.rawTranscript != state.transcript
    var showRaw by remember { mutableStateOf(false) }
    val shown = if (showRaw && canSwitch) state.rawTranscript else state.transcript

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MicButton(
                recording = state.recording,
                enabled = state.model == ModelUiState.Ready,
                onClick = onMicClick,
            )
            Text(
                text = when (state.recording) {
                    RecordingUiState.IDLE -> "Tap to dictate · Singlish"
                    RecordingUiState.RECORDING -> "Listening… tap to stop"
                    RecordingUiState.TRANSCRIBING -> "Transcribing…"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.recording == RecordingUiState.RECORDING) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(top = 14.dp),
            )
            if (!state.hasMicPermission) {
                Text(
                    "Nasar Flow asks for microphone access the first time you record.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (hasText) {
                HorizontalDivider(
                    modifier = Modifier.padding(top = 18.dp, bottom = 14.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LangBadge("SG")
                        val words = shown.trim().split(Regex("\\s+")).size
                        Text(
                            "Just now · $words ${if (words == 1) "word" else "words"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(shown, style = MaterialTheme.typography.bodyLarge)
                    if (canSwitch) {
                        Segmented(
                            options = listOf("Clean", "Raw"),
                            selected = if (showRaw) 1 else 0,
                            onSelect = { showRaw = it == 1 },
                        )
                    }
                    Row {
                        TextButton(onClick = {
                            scope.launch {
                                clipboard.setClipEntry(ClipData.newPlainText("Nasar Flow transcript", shown).toClipEntry())
                            }
                        }) { Text("Copy", color = MaterialTheme.colorScheme.secondary) }
                        TextButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shown)
                            }
                            context.startActivity(Intent.createChooser(send, "Share transcript"))
                        }) { Text("Share", color = MaterialTheme.colorScheme.secondary) }
                        TextButton(onClick = onClear) { Text("Clear", color = MaterialTheme.colorScheme.secondary) }
                    }
                }
            }
        }
    }
}

/** Two-option segmented control (Clean / Raw), styled like the native one. */
@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(10.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The one gold mic: 84dp gold disc inside a soft ring. Recording turns it terracotta with a
 * stop square. The mic glyph is drawn on a Canvas so no icon library is needed.
 */
@Composable
private fun MicButton(recording: RecordingUiState, enabled: Boolean, onClick: () -> Unit) {
    val recordingNow = recording == RecordingUiState.RECORDING
    val busy = recording == RecordingUiState.TRANSCRIBING
    val fill = if (recordingNow) {
        Brush.verticalGradient(listOf(Color(0xFFB4483A), Terracotta))
    } else {
        Brush.verticalGradient(listOf(GoldSolidTop, GoldSolid))
    }
    val ring = (if (recordingNow) MaterialTheme.colorScheme.tertiary else GoldSolid)
        .copy(alpha = if (enabled) 0.16f else 0.08f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(112.dp)
            .clip(CircleShape)
            .background(ring)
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
                .size(84.dp)
                .clip(CircleShape)
                .background(fill)
                .background(Color.Black.copy(alpha = if (enabled) 0f else 0.22f)),
        ) {
            when {
                busy -> CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp, color = Color.White)
                recordingNow -> Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(Color.White))
                else -> MicGlyph()
            }
        }
    }
}

@Composable
internal fun MicGlyph(glyphSize: androidx.compose.ui.unit.Dp = 34.dp) {
    Canvas(Modifier.size(glyphSize)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.075f, cap = StrokeCap.Round)
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.35f, h * 0.04f),
            size = Size(w * 0.30f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.15f, w * 0.15f),
        )
        drawArc(
            color = Color.White,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.20f, h * 0.22f),
            size = Size(w * 0.60f, h * 0.52f),
            style = stroke,
        )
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
    groups.forEach { (day, list) ->
        SectionHeader(
            when (day) {
                today -> "Earlier today"
                today - 86_400_000L -> "Yesterday"
                else -> fmtDay.format(java.util.Date(day))
            }
        )
        GroupCard {
            list.forEachIndexed { i, item ->
                var showRaw by remember { mutableStateOf(false) }
                val differs = item.raw != item.text
                if (i > 0) RowDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (differs) Modifier.clickable { showRaw = !showRaw } else Modifier)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (showRaw) item.raw else item.text,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = if (showRaw) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            fmtTime.format(java.util.Date(item.timeMillis)) +
                                " · On device" +
                                if (differs) (if (showRaw) " · Raw, tap for clean" else " · Tap for raw") else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LangBadge("SG")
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
