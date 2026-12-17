package io.github.illiadol.scramblelock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.illiadol.scramblelock.data.LockStore
import io.github.illiadol.scramblelock.data.SettingsStore
import io.github.illiadol.scramblelock.data.ThemeMode
import io.github.illiadol.scramblelock.lock.PermissionStatus
import io.github.illiadol.scramblelock.ui.screens.AppsScreen
import io.github.illiadol.scramblelock.ui.screens.LocksScreen
import io.github.illiadol.scramblelock.ui.screens.SetupScreen
import io.github.illiadol.scramblelock.ui.theme.AppIcons
import io.github.illiadol.scramblelock.ui.theme.ScrambleLockTheme

private enum class MainTab(val label: String) {
    APPS("Apps"),
    LOCKS("Locks"),
    SETUP("Setup"),
}

@Composable
fun ScrambleLockRoot() {
    val context = LocalContext.current
    val lockStore = remember { LockStore.get(context) }
    val settingsStore = remember { SettingsStore(context) }

    var dataRevision by remember { mutableIntStateOf(0) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var themeMode by remember { mutableStateOf(settingsStore.themeMode) }

    val locks = remember(dataRevision) { lockStore.locks() }
    val assignments = remember(dataRevision) { lockStore.assignments() }
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val initialTab = remember {
        when {
            lockStore.locks().isEmpty() -> MainTab.LOCKS
            !PermissionStatus.isAccessibilityEnabled(context) -> MainTab.SETUP
            else -> MainTab.APPS
        }
    }
    var tab by remember { mutableStateOf(initialTab) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            // Refresh permission cards and app state after returning from system settings.
            if (event == Lifecycle.Event.ON_RESUME) resumeTick += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ScrambleLockTheme(darkTheme = darkTheme) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    MainTab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = {
                                Icon(
                                    imageVector = when (item) {
                                        MainTab.APPS -> AppIcons.Apps
                                        MainTab.LOCKS -> AppIcons.Keypad
                                        MainTab.SETUP -> AppIcons.Shield
                                    },
                                    contentDescription = null,
                                )
                            },
                            label = { Text(item.label) },
                            alwaysShowLabel = true,
                        )
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                AppHeader(lockCount = locks.size)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when (tab) {
                        MainTab.APPS -> AppsScreen(
                            locks = locks,
                            assignments = assignments,
                            onAssign = { packageName, lockId ->
                                val changed = lockStore.assign(packageName, lockId)
                                if (changed) dataRevision += 1
                                changed
                            },
                            onCreateLock = { tab = MainTab.LOCKS },
                        )

                        MainTab.LOCKS -> LocksScreen(
                            locks = locks,
                            assignments = assignments,
                            onLocksChanged = { dataRevision += 1 },
                        )

                        MainTab.SETUP -> SetupScreen(
                            resumeTick = resumeTick,
                            lockCount = locks.size,
                            lockedCount = assignments.size,
                            themeMode = themeMode,
                            onThemeModeChange = { mode ->
                                settingsStore.themeMode = mode
                                themeMode = mode
                            },
                            onGoToLocks = { tab = MainTab.LOCKS },
                            onGoToApps = { tab = MainTab.APPS },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppHeader(lockCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AppIcons.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "Permuta",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.weight(1f))
        if (lockCount > 0) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (lockCount == 1) "1 lock" else "$lockCount locks",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}
