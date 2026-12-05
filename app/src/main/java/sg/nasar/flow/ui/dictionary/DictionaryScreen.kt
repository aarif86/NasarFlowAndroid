package sg.nasar.flow.ui.dictionary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sg.nasar.flow.data.DictionaryEntry

/**
 * Your corrections: when the transcript contains the first word or phrase, it is replaced with
 * the second. Only what you add is ever changed (lah, leh and lor are never touched), and the
 * raw transcript stays available in history.
 */
@Composable
internal fun DictionaryScreen(
    entries: List<DictionaryEntry>,
    onChange: (List<DictionaryEntry>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var adding by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(
            "Dictionary",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
        )
        Text(
            "Fix names and terms the model gets wrong. Replaces what you say with what you want, only where you ask.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { adding = true }, modifier = Modifier.padding(vertical = 16.dp)) { Text("Add correction") }
        if (entries.isEmpty()) {
            Text(
                "No corrections yet. Example: \"nasar flow\" becomes \"Nasar Flow\".",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(entries) { index, e ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(e.spoken, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(e.replacement, style = MaterialTheme.typography.bodyLarge)
                        }
                        TextButton(onClick = { onChange(entries.filterIndexed { i, _ -> i != index }) }) { Text("Remove") }
                    }
                }
            }
        }
    }
    if (adding) {
        var spoken by remember { mutableStateOf("") }
        var replacement by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Add correction") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(spoken, { spoken = it }, label = { Text("When it hears") }, singleLine = true)
                    OutlinedTextField(replacement, { replacement = it }, label = { Text("Write") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = spoken.isNotBlank() && replacement.isNotBlank(),
                    onClick = {
                        onChange(entries + DictionaryEntry(spoken.trim(), replacement.trim()))
                        adding = false
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
}
