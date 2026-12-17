package io.github.illiadol.scramblelock.ui.screens

import android.os.SystemClock
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.illiadol.scramblelock.data.CharsetPreset
import io.github.illiadol.scramblelock.data.FailedAttempt
import io.github.illiadol.scramblelock.data.KeypadMode
import io.github.illiadol.scramblelock.data.LockProfile
import io.github.illiadol.scramblelock.data.LockStore
import io.github.illiadol.scramblelock.data.SettingsStore
import io.github.illiadol.scramblelock.data.ThemeMode
import io.github.illiadol.scramblelock.data.VaultStatus
import io.github.illiadol.scramblelock.keypad.SymbolSets
import io.github.illiadol.scramblelock.lock.LockState
import io.github.illiadol.scramblelock.lock.LockoutTracker
import io.github.illiadol.scramblelock.notifications.Notifications
import io.github.illiadol.scramblelock.security.AuthSession
import io.github.illiadol.scramblelock.security.CodeHasher
import io.github.illiadol.scramblelock.security.CodePolicy
import io.github.illiadol.scramblelock.security.RecoveryCode
import io.github.illiadol.scramblelock.ui.ScrambleLockRoot
import io.github.illiadol.scramblelock.ui.components.CodeCheckPane
import io.github.illiadol.scramblelock.ui.components.ScrambledCodeInput
import io.github.illiadol.scramblelock.ui.theme.AppIcons
import io.github.illiadol.scramblelock.ui.theme.ScrambleLockTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val OWNER_CODE_LENGTH = 6
private const val RECOVERY_LOCKOUT_ID = "owner-recovery"
private val OWNER_CHARSET = SymbolSets.DIGITS

private fun formatWait(remainingMs: Long): String {
    val totalSeconds = ((remainingMs + 999L) / 1000L).coerceAtLeast(1L)
    return String.format(Locale.US, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L)
}

/**
 * Root gate. Permuta creates an owner code on first run. Until [AuthSession] is valid,
 * the app shows the scrambled code keypad and hides all lock data and editors.
 */
@Composable
fun ScrambleLockGate() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val store = remember { LockStore.get(appContext) }
    val settings = remember { SettingsStore(appContext) }
    remember { LockoutTracker.init(appContext); Notifications.ensureChannels(appContext); true }

    var revision by remember { mutableIntStateOf(0) }
    var failedLog by remember { mutableStateOf<List<FailedAttempt>>(emptyList()) }
    var themeMode by remember { mutableStateOf(settings.themeMode) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) revision += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val authenticated = AuthSession.valid()
    LaunchedEffect(authenticated, revision) {
        if (authenticated) {
            while (AuthSession.valid()) delay(500)
            revision += 1
        }
    }

    val status = remember(revision) { store.vaultStatus() }
    LaunchedEffect(status, revision) {
        // A retryable vault decrypt failure retries a few times with a short delay. Refresh
        // the waiting screen when it finishes while the app is in front.
        if (status == VaultStatus.RETRY_LATER &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            delay(300)
            revision += 1
        }
    }
    val admin = remember(revision, status) { store.adminLock() }
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    fun unlockSucceeded() {
        AuthSession.start()
        failedLog = store.consumeFailedAttempts()
        revision += 1
    }

    when {
        status != VaultStatus.OK -> ScrambleLockTheme(darkTheme = darkTheme) {
            VaultProblemScreen(
                status = status,
                onRetry = {
                    store.reload()
                    AuthSession.clear()
                    LockState.lockAll()
                    revision += 1
                },
                onErase = {
                    store.eraseAll()
                    LockoutTracker.eraseAll(appContext)
                    AuthSession.clear()
                    LockState.lockAll()
                    revision += 1
                },
            )
        }

        admin == null -> ScrambleLockTheme(darkTheme = darkTheme) {
            OnboardingScreen(
                store = store,
                onFinished = {
                    AuthSession.start()
                    revision += 1
                },
            )
        }

        !authenticated -> ScrambleLockTheme(darkTheme = darkTheme) {
            OwnerUnlockScreen(
                store = store,
                admin = admin,
                onUnlocked = { unlockSucceeded() },
            )
        }

        else -> {
            // Sliding owner session: any touch in the app extends the valid session.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                AuthSession.touch()
                            }
                        }
                    },
            ) {
                ScrambleLockRoot()
            }
            if (failedLog.isNotEmpty()) {
                FailedAttemptsDialog(
                    attempts = failedLog,
                    onDismiss = { failedLog = emptyList() },
                )
            }
        }
    }
}

@Composable
private fun VaultProblemScreen(
    status: VaultStatus,
    onRetry: () -> Unit,
    onErase: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = AppIcons.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(42.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (status == VaultStatus.UNREADABLE) {
                    "Lock vault cannot be read"
                } else {
                    "Lock vault is waiting"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (status == VaultStatus.UNREADABLE) {
                    "Permuta could not decrypt your lock settings. Nothing was reset or overwritten. " +
                        "Apps you protected stay blocked and go to the home screen. If the vault stays " +
                        "unreadable, hold the button below to erase Permuta data, or use Safe Mode or " +
                        "adb shell pm clear io.github.illiadol.scramblelock."
                } else {
                    "Your lock settings cannot be decrypted while the phone screen is locked. " +
                        "Unlock the phone, then tap Retry."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry, shape = RoundedCornerShape(14.dp)) {
                Text("Retry")
            }
            if (status == VaultStatus.UNREADABLE) {
                Spacer(Modifier.height(20.dp))
                HoldToEraseButton(onErase = onErase)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Hold the button for 3 seconds to erase all locks, codes and app assignments. " +
                        "This is like clearing Permuta app data and cannot be undone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private const val ERASE_HOLD_MS = 3_000L

@Composable
private fun HoldToEraseButton(
    onErase: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var holding by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.errorContainer)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        holding = true
                        val released = withTimeoutOrNull(ERASE_HOLD_MS) { tryAwaitRelease() }
                        holding = false
                        if (released == null) onErase()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (holding) "Keep holding to erase…" else "Hold to erase Permuta data",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

private enum class OnboardStep { ENTER_CODE, CONFIRM_CODE, SHOW_RECOVERY }

private data class PendingAdminSetup(
    val profile: LockProfile,
    val recoverySalt: ByteArray,
    val recoveryHash: ByteArray,
    val iterations: Int,
    val recoveryCode: String,
)

@Composable
private fun OnboardingScreen(
    store: LockStore,
    onFinished: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(OnboardStep.ENTER_CODE) }
    var firstCode by remember { mutableStateOf<CharArray?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingSetup by remember { mutableStateOf<PendingAdminSetup?>(null) }
    var resetKey by remember { mutableLongStateOf(0L) }
    var reshuffleKey by remember { mutableLongStateOf(0L) }
    var shakeKey by remember { mutableLongStateOf(0L) }

    fun resetEntry() {
        resetKey += 1
        reshuffleKey += 1
        shakeKey += 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Create your owner code",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = when (step) {
                    OnboardStep.ENTER_CODE -> "This 6-digit code locks the Permuta app itself. You enter it to open the app and change locks. It must not be 000000, 123456 or a repeating pattern."
                    OnboardStep.CONFIRM_CODE -> "Enter the same 6 digits again to confirm."
                    OnboardStep.SHOW_RECOVERY -> "Save your recovery code now."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            if (error != null) {
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            when (step) {
                OnboardStep.ENTER_CODE, OnboardStep.CONFIRM_CODE -> {
                    if (busy) {
                        Spacer(Modifier.height(32.dp))
                        CircularProgressIndicator()
                    } else {
                        Spacer(Modifier.height(8.dp))
                        ScrambledCodeInput(
                            charset = OWNER_CHARSET,
                            codeLength = OWNER_CODE_LENGTH,
                            keypadMode = KeypadMode.AUTO_EVERY_ATTEMPT,
                            layout = OWNER_CHARSET,
                            resetKey = resetKey,
                            reshuffleKey = reshuffleKey,
                            shakeKey = shakeKey,
                            enabled = !busy,
                            onComplete = { candidate ->
                                if (step == OnboardStep.ENTER_CODE) {
                                    if (CodePolicy.isTrivial(candidate, OWNER_CHARSET)) {
                                        candidate.fill('\u0000')
                                        error = "This code is too easy to guess. Choose a less simple code."
                                        resetEntry()
                                    } else {
                                        firstCode = candidate
                                        error = null
                                        resetEntry()
                                        step = OnboardStep.CONFIRM_CODE
                                    }
                                } else {
                                    val stored = firstCode
                                    if (stored == null || !stored.contentEquals(candidate)) {
                                        candidate.fill('\u0000')
                                        stored?.fill('\u0000')
                                        firstCode = null
                                        error = "Codes did not match. Enter your new owner code again."
                                        resetEntry()
                                        step = OnboardStep.ENTER_CODE
                                    } else {
                                        candidate.fill('\u0000')
                                        firstCode = null
                                        busy = true
                                        error = null
                                        val code = stored
                                        scope.launch {
                                            val created = withContext(Dispatchers.Default) {
                                                try {
                                                    val salt = CodeHasher.newSalt()
                                                    val hash = CodeHasher.hash(code, salt, CodeHasher.DEFAULT_ITERATIONS)
                                                    val recovery = RecoveryCode.generate()
                                                    val recoveryChars = recovery.toCharArray()
                                                    val recoverySalt = CodeHasher.newSalt()
                                                    val recoveryHash = CodeHasher.hash(
                                                        recoveryChars,
                                                        recoverySalt,
                                                        CodeHasher.DEFAULT_ITERATIONS,
                                                    )
                                                    recoveryChars.fill('\u0000')
                                                    val profile = LockProfile(
                                                        id = UUID.randomUUID().toString(),
                                                        name = "Owner code",
                                                        charset = OWNER_CHARSET,
                                                        length = OWNER_CODE_LENGTH,
                                                        preset = CharsetPreset.DIGITS,
                                                        keypadMode = KeypadMode.AUTO_EVERY_ATTEMPT,
                                                        layout = OWNER_CHARSET,
                                                        salt = Base64.encodeToString(salt, Base64.NO_WRAP),
                                                        hash = Base64.encodeToString(hash, Base64.NO_WRAP),
                                                        iterations = CodeHasher.DEFAULT_ITERATIONS,
                                                        kdfVersion = CodeHasher.KDF_VERSION_CURRENT,
                                                        admin = true,
                                                    )
                                                    // Keep the admin lock in memory only. It is saved
                                                    // after the owner confirms the recovery code.
                                                    PendingAdminSetup(
                                                        profile = profile,
                                                        recoverySalt = recoverySalt,
                                                        recoveryHash = recoveryHash,
                                                        iterations = CodeHasher.DEFAULT_ITERATIONS,
                                                        recoveryCode = recovery,
                                                    )
                                                } catch (_: Exception) {
                                                    null
                                                } finally {
                                                    code.fill('\u0000')
                                                }
                                            }
                                            busy = false
                                            if (created != null) {
                                                pendingSetup = created
                                                step = OnboardStep.SHOW_RECOVERY
                                            } else {
                                                error = "Could not prepare the owner code. Try again."
                                                resetEntry()
                                                step = OnboardStep.ENTER_CODE
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }

                OnboardStep.SHOW_RECOVERY -> {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = RecoveryCode.format(pendingSetup?.recoveryCode.orEmpty()),
                                style = MaterialTheme.typography.headlineSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Write this 16-character recovery code down and keep it somewhere safe. " +
                                    "Your owner code is not saved until you tap the button below. " +
                                    "It can reset your owner code if you forget it. " +
                                    "Permuta stores only a hash of it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (busy) {
                        CircularProgressIndicator()
                    } else {
                        Button(
                            onClick = {
                                val pending = pendingSetup
                                if (pending != null) {
                                    busy = true
                                    error = null
                                    scope.launch {
                                        val saved = withContext(Dispatchers.Default) {
                                            store.createAdminLock(
                                                pending.profile,
                                                pending.recoverySalt,
                                                pending.recoveryHash,
                                                pending.iterations,
                                            )
                                        }
                                        busy = false
                                        if (saved) {
                                            pendingSetup = null
                                            onFinished()
                                        } else {
                                            pendingSetup = null
                                            error = "Could not save the owner code. Try again."
                                            resetEntry()
                                            step = OnboardStep.ENTER_CODE
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text("I wrote it down")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerUnlockScreen(
    store: LockStore,
    admin: LockProfile,
    onUnlocked: () -> Unit,
) {
    var forgot by remember { mutableStateOf(false) }
    if (forgot) {
        RecoveryResetScreen(
            store = store,
            admin = admin,
            onFinished = {
                LockoutTracker.recordSuccess(admin.id)
                onUnlocked()
            },
            onCancel = { forgot = false },
        )
        return
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Icon(
                    imageVector = AppIcons.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .padding(12.dp)
                        .size(28.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Permuta is locked",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Enter your ${admin.length}-digit owner code to open Permuta.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            CodeCheckPane(
                lockId = admin.id,
                charset = admin.charset,
                codeLength = admin.length,
                keypadMode = admin.keypadMode,
                layout = admin.effectiveLayout,
                onVerify = { code -> store.verify(admin.id, code) },
                onVerified = { onUnlocked() },
                hint = "The keypad is shuffled. After 5 wrong codes a delay starts and stays after a restart.",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            TextButton(onClick = { forgot = true }) {
                Text("Forgot owner code?")
            }
        }
    }
}

private enum class RecoveryStep { ENTER_RECOVERY, NEW_CODE, CONFIRM_CODE, SHOW_NEW_RECOVERY }

private data class PendingRecoveryReset(
    val token: String,
    val profile: LockProfile,
    val recoverySalt: ByteArray,
    val recoveryHash: ByteArray,
    val iterations: Int,
    val recoveryCode: String,
)

@Composable
private fun RecoveryResetScreen(
    store: LockStore,
    admin: LockProfile,
    onFinished: () -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(RecoveryStep.ENTER_RECOVERY) }
    var recoveryInput by remember { mutableStateOf("") }
    var recoveryToken by remember { mutableStateOf<String?>(null) }
    var newFirst by remember { mutableStateOf<CharArray?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingReset by remember { mutableStateOf<PendingRecoveryReset?>(null) }
    var lockoutUntil by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var resetKey by remember { mutableLongStateOf(0L) }
    var reshuffleKey by remember { mutableLongStateOf(0L) }
    var shakeKey by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        onDispose { store.cancelRecoveryReset() }
    }

    LaunchedEffect(lockoutUntil) {
        while (true) {
            val remaining = lockoutUntil - SystemClock.elapsedRealtime()
            if (remaining <= 0L) break
            delay(minOf(remaining, 250L))
            now = SystemClock.elapsedRealtime()
        }
        now = SystemClock.elapsedRealtime()
    }
    val remainingLockoutMs = (lockoutUntil - now).coerceAtLeast(0L)
    val recoveryLockedOut = remainingLockoutMs > 0L

    fun resetEntry() {
        resetKey += 1
        reshuffleKey += 1
        shakeKey += 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = when (step) {
                    RecoveryStep.ENTER_RECOVERY -> "Reset owner code"
                    RecoveryStep.NEW_CODE -> "New owner code"
                    RecoveryStep.CONFIRM_CODE -> "Confirm new owner code"
                    RecoveryStep.SHOW_NEW_RECOVERY -> "New recovery code"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            val statusText = if (recoveryLockedOut) {
                "Too many wrong recovery codes · Try again in ${formatWait(remainingLockoutMs)}"
            } else {
                error
            }
            if (statusText != null) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
            }
            when (step) {
                RecoveryStep.ENTER_RECOVERY -> {
                    Text(
                        text = "Enter the 16-character recovery code you saved at setup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = { value ->
                            recoveryInput = RecoveryCode.normalize(value).take(RecoveryCode.LENGTH)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Recovery code") },
                        placeholder = { Text("XXXX-XXXX-XXXX-XXXX") },
                        singleLine = true,
                        enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password,
                        ),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    if (busy) {
                        CircularProgressIndicator()
                    } else {
                        Button(
                            onClick = {
                                val chars = recoveryInput.toCharArray()
                                recoveryInput = ""
                                busy = true
                                error = null
                                lockoutUntil = LockoutTracker.beginAttempt(RECOVERY_LOCKOUT_ID).lockedUntil
                                now = SystemClock.elapsedRealtime()
                                scope.launch {
                                    val token = withContext(Dispatchers.Default) {
                                        try {
                                            store.verifyRecovery(chars)
                                        } catch (_: Exception) {
                                            null
                                        } finally {
                                            chars.fill('\u0000')
                                        }
                                    }
                                    busy = false
                                    if (token != null) {
                                        LockoutTracker.recordSuccess(RECOVERY_LOCKOUT_ID)
                                        recoveryToken = token
                                        lockoutUntil = 0L
                                        error = null
                                        resetEntry()
                                        step = RecoveryStep.NEW_CODE
                                    } else {
                                        val state = LockoutTracker.state(RECOVERY_LOCKOUT_ID)
                                        lockoutUntil = state.lockedUntil
                                        now = SystemClock.elapsedRealtime()
                                        if (state.lockedUntil <= SystemClock.elapsedRealtime()) {
                                            error = "Wrong recovery code. Check the code and try again."
                                        }
                                    }
                                }
                            },
                            enabled = RecoveryCode.isValidFormat(recoveryInput) && !recoveryLockedOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("Continue")
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                store.cancelRecoveryReset()
                                onCancel()
                            },
                        ) {
                            Text("Back to owner code")
                        }
                    }
                }

                RecoveryStep.NEW_CODE, RecoveryStep.CONFIRM_CODE -> {
                    Text(
                        text = if (step == RecoveryStep.NEW_CODE) {
                            "Enter a new 6-digit owner code. It must not be 000000, 123456 or a repeating pattern."
                        } else {
                            "Enter the same 6 digits again."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (busy) {
                        Spacer(Modifier.height(24.dp))
                        CircularProgressIndicator()
                    } else {
                        ScrambledCodeInput(
                            charset = OWNER_CHARSET,
                            codeLength = OWNER_CODE_LENGTH,
                            keypadMode = KeypadMode.AUTO_EVERY_ATTEMPT,
                            layout = OWNER_CHARSET,
                            resetKey = resetKey,
                            reshuffleKey = reshuffleKey,
                            shakeKey = shakeKey,
                            enabled = !busy,
                            onComplete = { candidate ->
                                if (step == RecoveryStep.NEW_CODE) {
                                    if (CodePolicy.isTrivial(candidate, OWNER_CHARSET)) {
                                        candidate.fill('\u0000')
                                        error = "This code is too easy to guess. Choose a less simple code."
                                        resetEntry()
                                    } else {
                                        newFirst = candidate
                                        error = null
                                        resetEntry()
                                        step = RecoveryStep.CONFIRM_CODE
                                    }
                                } else {
                                    val stored = newFirst
                                    if (stored == null || !stored.contentEquals(candidate)) {
                                        candidate.fill('\u0000')
                                        stored?.fill('\u0000')
                                        newFirst = null
                                        error = "Codes did not match. Enter your new owner code again."
                                        resetEntry()
                                        step = RecoveryStep.NEW_CODE
                                    } else {
                                        candidate.fill('\u0000')
                                        newFirst = null
                                        busy = true
                                        error = null
                                        val code = stored
                                        val resetToken = recoveryToken
                                        scope.launch {
                                            val created = withContext(Dispatchers.Default) {
                                                try {
                                                    if (resetToken == null) {
                                                        null
                                                    } else {
                                                        val salt = CodeHasher.newSalt()
                                                        val hash = CodeHasher.hash(code, salt, CodeHasher.DEFAULT_ITERATIONS)
                                                        val recovery = RecoveryCode.generate()
                                                        val recoveryChars = recovery.toCharArray()
                                                        val recoverySalt = CodeHasher.newSalt()
                                                        val recoveryHash = CodeHasher.hash(
                                                            recoveryChars,
                                                            recoverySalt,
                                                            CodeHasher.DEFAULT_ITERATIONS,
                                                        )
                                                        recoveryChars.fill('\u0000')
                                                        val profile = LockProfile(
                                                            id = admin.id,
                                                            name = "Owner code",
                                                            charset = OWNER_CHARSET,
                                                            length = OWNER_CODE_LENGTH,
                                                            preset = CharsetPreset.DIGITS,
                                                            keypadMode = KeypadMode.AUTO_EVERY_ATTEMPT,
                                                            layout = OWNER_CHARSET,
                                                            salt = Base64.encodeToString(salt, Base64.NO_WRAP),
                                                            hash = Base64.encodeToString(hash, Base64.NO_WRAP),
                                                            iterations = CodeHasher.DEFAULT_ITERATIONS,
                                                            kdfVersion = CodeHasher.KDF_VERSION_CURRENT,
                                                            admin = true,
                                                        )
                                                        // Keep the reset in memory only. It is saved
                                                        // after the owner confirms the new recovery code.
                                                        PendingRecoveryReset(
                                                            token = resetToken,
                                                            profile = profile,
                                                            recoverySalt = recoverySalt,
                                                            recoveryHash = recoveryHash,
                                                            iterations = CodeHasher.DEFAULT_ITERATIONS,
                                                            recoveryCode = recovery,
                                                        )
                                                    }
                                                } catch (_: Exception) {
                                                    null
                                                } finally {
                                                    code.fill('\u0000')
                                                }
                                            }
                                            busy = false
                                            if (created != null) {
                                                pendingReset = created
                                                step = RecoveryStep.SHOW_NEW_RECOVERY
                                            } else {
                                                recoveryToken = null
                                                error = "Could not prepare the new owner code. Enter your recovery code again."
                                                resetEntry()
                                                step = RecoveryStep.ENTER_RECOVERY
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp),
                        )
                    }
                }

                RecoveryStep.SHOW_NEW_RECOVERY -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = RecoveryCode.format(pendingReset?.recoveryCode.orEmpty()),
                                style = MaterialTheme.typography.headlineSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "This is your new recovery code. Your new owner code is not saved until " +
                                    "you tap the button below. Write it down and keep it safe.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (busy) {
                        CircularProgressIndicator()
                    } else {
                        Button(
                            onClick = {
                                val pending = pendingReset
                                if (pending != null) {
                                    busy = true
                                    error = null
                                    scope.launch {
                                        val saved = withContext(Dispatchers.Default) {
                                            store.completeRecoveryReset(
                                                pending.token,
                                                pending.profile,
                                                pending.recoverySalt,
                                                pending.recoveryHash,
                                                pending.iterations,
                                            )
                                        }
                                        busy = false
                                        pendingReset = null
                                        if (saved) {
                                            recoveryToken = null
                                            onFinished()
                                        } else {
                                            recoveryToken = null
                                            store.cancelRecoveryReset()
                                            error = "Could not save the new owner code. Enter your recovery code again."
                                            resetEntry()
                                            step = RecoveryStep.ENTER_RECOVERY
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("I wrote it down")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FailedAttemptsDialog(
    attempts: List<FailedAttempt>,
    onDismiss: () -> Unit,
) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wrong codes since last unlock") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                attempts.takeLast(10).reversed().forEach { attempt ->
                    Text(
                        text = "${formatter.format(Date(attempt.timestamp))} · ${attempt.lockName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (attempts.size > 10) {
                    Text(
                        text = "...and ${attempts.size - 10} more",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
