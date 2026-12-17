package io.github.illiadol.scramblelock.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.illiadol.scramblelock.data.KeypadMode
import io.github.illiadol.scramblelock.keypad.KeypadLayouts
import io.github.illiadol.scramblelock.keypad.Scramble
import io.github.illiadol.scramblelock.ui.theme.AppIcons

/**
 * Code dots, a keypad and a Delete key.
 *
 * The typed symbols are kept in a CharArray and zeroed after each try. In automatic modes,
 * changing [reshuffleKey] turns the keypad into a new random order that differs from the
 * previous order. In [KeypadMode.MANUAL], the keypad always uses [layout].
 */
@Composable
fun ScrambledCodeInput(
    charset: String,
    codeLength: Int,
    keypadMode: KeypadMode,
    layout: String,
    resetKey: Long,
    reshuffleKey: Long,
    shakeKey: Long,
    enabled: Boolean,
    onComplete: (CharArray) -> Unit,
    modifier: Modifier = Modifier,
) {
    val buffer = remember(resetKey, codeLength) { CharArray(codeLength) }
    DisposableEffect(buffer) {
        onDispose { buffer.fill('\u0000') }
    }
    var filled by remember(resetKey) { mutableIntStateOf(0) }

    val lastAutoOrder = remember { arrayOfNulls<String>(1) }
    var symbols by remember(reshuffleKey, charset, keypadMode, layout) {
        mutableStateOf(
            when {
                keypadMode == KeypadMode.MANUAL ->
                    if (KeypadLayouts.isValidLayout(layout, charset)) layout.toList() else charset.toList()
                else -> {
                    val order = Scramble.shuffledDifferent(charset, lastAutoOrder[0])
                    lastAutoOrder[0] = order.joinToString("")
                    order
                }
            },
        )
    }
    val shake = remember { Animatable(0f) }
    val shakeDistance = with(LocalDensity.current) { 14.dp.toPx() }

    LaunchedEffect(shakeKey) {
        if (shakeKey > 0L) {
            shake.snapTo(0f)
            repeat(3) {
                shake.animateTo(shakeDistance, tween(durationMillis = 55))
                shake.animateTo(-shakeDistance, tween(durationMillis = 55))
            }
            shake.animateTo(0f, tween(durationMillis = 55))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = shake.value },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CodeDots(length = codeLength, filled = filled)
        Spacer(Modifier.height(14.dp))
        ScrambleKeypad(
            symbols = symbols,
            enabled = enabled,
            onKey = { symbol ->
                if (enabled && filled < codeLength) {
                    buffer[filled] = symbol
                    filled += 1
                    if (filled == codeLength) {
                        val candidate = buffer.copyOf()
                        buffer.fill('\u0000')
                        onComplete(candidate)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = {
                if (enabled && filled > 0) {
                    filled -= 1
                    buffer[filled] = '\u0000'
                }
            },
            enabled = enabled && filled > 0,
        ) {
            Icon(AppIcons.Backspace, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Delete")
        }
    }
}

@Composable
fun CodeDots(
    length: Int,
    filled: Int,
    modifier: Modifier = Modifier,
) {
    val dotSize = if (length > 8) 10.dp else 12.dp
    val spacing = if (length > 8) 7.dp else 10.dp
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(length) { index ->
            val isFilled = index < filled
            val color = if (isFilled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(if (isFilled) color else Color.Transparent)
                    .border(1.5.dp, color, CircleShape),
            )
        }
    }
}

@Composable
fun ScrambleKeypad(
    symbols: List<Char>,
    enabled: Boolean,
    onKey: (Char) -> Unit,
    modifier: Modifier = Modifier,
    selectedSymbol: Char? = null,
) {
    if (symbols.isEmpty()) return
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val columns = Scramble.columnsFor(symbols.size)
        val rows = (symbols.size + columns - 1) / columns
        val gap = 8.dp
        val widthTile = ((maxWidth - gap * (columns - 1)) / columns).coerceAtMost(76.dp)
        val heightTile = ((maxHeight - gap * (rows - 1)) / rows).coerceAtMost(76.dp)
        val comfortable = minOf(widthTile, heightTile) >= 40.dp
        val tile = if (comfortable) minOf(widthTile, heightTile) else minOf(widthTile, 48.dp)

        val grid: @Composable () -> Unit = {
            KeyGrid(
                symbols = symbols,
                columns = columns,
                tile = tile,
                gap = gap,
                enabled = enabled,
                selectedSymbol = selectedSymbol,
                onKey = onKey,
            )
        }

        if (comfortable) {
            grid()
        } else {
            // Very small screens: keep the keys usable and let the keypad scroll.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                grid()
            }
        }
    }
}

@Composable
private fun KeyGrid(
    symbols: List<Char>,
    columns: Int,
    tile: Dp,
    gap: Dp,
    enabled: Boolean,
    selectedSymbol: Char?,
    onKey: (Char) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(gap),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        symbols.chunked(columns).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.forEach { symbol ->
                    KeyTile(
                        symbol = symbol,
                        tile = tile,
                        enabled = enabled,
                        highlighted = symbol == selectedSymbol,
                        onClick = { onKey(symbol) },
                    )
                }
                repeat(columns - row.size) {
                    Spacer(Modifier.size(tile))
                }
            }
        }
    }
}

@Composable
private fun KeyTile(
    symbol: Char,
    tile: Dp,
    enabled: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val fontSize = when {
        tile < 40.dp -> 16.sp
        tile < 58.dp -> 20.sp
        else -> 26.sp
    }
    val background = if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val textColor = if (highlighted) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .size(tile)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(background)
            .border(if (highlighted) 2.dp else 1.dp, borderColor, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol.toString(),
            color = textColor,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}
