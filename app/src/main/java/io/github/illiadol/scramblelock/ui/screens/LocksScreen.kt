package io.github.illiadol.scramblelock.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.illiadol.scramblelock.data.AppRepository
import io.github.illiadol.scramblelock.data.KeypadMode
import io.github.illiadol.scramblelock.data.LockProfile
import io.github.illiadol.scramblelock.data.LockableApp
import io.github.illiadol.scramblelock.ui.theme.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class WizardRequest(val mode: LockWizardMode, val lockId: String? = null)

@Composable
fun LocksScreen(
    locks: List<LockProfile>,
    assignments: Map<String, String>,
    onLocksChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var wizard by remember {
        mutableStateOf(if (locks.isEmpty()) WizardRequest(LockWizardMode.CREATE) else null)
    }
    var apps by remember { mutableStateOf<List<LockableApp>?>(null) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { AppRepository(context).loadLockableApps() }
    }

    val request = wizard
    if (request != null) {
        val existing = request.lockId?.let { id -> locks.firstOrNull { it.id == id } }
        if (request.mode != LockWizardMode.CREATE && existing == null) {
            wizard = null
            return
        }
        LockWizard(
            mode = request.mode,
            existing = existing,
            locks = locks,
            assignments = assignments,
            suggestedName = if (locks.isEmpty()) "My lock" else "Lock ${locks.size + 1}",
            onCancel = { wizard = null },
            onDone = { message ->
                wizard = null
                onLocksChanged()
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            },
            modifier = modifier,
        )
        return
    }

    val appLabels = remember(apps) { apps.orEmpty().associate { it.packageName to it.label } }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Locks",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Each lock has its own code, symbols and keypad.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { wizard = WizardRequest(LockWizardMode.CREATE) },
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New lock")
                }
            }
            Text(
                text = "One lock can protect one app or several apps. Unlocking one app unlocks that app only, not the other apps in the same lock.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (locks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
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
                            text = "No locks yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Create your first lock to protect an app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { wizard = WizardRequest(LockWizardMode.CREATE) },
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("Create first lock")
                        }
                    }
                }
            } else {
                locks.forEach { lock ->
                    val assigned = assignments.filterValues { it == lock.id }.keys
                    LockCard(
                        lock = lock,
                        assignedPackages = assigned,
                        appLabels = appLabels,
                        onEdit = { wizard = WizardRequest(LockWizardMode.EDIT, lock.id) },
                        onDelete = { wizard = WizardRequest(LockWizardMode.DELETE, lock.id) },
                    )
                }
                Text(
                    text = "To move an app to another lock, edit the lock or use the Apps tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LockCard(
    lock: LockProfile,
    assignedPackages: Set<String>,
    appLabels: Map<String, String>,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val modeLabel = when (lock.keypadMode) {
        KeypadMode.AUTO_EVERY_KEY -> "Shuffle every key · strongest against video attacks"
        KeypadMode.AUTO_EVERY_ATTEMPT -> "Shuffle per attempt · on open and after a wrong code"
        KeypadMode.MANUAL -> "Manual fixed layout · vulnerable to video attacks"
    }
    val appSummary = if (assignedPackages.isEmpty()) {
        "No apps assigned yet."
    } else {
        val labels = assignedPackages.map { appLabels[it] ?: it }.sorted()
        val shown = labels.take(3).joinToString(", ")
        val extra = labels.size - 3
        "Apps (${labels.size}): $shown" + if (extra > 0) " +$extra more" else ""
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Keypad,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = lock.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${lock.preset.title} · ${lock.charset.length} symbols · ${lock.length}-symbol code",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = modeLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = appSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Edit")
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
