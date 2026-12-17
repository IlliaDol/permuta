package io.github.illiadol.scramblelock.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.illiadol.scramblelock.data.AppRepository
import io.github.illiadol.scramblelock.data.AppSearch
import io.github.illiadol.scramblelock.data.LockProfile
import io.github.illiadol.scramblelock.data.LockableApp
import io.github.illiadol.scramblelock.ui.components.AppIcon
import io.github.illiadol.scramblelock.ui.components.AppSearchField
import io.github.illiadol.scramblelock.ui.theme.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppsScreen(
    locks: List<LockProfile>,
    assignments: Map<String, String>,
    onAssign: (String, String?) -> Boolean,
    onCreateLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { AppRepository(context) }
    var apps by remember { mutableStateOf<List<LockableApp>?>(null) }
    var query by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var pickerApp by remember { mutableStateOf<LockableApp?>(null) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { repository.loadLockableApps() }
    }

    val lockNames = remember(locks) { locks.associate { it.id to it.name } }
    val filtered = remember(apps, query, showSettings, assignments) {
        val visible = apps.orEmpty().filter { app ->
            showSettings || !app.isSettings || app.packageName in assignments
        }
        AppSearch.filter(visible, query)
    }

    fun toggle(app: LockableApp, shouldLock: Boolean) {
        val changed = if (shouldLock) {
            if (locks.isEmpty()) {
                onCreateLock()
                true
            } else {
                onAssign(app.packageName, locks.first().id)
            }
        } else {
            onAssign(app.packageName, null)
        }
        if (!changed) {
            Toast.makeText(context, "Enter the owner code again to change this lock.", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "banner") {
            ProtectionBanner(
                lockCount = locks.size,
                lockedCount = assignments.size,
                distinctLockCount = assignments.values.distinct().size,
                onCreateLock = onCreateLock,
            )
        }
        item(key = "search") {
            Spacer(Modifier.height(8.dp))
            AppSearchField(
                value = query,
                onValueChange = { query = it },
            )
        }
        item(key = "filter") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = showSettings,
                    onClick = { showSettings = !showSettings },
                    label = { Text("Show Settings app") },
                    leadingIcon = if (showSettings) {
                        { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else {
                        null
                    },
                )
                Spacer(Modifier.weight(1f))
                if (apps != null) {
                    Text(
                        text = "${filtered.size} apps",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        when {
            apps == null -> item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            filtered.isEmpty() -> item(key = "empty") {
                Text(
                    text = "No apps found.",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            else -> items(items = filtered, key = { it.packageName }) { app ->
                val assignedLockName = assignments[app.packageName]?.let { lockNames[it] }
                AppRow(
                    app = app,
                    assignedLockName = assignedLockName,
                    checked = assignedLockName != null,
                    onCheckedChange = { toggle(app, it) },
                    onChooseLock = {
                        if (locks.isEmpty()) onCreateLock() else pickerApp = app
                    },
                )
            }
        }
    }

    val appForPicker = pickerApp
    if (appForPicker != null) {
        LockPickerDialog(
            app = appForPicker,
            locks = locks,
            selectedLockId = assignments[appForPicker.packageName],
            onSelect = { lockId ->
                if (onAssign(appForPicker.packageName, lockId)) {
                    pickerApp = null
                } else {
                    Toast.makeText(context, "Enter the owner code again to change this lock.", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { pickerApp = null },
        )
    }
}

@Composable
private fun ProtectionBanner(
    lockCount: Int,
    lockedCount: Int,
    distinctLockCount: Int,
    onCreateLock: () -> Unit,
) {
    val hasLocks = lockCount > 0
    val container = if (hasLocks) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val border = if (hasLocks) MaterialTheme.colorScheme.outlineVariant else Color.Transparent
    val titleColor = if (hasLocks) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = container,
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (hasLocks) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            } else {
                                Color.White.copy(alpha = 0.35f)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (hasLocks) AppIcons.Shield else AppIcons.Lock,
                        contentDescription = null,
                        tint = if (hasLocks) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = when {
                            !hasLocks -> "Create a lock first"
                            lockedCount == 0 -> "No apps locked yet"
                            lockedCount == 1 -> "1 app locked"
                            else -> "$lockedCount apps locked"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = titleColor,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            !hasLocks -> "A lock holds the code, symbols and keypad for one or more apps."
                            lockedCount == 0 -> "Turn on a switch below to lock an app. Tap the lock name to choose which lock protects it."
                            else -> "Protected by $distinctLockCount ${if (distinctLockCount == 1) "lock" else "locks"}. Unlocking one app does not unlock the others."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasLocks) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        },
                    )
                }
            }
            if (!hasLocks) {
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onCreateLock,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Create lock")
                }
            }
        }
    }
}

@Composable
private fun AppRow(
    app: LockableApp,
    assignedLockName: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onChooseLock: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onChooseLock() }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (app.isSettings) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = "Settings",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (assignedLockName != null) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onChooseLock() },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = AppIcons.Lock,
                        contentDescription = null,
                        tint = if (assignedLockName != null) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = assignedLockName ?: "Choose lock",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (assignedLockName != null) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LockPickerDialog(
    app: LockableApp,
    locks: List<LockProfile>,
    selectedLockId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose lock for ${app.label}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PickerOption(
                    label = "Not locked",
                    selected = selectedLockId == null,
                    onClick = { onSelect(null) },
                )
                locks.forEach { lock ->
                    PickerOption(
                        label = lock.name,
                        selected = selectedLockId == lock.id,
                        onClick = { onSelect(lock.id) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun PickerOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
