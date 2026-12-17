package io.github.illiadol.scramblelock.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.illiadol.scramblelock.keypad.KeypadLayouts
import io.github.illiadol.scramblelock.ui.theme.AppIcons

/**
 * Interactive fixed-layout editor. Tap one key, then another key, to swap them.
 * The keypad is the live preview.
 */
@Composable
fun ManualLayoutEditor(
    charset: String,
    layout: String,
    onLayoutChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember(charset) { mutableStateOf<Char?>(null) }
    val safeLayout = if (KeypadLayouts.isValidLayout(layout, charset)) layout else charset

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Live preview · tap one key, then tap another key to swap them.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = selected?.let { "Selected '$it'. Tap another key to swap." } ?: "Tap a key to select it.",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.heightIn(min = 20.dp),
        )
        Spacer(Modifier.height(4.dp))
        ScrambleKeypad(
            symbols = safeLayout.toList(),
            enabled = true,
            selectedSymbol = selected,
            onKey = { symbol ->
                val current = selected
                when {
                    current == null -> selected = symbol
                    current == symbol -> selected = null
                    else -> {
                        onLayoutChange(KeypadLayouts.swap(safeLayout, current, symbol))
                        selected = null
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    onLayoutChange(KeypadLayouts.shuffledOnce(charset))
                    selected = null
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Shuffle once")
            }
            OutlinedButton(
                onClick = {
                    onLayoutChange(KeypadLayouts.defaultLayout(charset))
                    selected = null
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Reset to default")
            }
        }
    }
}
