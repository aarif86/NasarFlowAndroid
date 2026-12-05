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
import androidx.compose.foundation.shape.RoundedCornerShape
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
 * The keyboard's entire visible surface: a mic row, one row of quick-fix letter keys, and a
 * bottom row (switch-keyboard, backspace, space, enter). Pure function of state in, events out -
 * NasarFlowInputMethodService owns all the actual state and Android plumbing.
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
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MicRow(state = micState, seconds = listeningSeconds, onClick = onMicClick)
                QuickKeyRow(onKeyClick = onKeyClick)
                BottomRow(
                    onSwitchIme = onSwitchIme,
                    onBackspace = onBackspace,
                    onSpace = onSpace,
                    onEnter = onEnter,
                )
            }
        }
    }
}

@Composable
private fun MicRow(state: MicUiState, seconds: Int, onClick: () -> Unit) {
    val label = when (state) {
        MicUiState.IDLE -> "Tap to speak"
        MicUiState.LISTENING -> "●  Listening… ${seconds}s – tap to stop"
        MicUiState.TRANSCRIBING -> "Transcribing…"
    }
    val containerColor = when (state) {
        MicUiState.IDLE -> MaterialTheme.colorScheme.primary
        MicUiState.LISTENING -> MaterialTheme.colorScheme.error
        MicUiState.TRANSCRIBING -> MaterialTheme.colorScheme.secondary
    }
    Button(
        onClick = onClick,
        enabled = state != MicUiState.TRANSCRIBING,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        if (state == MicUiState.TRANSCRIBING) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSecondary,
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(text = label, fontWeight = FontWeight.Medium)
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
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Globe key: every custom keyboard needs a way back to the user's other keyboards.
        // Always shown, unconditionally wired to the system picker - see onSwitchIme()'s doc
        // comment in NasarFlowInputMethodService for why that's a deliberate simplification.
        KeyButton(label = "🌐", modifier = Modifier.weight(1f), onClick = onSwitchIme)
        KeyButton(label = "⌫", modifier = Modifier.weight(1f), onClick = onBackspace)
        KeyButton(label = "space", modifier = Modifier.weight(4f), onClick = onSpace)
        KeyButton(label = "⏎", modifier = Modifier.weight(1f), onClick = onEnter)
    }
}

@Composable
private fun KeyButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(42.dp),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(text = label, fontSize = 15.sp)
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
