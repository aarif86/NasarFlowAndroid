package sg.nasar.flow.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

enum class AppTab(val label: String) { HOME("Home"), DICTIONARY("Dictionary"), SETTINGS("Settings") }

/** Floating rounded tab bar with a soft gold pill behind the selected tab. */
@Composable
fun AppNavigationBar(selected: AppTab, onSelect: (AppTab) -> Unit) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 10.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        ) {
            AppTab.entries.forEach { tab ->
                val on = tab == selected
                val tint = if (on) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                NavigationBarItem(
                    selected = on,
                    onClick = { onSelect(tab) },
                    icon = { TabIcon(tab, tint) },
                    label = { Text(tab.label) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedTextColor = MaterialTheme.colorScheme.secondary,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                )
            }
        }
    }
}

// Drawn on a Canvas so no icon library is needed.
@Composable
private fun TabIcon(tab: AppTab, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (tab) {
            AppTab.HOME -> {
                val p = Path().apply {
                    moveTo(w * 0.14f, w * 0.48f)
                    lineTo(w * 0.5f, w * 0.15f)
                    lineTo(w * 0.86f, w * 0.48f)
                    moveTo(w * 0.24f, w * 0.42f)
                    lineTo(w * 0.24f, w * 0.84f)
                    lineTo(w * 0.76f, w * 0.84f)
                    lineTo(w * 0.76f, w * 0.42f)
                }
                drawPath(p, color, style = stroke)
            }
            AppTab.DICTIONARY -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, w * 0.24f); lineTo(w * 0.5f, w * 0.82f)
                    moveTo(w * 0.5f, w * 0.24f); lineTo(w * 0.14f, w * 0.2f); lineTo(w * 0.14f, w * 0.78f); lineTo(w * 0.5f, w * 0.82f)
                    moveTo(w * 0.5f, w * 0.24f); lineTo(w * 0.86f, w * 0.2f); lineTo(w * 0.86f, w * 0.78f); lineTo(w * 0.5f, w * 0.82f)
                }
                drawPath(p, color, style = stroke)
            }
            AppTab.SETTINGS -> {
                listOf(0.25f to 0.65f, 0.5f to 0.32f, 0.75f to 0.55f).forEach { (y, x) ->
                    drawLine(color, Offset(w * 0.14f, w * y), Offset(w * 0.86f, w * y), stroke.width, StrokeCap.Round)
                    drawCircle(color, w * 0.1f, Offset(w * x, w * y))
                }
            }
        }
    }
}
