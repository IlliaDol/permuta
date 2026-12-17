package io.github.illiadol.scramblelock.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.illiadol.scramblelock.data.KeypadMode
import io.github.illiadol.scramblelock.data.LockProfile
import io.github.illiadol.scramblelock.ui.components.CodeCheckPane
import io.github.illiadol.scramblelock.ui.theme.AppIcons

/**
 * Full-screen lock screen. It is hosted in the accessibility overlay window (and in the
 * unused LockActivity), so it uses the opaque app background and hides content from screenshots.
 */
@Composable
fun LockScreen(
    lock: LockProfile,
    onVerify: (CharArray) -> Boolean,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Permuta",
    subtitle: String = "Enter your ${lock.length}-symbol code for ${lock.name}",
    note: String? = null,
    onCancel: (() -> Unit)? = null,
    onWrong: (() -> Unit)? = null,
) {
    val hint = when (lock.keypadMode) {
        KeypadMode.MANUAL -> "Fixed keypad layout. The keys stay in the same places on every unlock."
        KeypadMode.AUTO_EVERY_ATTEMPT, KeypadMode.AUTO_ON_OPEN ->
            "Keys are shuffled when the lock opens and after each wrong code."
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (note != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Text(
                        text = note,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            CodeCheckPane(
                lockId = lock.id,
                charset = lock.charset,
                codeLength = lock.length,
                keypadMode = lock.keypadMode,
                layout = lock.effectiveLayout,
                onVerify = onVerify,
                onVerified = onUnlocked,
                hint = hint,
                onWrong = onWrong,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            if (onCancel != null) {
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
        }
    }
}
