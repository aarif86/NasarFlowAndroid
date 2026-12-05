package sg.nasar.flow.ui.dictionary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import sg.nasar.flow.data.DictionaryEntry
import sg.nasar.flow.ui.GroupCard
import sg.nasar.flow.ui.LargeTitle
import sg.nasar.flow.ui.ListRow
import sg.nasar.flow.ui.RowDivider
import sg.nasar.flow.ui.SectionFooter
import sg.nasar.flow.ui.SectionHeader

/**
 * Your corrections: when a transcript contains the "heard as" word or phrase, it is replaced with
 * what you wrote. Only what you add is ever changed (lah, leh and lor are never touched), and
 * the raw transcript stays available in history.
 */
@Composable
internal fun DictionaryScreen(
    entries: List<DictionaryEntry>,
    onChange: (List<DictionaryEntry>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<DictionaryEntry?>(null) }
    var query by remember { mutableStateOf("") }
    val shown = entries.filter {
        query.isBlank() || it.spoken.contains(query, ignoreCase = true) || it.replacement.contains(query, ignoreCase = true)
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            LargeTitle("Dictionary")
            Box(
                Modifier
                    .padding(bottom = 12.dp, end = 4.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { adding = true },
                contentAlignment = Alignment.Center,
            ) { PlusGlyph(MaterialTheme.colorScheme.secondary) }
        }

        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.secondary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        if (entries.isEmpty()) {
            SectionHeader("Your corrections")
            GroupCard {
                ListRow(
                    title = "No corrections yet",
                    subtitle = "Tap + to add one. Example: \"nasar flow\" becomes \"Nasar Flow\".",
                )
            }
        } else if (shown.isEmpty()) {
            SectionHeader("Your corrections")
            GroupCard { ListRow(title = "No matches") }
        } else {
            SectionHeader("Your corrections")
            GroupCard {
                shown.forEachIndexed { i, e ->
                    if (i > 0) RowDivider()
                    ListRow(
                        title = e.replacement,
                        subtitle = "Heard as: ${e.spoken}",
                        onClick = { removing = e },
                    )
                }
            }
        }
        SectionFooter("Words like lah, leh and lor are never changed. Entries only fix names and spellings you add.")
        Box(Modifier.height(24.dp))
    }

    removing?.let { e ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove correction?") },
            text = { Text("\"${e.spoken}\" will no longer become \"${e.replacement}\".") },
            confirmButton = {
                TextButton(onClick = {
                    onChange(entries.filter { it != e })
                    removing = null
                }) { Text("Remove", color = MaterialTheme.colorScheme.tertiary) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel", color = MaterialTheme.colorScheme.secondary) } },
        )
    }

    if (adding) {
        var spoken by remember { mutableStateOf("") }
        var replacement by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Add correction") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(spoken, { spoken = it }, label = { Text("Heard as") }, singleLine = true)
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
                ) { Text("Save", color = MaterialTheme.colorScheme.secondary) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel", color = MaterialTheme.colorScheme.secondary) } },
        )
    }
}

@Composable
private fun PlusGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        drawLine(color, Offset(w * 0.5f, w * 0.1f), Offset(w * 0.5f, w * 0.9f), w * 0.1f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.1f, w * 0.5f), Offset(w * 0.9f, w * 0.5f), w * 0.1f, StrokeCap.Round)
    }
}
