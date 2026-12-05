package sg.nasar.flow.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import sg.nasar.flow.ui.theme.NasarFlowTheme

/**
 * What the mic control should show. Deliberately mirrors the iOS app's
 * `KeyboardView.FlowUIState` (same product, see NasarFlowInputMethodService's doc comment for
 * why the two platforms otherwise diverge) - minus `.inactive`/`.failed`, which don't apply
 * here yet: Android has no "activate a background session first" step (that whole mechanism
 * exists on iOS only to work around the keyboard-extension mic ban), and there is no real
 * failure mode to land in until WhisperBridge actually exists.
 */
enum class MicUiState { IDLE, LISTENING, TRANSCRIBING }

// Top physical QWERTY row only, on purpose - see the brief this skeleton was built from: a full
// layout (3-4 rows, shift, symbols, autocorrect) is explicitly out of scope for a skeleton, and
// for a dictation-first keyboard these are realistically just a "quick fix a word" row rather
// than the primary input method, so a handful of keys is the right amount, not a placeholder.
private val QUICK_KEYS = charArrayOf('q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p')

/**
 * The keyboard's visible surface, to the mockup: a thin status strip, one row of quick-fix keys, a
 * bottom row with the one gold mic key. While listening, the keys step aside for a waveform and
 * one large Stop. Pure function of state in, events out - NasarFlowInputMethodService owns all the
 * actual state and Android plumbing.
 */
@Composable
fun NasarFlowKeyboardScreen(
    micState: MicUiState,
    listeningSeconds: Int,
    onMicClick: () -> Unit,
    onKeyClick: (Char) -> Unit,
    onSpace: () -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onSwitchIme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NasarFlowTheme {
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (micState) {
                    MicUiState.IDLE -> {
                        StatusStrip("Ready", "Singlish")
                        QuickKeyRow(onKeyClick = onKeyClick)
                        BottomRow(
                            onSwitchIme = onSwitchIme,
                            onBackspace = onBackspace,
                            onSpace = onSpace,
                            onEnter = onEnter,
                            onMic = onMicClick,
                        )
                    }
                    MicUiState.LISTENING -> {
                        ListeningPanel(seconds = listeningSeconds)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KeyButton("\uD83C\uDF10", Modifier.weight(1f), onClick = onSwitchIme)
                            Button(
                                onClick = onMicClick,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary,
                                ),
                                modifier = Modifier.weight(3.2f).height(56.dp),
                            ) { Text("Stop", fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
                            KeyButton("\u232B", Modifier.weight(1f), onClick = onBackspace)
                        }
                    }
                    MicUiState.TRANSCRIBING -> {
                        Row(
                            Modifier.fillMaxWidth().height(96.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Transcribing…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusStrip(status: String, language: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
        Spacer(Modifier.width(8.dp))
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Text(language, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Animated level bars while listening. Decorative: it does not read the microphone level. */
@Composable
private fun ListeningPanel(seconds: Int) {
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "phase",
    )
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.height(34.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in 0 until 14) {
                val level = 0.25f + 0.75f * abs(sin((phase + i * 0.11f) * 2f * PI.toFloat()))
                Box(
                    Modifier
                        .width(4.dp)
                        .height((34 * level).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.tertiary)
                )
            }
        }
        Text(
            "Listening · ${seconds}s. Tap Stop to insert.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun QuickKeyRow(onKeyClick: (Char) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (key in QUICK_KEYS) {
            KeyButton(
                label = key.uppercaseChar().toString(),
                modifier = Modifier.weight(1f),
                onClick = { onKeyClick(key) },
            )
        }
    }
}

@Composable
private fun BottomRow(
    onSwitchIme: () -> Unit,
    onBackspace: () -> Unit,
    onSpace: () -> Unit,
    onEnter: () -> Unit,
    onMic: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Globe key: every custom keyboard needs a way back to the user's other keyboards.
        KeyButton(label = "\uD83C\uDF10", modifier = Modifier.weight(1f), onClick = onSwitchIme)
        KeyButton(label = "\u232B", modifier = Modifier.weight(1f), onClick = onBackspace)
        KeyButton(label = "Singlish", modifier = Modifier.weight(3f), onClick = onSpace, soft = true)
        // The one gold key.
        Button(
            onClick = onMic,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White),
            modifier = Modifier.weight(1.3f).height(42.dp),
        ) { sg.nasar.flow.ui.home.MicGlyph(22.dp) }
        KeyButton(label = "\u23CE", modifier = Modifier.weight(1f), onClick = onEnter)
    }
}

@Composable
private fun KeyButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit, soft: Boolean = false) {
    Button(
        onClick = onClick,
        modifier = modifier.height(42.dp),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (soft) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 1.dp),
    ) {
        Text(text = label, fontSize = if (soft) 12.sp else 16.sp, maxLines = 1)
    }
}

@Preview(showBackground = true)
@Composable
private fun NasarFlowKeyboardScreenIdlePreview() {
    NasarFlowKeyboardScreen(
        micState = MicUiState.IDLE,
        listeningSeconds = 0,
        onMicClick = {},
        onKeyClick = {},
        onSpace = {},
        onBackspace = {},
        onEnter = {},
        onSwitchIme = {},
    )
}

@Preview(showBackground = true)
@Composable
private fun NasarFlowKeyboardScreenListeningPreview() {
    NasarFlowKeyboardScreen(
        micState = MicUiState.LISTENING,
        listeningSeconds = 4,
        onMicClick = {},
        onKeyClick = {},
        onSpace = {},
        onBackspace = {},
        onEnter = {},
        onSwitchIme = {},
    )
}
