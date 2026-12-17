package io.github.illiadol.scramblelock.ui.components

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.illiadol.scramblelock.data.KeypadMode
import io.github.illiadol.scramblelock.lock.LockoutTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Code dots, keypad, wrong-code feedback and the persistent lockout countdown.
 *
 * The attempt is counted and saved synchronously BEFORE [onVerify] checks the code. When the
 * code is wrong, the counter stays until a correct unlock. When [onWrong] is set (tamper guard),
 * it runs after a wrong attempt.
 */
@Composable
fun CodeCheckPane(
    lockId: String,
    charset: String,
    codeLength: Int,
    keypadMode: KeypadMode,
    layout: String,
    onVerify: (CharArray) -> Boolean,
    onVerified: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    onWrong: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    remember(context) { LockoutTracker.init(context); true }

    val initial = remember(lockId) { LockoutTracker.state(lockId) }
    var attempts by remember(lockId) { mutableIntStateOf(initial.attempts) }
    var lockoutUntil by remember(lockId) { mutableLongStateOf(initial.lockedUntil) }
    var now by remember(lockId) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var verifying by remember(lockId) { mutableStateOf(false) }
    var resetKey by remember(lockId) { mutableLongStateOf(0L) }
    var reshuffleKey by remember(lockId) { mutableLongStateOf(0L) }
    var shakeKey by remember(lockId) { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(lockoutUntil) {
        while (true) {
            val remaining = lockoutUntil - SystemClock.elapsedRealtime()
            if (remaining <= 0L) break
            delay(minOf(remaining, 250L))
            now = SystemClock.elapsedRealtime()
        }
        now = SystemClock.elapsedRealtime()
    }

    val remainingMs = (lockoutUntil - now).coerceAtLeast(0L)
    val lockedOut = remainingMs > 0L

    fun submit(candidate: CharArray) {
        if (verifying) {
            candidate.fill('\u0000')
            return
        }
        val remaining = LockoutTracker.remainingMs(lockId)
        if (remaining > 0L) {
            val current = LockoutTracker.state(lockId)
            attempts = current.attempts
            lockoutUntil = current.lockedUntil
            now = SystemClock.elapsedRealtime()
            candidate.fill('\u0000')
            return
        }
        verifying = true
        // Write-ahead lockout: count and commit this attempt before checking the code.
        val counted = LockoutTracker.beginAttempt(lockId)
        attempts = counted.attempts
        lockoutUntil = counted.lockedUntil
        now = SystemClock.elapsedRealtime()
        scope.launch {
            val correct = withContext(Dispatchers.Default) {
                runCatching { onVerify(candidate) }.getOrDefault(false)
            }
            candidate.fill('\u0000')
            if (correct) {
                LockoutTracker.recordSuccess(lockId)
                attempts = 0
                lockoutUntil = 0L
                verifying = false
                onVerified()
            } else {
                val state = LockoutTracker.state(lockId)
                attempts = state.attempts
                lockoutUntil = state.lockedUntil
                now = SystemClock.elapsedRealtime()
                verifying = false
                resetKey += 1
                if (keypadMode != KeypadMode.MANUAL) reshuffleKey += 1
                shakeKey += 1
                onWrong?.invoke()
            }
        }
    }

    val statusText = when {
        verifying -> "Checking…"
        lockedOut -> "Too many wrong codes · Try again in ${formatRemaining(remainingMs)}"
        attempts > 0 -> "Wrong code · Attempt $attempts"
        else -> " "
    }
    val statusColor = when {
        lockedOut || (!verifying && attempts > 0) -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (lockedOut || attempts > 0) FontWeight.SemiBold else FontWeight.Normal,
            color = statusColor,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 22.dp)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
        Spacer(Modifier.height(4.dp))
        ScrambledCodeInput(
            charset = charset,
            codeLength = codeLength,
            keypadMode = keypadMode,
            layout = layout,
            resetKey = resetKey,
            reshuffleKey = reshuffleKey,
            shakeKey = shakeKey,
            enabled = !verifying && !lockedOut,
            onComplete = { submit(it) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        if (hint != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            )
        }
    }
}

private fun formatRemaining(remainingMs: Long): String {
    val totalSeconds = ((remainingMs + 999L) / 1000L).coerceAtLeast(1L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
