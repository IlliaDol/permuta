package io.github.illiadol.scramblelock.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.illiadol.scramblelock.data.ThemeMode
import io.github.illiadol.scramblelock.lock.LockState
import io.github.illiadol.scramblelock.lock.PermissionStatus
import io.github.illiadol.scramblelock.ui.theme.AppIcons
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(
    resumeTick: Int,
    lockCount: Int,
    lockedCount: Int,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onGoToLocks: () -> Unit,
    onGoToApps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accessibilityOn = remember(resumeTick) { PermissionStatus.isAccessibilityEnabled(context) }
    val batteryOff = remember(resumeTick) { PermissionStatus.isIgnoringBatteryOptimizations(context) }
    val restrictedSettingsLikely = remember(resumeTick) { PermissionStatus.isRestrictedSettingsLikely(context) }
    var serviceConnected by remember(resumeTick, accessibilityOn) {
        mutableStateOf(LockState.accessibilityServiceConnected)
    }
    var serviceCheckDone by remember(resumeTick, accessibilityOn) {
        mutableStateOf(!accessibilityOn || LockState.accessibilityServiceConnected)
    }
    LaunchedEffect(resumeTick, accessibilityOn) {
        if (accessibilityOn && !LockState.accessibilityServiceConnected) {
            var waited = 0
            while (waited < 4 && !LockState.accessibilityServiceConnected) {
                delay(500)
                waited += 1
            }
        }
        serviceConnected = LockState.accessibilityServiceConnected
        serviceCheckDone = true
    }
    val showServiceProblem = accessibilityOn && serviceCheckDone && !serviceConnected && lockCount > 0 && lockedCount > 0
    val ready = lockCount > 0 && accessibilityOn && lockedCount > 0 && !showServiceProblem

    fun openAccessibilitySettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    }

    fun requestBatteryExemption() {
        val uri = Uri.parse("package:${context.packageName}")
        runCatching {
            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri))
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    val heroSubtitle = when {
        ready && batteryOff -> "Permuta is ready. Open a locked app to test it."
        ready -> "Permuta is ready. The recommended item below makes it more reliable."
        lockCount == 0 -> "Create a lock first, then choose apps to lock and turn on Accessibility."
        !accessibilityOn -> "Turn on the Accessibility service below so Permuta can see which app opens."
        lockedCount == 0 -> "Choose at least one app to lock."
        showServiceProblem -> "Accessibility is on in Settings, but the lock service is not connected. Check the hint in the Accessibility card below."
        else -> "Permuta works now. Add the recommended item below for better reliability."
    }
    val accessibilityHint = when {
        !accessibilityOn && restrictedSettingsLikely ->
            "On Android 13 and newer, a sideloaded app may have this setting greyed out. If it is greyed out: long-press the Permuta icon, tap App info, open the three-dot menu, tap Allow restricted settings, then come back and try again."
        showServiceProblem ->
            "Accessibility is on in Settings, but the Permuta service is not connected. Turn the Permuta app lock service off and on again, or restart the phone. If it still fails, turn off battery optimization and allow autostart."
        else -> null
    }
    val ctaLabel: String?
    val ctaAction: (() -> Unit)?
    if (lockCount == 0) {
        ctaLabel = "Create a lock"
        ctaAction = onGoToLocks
    } else if (lockedCount == 0) {
        ctaLabel = "Choose apps"
        ctaAction = onGoToApps
    } else {
        ctaLabel = null
        ctaAction = null
    }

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
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (ready) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (ready) Color.Transparent else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(
                                    if (ready) {
                                        Color.White.copy(alpha = 0.35f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (ready) AppIcons.Shield else AppIcons.Lock,
                                contentDescription = null,
                                tint = if (ready) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (ready) "Protection is on" else "Finish setup",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (ready) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = heroSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ready) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    if (!ready && ctaLabel != null && ctaAction != null) {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = ctaAction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(ctaLabel)
                        }
                    }
                }
            }

            SetupGuideCard(
                initiallyExpanded = !accessibilityOn,
                modifier = Modifier.fillMaxWidth(),
            )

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
                    Text(
                        text = "Permissions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Android needs these settings for an app lock to work reliably. Open a setting, change it, then come back here. The status updates by itself.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))

                    PermissionItem(
                        title = "Accessibility service",
                        badge = "Required",
                        description = "Lets Permuta see which app comes to the front. It does not read or save what is on your screen.",
                        granted = accessibilityOn,
                        grantedLabel = "Service is on",
                        actionLabel = "Open Accessibility settings",
                        onAction = { openAccessibilitySettings() },
                        hint = accessibilityHint,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 14.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    PermissionItem(
                        title = "Battery optimization",
                        badge = "Recommended",
                        description = "Stops the phone from putting the lock service to sleep. Some phones close background services to save battery.",
                        granted = batteryOff,
                        grantedLabel = "Optimization is off for Permuta",
                        actionLabel = "Turn off optimization",
                        onAction = { requestBatteryExemption() },
                    )
                }
            }

            if (lockCount > 0) {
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
                        Text(
                            text = "Quick action",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "End the current unlock and make every locked app ask for the code the next time it opens.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                LockState.lockAll()
                                Toast.makeText(context, "All locked apps will ask for the code next time.", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(AppIcons.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Lock all apps now")
                        }
                    }
                }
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
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Theme for the app and the lock screen",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = { Text(mode.title) },
                                leadingIcon = if (themeMode == mode) {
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
                }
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
                    Text(
                        text = "How it works",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    InfoLine("AccessibilityService sees which app comes to the front. Only the app name is used, and nothing leaves your phone.")
                    InfoLine("The Permuta app is locked with a 6-digit owner code. You enter it to open the app or change locks. The session lasts 60 seconds without activity, extends when you touch the app, and clears when you leave the app or turn off the screen.")
                    InfoLine("The lock screen uses an Accessibility overlay window, so Permuta does not need Display over other apps. Settings, installer, store and OEM security screens are guarded when they show Permuta's own app label.")
                    InfoLine("Each lock has its own code, symbols and keypad. One lock can protect one app or several apps.")
                    InfoLine("Unlocking an app unlocks that app only. Other apps in the same lock still ask for the code.")
                    InfoLine("Shuffle every key reshuffles after every tap to resist video and thumb-tracking attacks. Shuffle per attempt reshuffles on open and after each wrong code. Manual mode keeps a fixed layout.")
                    InfoLine("After 5 wrong codes the keypad locks for 30 seconds. More wrong codes make the delay longer, up to 6 hours. The counter is saved and stays after a restart.")
                    InfoLine("Codes are saved only as salted PBKDF2-HMAC-SHA256 hashes (600,000 rounds for new locks). The vault is encrypted with an AES-256-GCM Android Keystore key. No network permission, no analytics and no ads.")
                    InfoLine("A 16-character recovery code is shown once at setup. Only its hash is stored. Use it to reset a forgotten owner code.")
                    InfoLine("Unlocking lasts only while that app stays in front. Locking the screen or leaving the app locks it again.")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Permuta 1.5.6 · Open source under the MIT License",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PermissionItem(
    title: String,
    badge: String,
    description: String,
    granted: Boolean,
    grantedLabel: String,
    actionLabel: String,
    onAction: () -> Unit,
    hint: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(
                    if (granted) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (granted) AppIcons.Check else AppIcons.Warning,
                contentDescription = null,
                tint = if (granted) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (badge == "Required") {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (granted) grantedLabel else "Not set up",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!granted) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(actionLabel)
                }
            }
            if (hint != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Text(
                        text = hint,
                        modifier = Modifier.padding(10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoLine(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

private val ThemeMode.title: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "System"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }
