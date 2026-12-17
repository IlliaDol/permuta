package io.github.illiadol.scramblelock.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.illiadol.scramblelock.data.CharsetPreset
import io.github.illiadol.scramblelock.data.KeypadMode
import io.github.illiadol.scramblelock.data.LockProfile
import io.github.illiadol.scramblelock.data.LockableApp
import io.github.illiadol.scramblelock.keypad.SymbolSets
import io.github.illiadol.scramblelock.ui.components.AppPickerList
import io.github.illiadol.scramblelock.ui.components.ManualLayoutEditor
import io.github.illiadol.scramblelock.ui.screens.LockScreen
import io.github.illiadol.scramblelock.ui.screens.SetupGuideCard
import io.github.illiadol.scramblelock.ui.theme.ScrambleLockTheme

/**
 * Previews used to render README screenshots with `android preview render`.
 */
@Preview(name = "Lock - digits", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
fun LockScreenDigitsPreview() {
    ScrambleLockTheme(darkTheme = true) {
        LockScreen(
            lock = previewLock(
                name = "Social",
                charset = SymbolSets.DIGITS,
                length = 6,
                preset = CharsetPreset.DIGITS,
                mode = KeypadMode.AUTO_EVERY_ATTEMPT,
            ),
            onVerify = { false },
            onUnlocked = {},
        )
    }
}

@Preview(name = "Lock - letters and digits", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
fun LockScreenLettersPreview() {
    ScrambleLockTheme(darkTheme = true) {
        LockScreen(
            lock = previewLock(
                name = "Work",
                charset = SymbolSets.LETTERS_DIGITS,
                length = 8,
                preset = CharsetPreset.LETTERS_DIGITS,
                mode = KeypadMode.AUTO_EVERY_ATTEMPT,
            ),
            onVerify = { false },
            onUnlocked = {},
        )
    }
}

@Preview(name = "Lock - manual layout, light theme", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
fun LockScreenManualLightPreview() {
    ScrambleLockTheme(darkTheme = false) {
        LockScreen(
            lock = previewLock(
                name = "Banking",
                charset = SymbolSets.DIGITS,
                length = 6,
                preset = CharsetPreset.DIGITS,
                mode = KeypadMode.MANUAL,
                layout = "4123056789",
            ),
            onVerify = { false },
            onUnlocked = {},
        )
    }
}

@Preview(name = "Manual layout editor", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
fun ManualLayoutEditorPreview() {
    ScrambleLockTheme(darkTheme = false) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            ManualLayoutEditor(
                charset = SymbolSets.DIGITS,
                layout = "4123056789",
                onLayoutChange = {},
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
            )
        }
    }
}

@Preview(name = "Lock editor - app search", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
fun AppPickerListPreview() {
    ScrambleLockTheme(darkTheme = false) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
            ) {
                Text(
                    text = "Apps using this lock (1)",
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
                Spacer(Modifier.height(8.dp))
                var query by remember { mutableStateOf("ma") }
                var assigned by remember { mutableStateOf(setOf("com.google.android.gm")) }
                AppPickerList(
                    apps = previewApps,
                    query = query,
                    onQueryChange = { query = it },
                    assignedPackages = assigned,
                    onCheckedChange = { packageName, checked ->
                        assigned = if (checked) assigned + packageName else assigned - packageName
                    },
                    otherLockNames = mapOf("com.google.android.apps.maps" to "Work"),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
        }
    }
}

@Preview(name = "Setup - how to set up", widthDp = 390, heightDp = 1040, showBackground = true)
@Composable
fun SetupGuidePreview() {
    ScrambleLockTheme(darkTheme = false) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            SetupGuideCard(
                initiallyExpanded = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

private val previewApps = listOf(
    LockableApp("com.google.android.gm", "Gmail", null, false),
    LockableApp("com.google.android.apps.maps", "Maps", null, false),
    LockableApp("com.example.banking", "Banking", null, false),
    LockableApp("com.example.photos", "Photos", null, false),
    LockableApp("com.android.settings", "Settings", null, true),
)

private fun previewLock(
    name: String,
    charset: String,
    length: Int,
    preset: CharsetPreset,
    mode: KeypadMode,
    layout: String = charset,
): LockProfile = LockProfile(
    id = "preview-$name",
    name = name,
    charset = charset,
    length = length,
    preset = preset,
    keypadMode = mode,
    layout = layout,
    salt = "preview",
    hash = "preview",
    iterations = 600_000,
    kdfVersion = 2,
)
