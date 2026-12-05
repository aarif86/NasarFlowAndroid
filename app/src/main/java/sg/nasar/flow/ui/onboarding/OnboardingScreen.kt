package sg.nasar.flow.ui.onboarding

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sg.nasar.flow.ui.home.MicGlyph
import sg.nasar.flow.ui.theme.GoldHighlight
import sg.nasar.flow.ui.theme.GoldMid
import sg.nasar.flow.ui.theme.GoldSolid
import sg.nasar.flow.ui.theme.WordmarkStyle

/** First-run flag only; no other state. */
object Onboarding {
    private const val PREFS = "nasarflow_ui"
    private const val KEY = "onboarding_done"
    fun isDone(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun markDone(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, true).apply()
    }
}

/** Three screens: welcome, add the keyboard (a real sequence, so numbered), why the microphone. */
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onFinish() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(24.dp))
            when (step) {
                0 -> {
                    AppTile()
                    Text(
                        "Say it how you say it.",
                        style = WordmarkStyle,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 28.dp, bottom = 12.dp),
                    )
                    Body("Dictation that understands Singlish, and leaves your lah, leh and lor alone.")
                    Spacer(Modifier.height(20.dp))
                    Assure("Everything runs on this phone. Your voice is never sent anywhere.")
                }
                1 -> {
                    Heading("Add the keyboard")
                    Body("Four quick steps in Android settings.")
                    Spacer(Modifier.height(12.dp))
                    Step(1, "Open keyboard settings", "Tap the button below, it opens the right page.")
                    Step(2, "Turn on Nasar Flow", "Find it in the list of keyboards.")
                    Step(3, "Confirm when Android asks", "That is Android's standard keyboard warning.")
                    Step(4, "Switch to it in any app", "Tap the keyboard icon at the bottom and choose Nasar Flow.")
                }
                else -> {
                    Heading("Why the microphone?")
                    Body("Android needs your permission before any app can listen. Nasar Flow only listens while you tap its mic.")
                    Spacer(Modifier.height(20.dp))
                    Assure("No network use. No account. Audio and text stay on this phone, and the raw transcript is always kept.")
                }
            }
        }

        when (step) {
            0 -> PrimaryButton("Continue") { step = 1 }
            1 -> {
                PrimaryButton("Open keyboard settings") {
                    context.startActivity(
                        Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                TextButton(onClick = { step = 2 }, modifier = Modifier.fillMaxWidth()) {
                    Text("I've done this", color = MaterialTheme.colorScheme.secondary)
                }
            }
            else -> {
                PrimaryButton("Allow microphone") { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                TextButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
                    Text("Not now", color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().height(50.dp),
    ) { Text(text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun AppTile() {
    Box(
        Modifier
            .size(76.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(Brush.linearGradient(listOf(GoldHighlight, GoldMid, GoldSolid))),
        contentAlignment = Alignment.Center,
    ) { MicGlyph(38.dp) }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
    )
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Assure(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun Step(n: Int, title: String, hint: String) {
    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { Text("$n", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
