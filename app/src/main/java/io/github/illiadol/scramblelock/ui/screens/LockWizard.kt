package io.github.illiadol.scramblelock.ui.screens

import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.illiadol.scramblelock.data.AppRepository
import io.github.illiadol.scramblelock.data.CharsetPreset
import io.github.illiadol.scramblelock.data.KeypadMode
import io.github.illiadol.scramblelock.data.LockProfile
import io.github.illiadol.scramblelock.data.LockStore
import io.github.illiadol.scramblelock.data.LockableApp
import io.github.illiadol.scramblelock.keypad.KeypadLayouts
import io.github.illiadol.scramblelock.keypad.SymbolSets
import io.github.illiadol.scramblelock.lock.LockoutTracker
import io.github.illiadol.scramblelock.security.CodeHasher
import io.github.illiadol.scramblelock.security.CodePolicy
import io.github.illiadol.scramblelock.ui.components.AppPickerList
import io.github.illiadol.scramblelock.ui.components.CodeCheckPane
import io.github.illiadol.scramblelock.ui.components.ManualLayoutEditor
import io.github.illiadol.scramblelock.ui.components.ScrambledCodeInput
import io.github.illiadol.scramblelock.ui.components.StrengthHint
import io.github.illiadol.scramblelock.ui.theme.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class LockWizardMode { CREATE, EDIT, DELETE }

private enum class LockStep { VERIFY, DETAILS, KEYPAD, LAYOUT, ENTER_CODE, CONFIRM_CODE }

/**
 * Creates a lock, edits a lock (after checking its current code), or deletes a lock
 * (after checking its current code).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LockWizard(
    mode: LockWizardMode,
    existing: LockProfile?,
    locks: List<LockProfile>,
    assignments: Map<String, String>,
    suggestedName: String,
    onCancel: () -> Unit,
    onDone: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember { LockStore.get(context) }
    val scope = rememberCoroutineScope()
    val initialLock = remember { existing }

    var step by remember {
        mutableStateOf(if (mode == LockWizardMode.CREATE) LockStep.DETAILS else LockStep.VERIFY)
    }
    var name by remember { mutableStateOf(existing?.name ?: suggestedName) }
    var assignedPackages by remember {
        mutableStateOf(
            if (existing == null) {
                emptySet()
            } else {
                assignments.filterValues { it == existing.id }.keys.toSet()
            },
        )
    }
    var apps by remember { mutableStateOf<List<LockableApp>?>(null) }
    var appQuery by remember { mutableStateOf("") }
    var preset by remember { mutableStateOf(existing?.preset ?: CharsetPreset.DIGITS) }
    var length by remember { mutableIntStateOf(existing?.length ?: 6) }
    var customSelected by remember {
        mutableStateOf(
            if (existing?.preset == CharsetPreset.CUSTOM) {
                existing.charset.toSet()
            } else {
                (SymbolSets.DIGITS + SymbolSets.UPPERCASE).toSet()
            },
        )
    }
    var keypadMode by remember { mutableStateOf(existing?.keypadMode ?: KeypadMode.AUTO_EVERY_ATTEMPT) }
    var layout by remember {
        mutableStateOf(
            if (existing != null && KeypadLayouts.isValidLayout(existing.layout, existing.charset)) {
                existing.layout
            } else {
                existing?.charset ?: SymbolSets.DIGITS
            },
        )
    }
    var layoutCharset by remember { mutableStateOf(existing?.charset ?: SymbolSets.DIGITS) }
    var changeCode by remember { mutableStateOf(existing == null) }
    var newCharset by remember { mutableStateOf(existing?.charset ?: SymbolSets.DIGITS) }
    var newLength by remember { mutableIntStateOf(existing?.length ?: 6) }
    var firstCode by remember { mutableStateOf<CharArray?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var resetKey by remember { mutableLongStateOf(0L) }
    var reshuffleKey by remember { mutableLongStateOf(0L) }
    var shakeKey by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { AppRepository(context).loadLockableApps() }
    }

    val selectedCharset = when (preset) {
        CharsetPreset.DIGITS -> SymbolSets.DIGITS
        CharsetPreset.LETTERS_DIGITS -> SymbolSets.LETTERS_DIGITS
        CharsetPreset.CUSTOM -> SymbolSets.ALL_ORDERED.filter { it in customSelected }
    }
    val canContinue = selectedCharset.length >= SymbolSets.MIN_CHARSET
    val trimmedName = name.trim()
    val nameError = when {
        trimmedName.isEmpty() -> "Enter a name for this lock."
        locks.any { it.id != initialLock?.id && it.name.equals(trimmedName, ignoreCase = true) } ->
            "Another lock already uses this name."
        else -> null
    }
    val otherLockNames = remember(assignments, locks, initialLock?.id) {
        assignments.mapNotNull { (pkg, lockId) ->
            if (lockId == initialLock?.id) return@mapNotNull null
            locks.firstOrNull { it.id == lockId }?.name?.let { pkg to it }
        }.toMap()
    }
    val charsetChanged = initialLock != null &&
        (selectedCharset != initialLock.charset || length != initialLock.length)
    val requiresNewCode = initialLock == null || charsetChanged || changeCode
    val lengthTooShort = requiresNewCode && CodePolicy.isTooShortForNewCode(length)
    val lengthOptions = if (initialLock != null &&
        initialLock.length < CodePolicy.MIN_NEW_CODE_LENGTH &&
        !requiresNewCode
    ) {
        listOf(initialLock.length) + (CodePolicy.MIN_NEW_CODE_LENGTH..SymbolSets.MAX_CODE_LENGTH)
    } else {
        (CodePolicy.MIN_NEW_CODE_LENGTH..SymbolSets.MAX_CODE_LENGTH).toList()
    }
    val codeCharset = if (step == LockStep.ENTER_CODE || step == LockStep.CONFIRM_CODE) newCharset else selectedCharset
    val codeLength = if (step == LockStep.ENTER_CODE || step == LockStep.CONFIRM_CODE) newLength else length
    val codeLayout = if (keypadMode == KeypadMode.MANUAL) {
        if (KeypadLayouts.isValidLayout(layout, codeCharset)) layout else codeCharset
    } else {
        codeCharset
    }

    fun resetEntry() {
        firstCode?.fill('\u0000')
        firstCode = null
        error = null
        busy = false
        saving = false
        resetKey += 1
        reshuffleKey += 1
    }

    fun saveProfile(profile: LockProfile): Boolean {
        val saved = store.saveLock(profile, assignedPackages)
        if (!saved) {
            error = "Could not save the lock. Open Permuta again with your owner code, then retry."
            return false
        }
        LockoutTracker.recordSuccess(profile.id)
        onDone("Lock saved")
        return true
    }

    fun saveWithoutNewCode() {
        val base = initialLock ?: return
        val profile = base.copy(
            name = trimmedName,
            preset = preset,
            keypadMode = keypadMode,
            layout = if (keypadMode == KeypadMode.MANUAL) {
                if (KeypadLayouts.isValidLayout(layout, base.charset)) layout else base.charset
            } else {
                base.charset
            },
        )
        if (!saveProfile(profile)) {
            resetKey += 1
            reshuffleKey += 1
            shakeKey += 1
        }
    }

    fun saveNewCode(code: CharArray) {
        val charsetToSave = newCharset
        val lengthToSave = newLength
        val presetToSave = preset
        val modeToSave = keypadMode
        val layoutToSave = if (modeToSave == KeypadMode.MANUAL) {
            if (KeypadLayouts.isValidLayout(layout, charsetToSave)) layout else charsetToSave
        } else {
            charsetToSave
        }
        val id = initialLock?.id ?: UUID.randomUUID().toString()
        saving = true
        busy = true
        scope.launch {
            val profile = withContext(Dispatchers.Default) {
                try {
                    runCatching {
                        val salt = CodeHasher.newSalt()
                        val hash = CodeHasher.hash(code, salt, CodeHasher.DEFAULT_ITERATIONS)
                        LockProfile(
                            id = id,
                            name = trimmedName,
                            charset = charsetToSave,
                            length = lengthToSave,
                            preset = presetToSave,
                            keypadMode = modeToSave,
                            layout = layoutToSave,
                            salt = Base64.encodeToString(salt, Base64.NO_WRAP),
                            hash = Base64.encodeToString(hash, Base64.NO_WRAP),
                            iterations = CodeHasher.DEFAULT_ITERATIONS,
                            kdfVersion = CodeHasher.KDF_VERSION_CURRENT,
                        )
                    }.getOrNull()
                } finally {
                    code.fill('\u0000')
                }
            }
            busy = false
            saving = false
            if (profile != null) {
                firstCode = null
                if (!saveProfile(profile)) {
                    resetKey += 1
                    reshuffleKey += 1
                    shakeKey += 1
                }
            } else {
                error = "Could not save the lock. Try again."
                resetKey += 1
                reshuffleKey += 1
                shakeKey += 1
            }
        }
    }

    fun goBack() {
        if (busy || saving) return
        when (step) {
            LockStep.VERIFY, LockStep.DETAILS -> onCancel()
            LockStep.KEYPAD -> step = LockStep.DETAILS
            LockStep.LAYOUT -> step = LockStep.KEYPAD
            LockStep.ENTER_CODE -> {
                error = null
                step = if (keypadMode == KeypadMode.MANUAL) LockStep.LAYOUT else LockStep.KEYPAD
            }
            LockStep.CONFIRM_CODE -> {
                firstCode?.fill('\u0000')
                firstCode = null
                error = null
                resetKey += 1
                reshuffleKey += 1
                step = LockStep.ENTER_CODE
            }
        }
    }

    fun proceedFromKeypad() {
        if (!canContinue || lengthTooShort) return
        newCharset = selectedCharset
        newLength = length
        if (keypadMode == KeypadMode.MANUAL) {
            if (layoutCharset != selectedCharset || !KeypadLayouts.isValidLayout(layout, selectedCharset)) {
                layout = KeypadLayouts.defaultLayout(selectedCharset)
                layoutCharset = selectedCharset
            }
            step = LockStep.LAYOUT
        } else if (requiresNewCode) {
            resetEntry()
            step = LockStep.ENTER_CODE
        } else {
            saveWithoutNewCode()
        }
    }

    fun proceedFromLayout() {
        if (requiresNewCode) {
            resetEntry()
            step = LockStep.ENTER_CODE
        } else {
            saveWithoutNewCode()
        }
    }

    fun submitNewCode(candidate: CharArray) {
        if (busy || saving) {
            candidate.fill('\u0000')
            return
        }
        if (CodePolicy.isTrivial(candidate, newCharset)) {
            candidate.fill('\u0000')
            error = "This code is too easy to guess. Choose a less simple code."
            resetEntry()
            shakeKey += 1
            return
        }
        firstCode = candidate
        error = null
        resetKey += 1
        reshuffleKey += 1
        step = LockStep.CONFIRM_CODE
    }

    fun submitConfirmCode(candidate: CharArray) {
        if (busy || saving) {
            candidate.fill('\u0000')
            return
        }
        val stored = firstCode
        if (stored == null || !stored.contentEquals(candidate)) {
            candidate.fill('\u0000')
            stored?.fill('\u0000')
            firstCode = null
            error = "Codes did not match. Enter your new code again."
            resetKey += 1
            reshuffleKey += 1
            shakeKey += 1
            step = LockStep.ENTER_CODE
            return
        }
        candidate.fill('\u0000')
        firstCode = null
        saveNewCode(stored)
    }

    BackHandler { goBack() }

    val headerTitle = when (step) {
        LockStep.VERIFY -> if (mode == LockWizardMode.DELETE) "Delete lock" else "Enter current code"
        LockStep.DETAILS -> if (initialLock == null) "New lock" else "Edit lock"
        LockStep.KEYPAD -> "Keypad and code"
        LockStep.LAYOUT -> "Arrange the keys"
        LockStep.ENTER_CODE -> "Enter new code"
        LockStep.CONFIRM_CODE -> "Confirm new code"
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { goBack() }) {
                    Icon(AppIcons.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            when (step) {
                LockStep.VERIFY -> {
                    val lockToVerify = initialLock
                    if (lockToVerify != null) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Text(
                                text = if (mode == LockWizardMode.DELETE) {
                                    "Enter the code for \"${lockToVerify.name}\" to delete it. Its apps become unlocked."
                                } else {
                                    "Enter the current code for \"${lockToVerify.name}\" to edit it."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            if (error != null) {
                                Text(
                                    text = error.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            CodeCheckPane(
                                lockId = lockToVerify.id,
                                charset = lockToVerify.charset,
                                codeLength = lockToVerify.length,
                                keypadMode = lockToVerify.keypadMode,
                                layout = lockToVerify.effectiveLayout,
                                onVerify = { candidate -> store.verify(lockToVerify.id, candidate) },
                                onVerified = {
                                    if (mode == LockWizardMode.DELETE) {
                                        if (store.deleteLock(lockToVerify.id)) {
                                            LockoutTracker.recordSuccess(lockToVerify.id)
                                            onDone("Lock deleted. Its apps are unlocked.")
                                        } else {
                                            error = "Could not delete the lock. Open Permuta again with your owner code, then retry."
                                        }
                                    } else {
                                        error = null
                                        step = LockStep.DETAILS
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            )
                        }
                    }
                }

                LockStep.DETAILS -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(40) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Lock name") },
                            placeholder = { Text("e.g. Social, Work, Banking") },
                            singleLine = true,
                            isError = nameError != null,
                            supportingText = if (nameError != null) {
                                { Text(nameError) }
                            } else {
                                null
                            },
                            shape = RoundedCornerShape(14.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Apps using this lock (${assignedPackages.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "An app can belong to one lock. Checked apps move to this lock when you save.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        val loadedApps = apps
                        if (loadedApps == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        } else {
                            AppPickerList(
                                apps = loadedApps,
                                query = appQuery,
                                onQueryChange = { appQuery = it },
                                assignedPackages = assignedPackages,
                                onCheckedChange = { packageName, checked ->
                                    assignedPackages = if (checked) {
                                        assignedPackages + packageName
                                    } else {
                                        assignedPackages - packageName
                                    }
                                },
                                otherLockNames = otherLockNames,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { if (nameError == null) step = LockStep.KEYPAD },
                            enabled = nameError == null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text("Continue")
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }

                LockStep.KEYPAD -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = "1. Pick the symbols for the keypad",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CharsetPreset.entries.forEach { option ->
                                FilterChip(
                                    selected = preset == option,
                                    onClick = { preset = option },
                                    label = { Text(option.title) },
                                    leadingIcon = if (preset == option) {
                                        {
                                            Icon(
                                                imageVector = AppIcons.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = preset.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (preset == CharsetPreset.CUSTOM) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "${customSelected.size} of ${SymbolSets.MAX_CHARSET} selected",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            CustomCharsetPicker(
                                selected = customSelected,
                                onToggle = { symbol ->
                                    customSelected = when {
                                        symbol in customSelected -> customSelected - symbol
                                        customSelected.size < SymbolSets.MAX_CHARSET -> customSelected + symbol
                                        else -> customSelected
                                    }
                                },
                            )
                        }

                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = "2. Pick the code length",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            lengthOptions.forEach { option ->
                                FilterChip(
                                    selected = length == option,
                                    onClick = { length = option },
                                    label = { Text(option.toString(), fontFamily = FontFamily.Monospace) },
                                )
                            }
                        }
                        if (lengthTooShort) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Use at least ${CodePolicy.MIN_NEW_CODE_LENGTH} symbols for a new code. Shorter codes are easier to guess.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = "3. Pick the keypad mode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(8.dp))
                        KeypadMode.entries.forEach { option ->
                            val selected = keypadMode == option
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { keypadMode = option },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = selected, onClick = null)
                                    Spacer(Modifier.width(4.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = option.title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                        Text(
                                            text = option.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (initialLock != null) {
                            Spacer(Modifier.height(16.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "Set a new code",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = if (charsetChanged) {
                                                "A new code is needed because the symbols or length changed."
                                            } else {
                                                "Turn on to enter a new code for this lock."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = charsetChanged || changeCode,
                                        onCheckedChange = { if (!charsetChanged) changeCode = it },
                                        enabled = !charsetChanged,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        StrengthHint(
                            charsetSize = selectedCharset.length.coerceAtLeast(SymbolSets.MIN_CHARSET),
                            length = length,
                        )
                        Spacer(Modifier.height(16.dp))
                        val buttonLabel = when {
                            keypadMode == KeypadMode.MANUAL -> if (requiresNewCode) "Continue to layout" else "Edit layout"
                            requiresNewCode -> "Continue to new code"
                            else -> "Save changes"
                        }
                        Button(
                            onClick = { proceedFromKeypad() },
                            enabled = canContinue && !lengthTooShort && !busy && !saving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(buttonLabel)
                        }
                        if (!canContinue) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Pick at least ${SymbolSets.MIN_CHARSET} symbols.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }

                LockStep.LAYOUT -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = "Arrange the keys for \"$trimmedName\". The same layout is used on every unlock.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        ManualLayoutEditor(
                            charset = newCharset,
                            layout = layout,
                            onLayoutChange = { updated -> layout = updated },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { proceedFromLayout() },
                            enabled = !busy && !saving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(if (requiresNewCode) "Continue to new code" else "Save changes")
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }

                LockStep.ENTER_CODE -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = if (keypadMode == KeypadMode.MANUAL) {
                                "Enter $newLength symbols on your fixed layout."
                            } else {
                                "Enter $newLength symbols. The keypad order is random."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        WizardStatus(text = error, isError = error != null)
                        ScrambledCodeInput(
                            charset = newCharset,
                            codeLength = newLength,
                            keypadMode = keypadMode,
                            layout = codeLayout,
                            resetKey = resetKey,
                            reshuffleKey = reshuffleKey,
                            shakeKey = shakeKey,
                            enabled = !busy && !saving,
                            onComplete = { submitNewCode(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }

                LockStep.CONFIRM_CODE -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = "Enter the same $newLength symbols again.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        WizardStatus(
                            text = if (saving) "Saving…" else error,
                            isError = !saving && error != null,
                        )
                        ScrambledCodeInput(
                            charset = newCharset,
                            codeLength = newLength,
                            keypadMode = keypadMode,
                            layout = codeLayout,
                            resetKey = resetKey,
                            reshuffleKey = reshuffleKey,
                            shakeKey = shakeKey,
                            enabled = !busy && !saving,
                            onComplete = { submitConfirmCode(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardStatus(
    text: String?,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text ?: " ",
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 22.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun CustomCharsetPicker(
    selected: Set<Char>,
    onToggle: (Char) -> Unit,
) {
    val limitReached = selected.size >= SymbolSets.MAX_CHARSET
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SymbolGroup("Digits", SymbolSets.DIGITS, selected, limitReached, onToggle)
        SymbolGroup("Uppercase", SymbolSets.UPPERCASE, selected, limitReached, onToggle)
        SymbolGroup("Lowercase", SymbolSets.LOWERCASE, selected, limitReached, onToggle)
        SymbolGroup("Symbols", SymbolSets.SYMBOLS, selected, limitReached, onToggle)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymbolGroup(
    title: String,
    symbols: String,
    selected: Set<Char>,
    limitReached: Boolean,
    onToggle: (Char) -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            symbols.forEach { symbol ->
                val isSelected = symbol in selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onToggle(symbol) },
                    enabled = isSelected || !limitReached,
                    label = { Text(symbol.toString(), fontFamily = FontFamily.Monospace) },
                )
            }
        }
    }
}
