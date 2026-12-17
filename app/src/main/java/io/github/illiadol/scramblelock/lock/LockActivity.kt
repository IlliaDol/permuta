package io.github.illiadol.scramblelock.lock

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.illiadol.scramblelock.data.LockStore
import io.github.illiadol.scramblelock.data.SettingsStore
import io.github.illiadol.scramblelock.data.ThemeMode
import io.github.illiadol.scramblelock.ui.screens.LockScreen
import io.github.illiadol.scramblelock.ui.theme.ScrambleLockTheme

/**
 * Full-screen lock shown over a protected app. It lives in its own task, excluded from recents,
 * and blocks screenshots with FLAG_SECURE. The lock screen follows the chosen app theme.
 */
class LockActivity : ComponentActivity() {
    private val targetPackage = mutableStateOf("")
    private val lockId = mutableStateOf("")
    private lateinit var lockStore: LockStore
    private lateinit var settingsStore: SettingsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockStore = LockStore.get(applicationContext)
        settingsStore = SettingsStore(applicationContext)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { window.setHideOverlayWindows(true) }
        }
        window.decorView.filterTouchesWhenObscured = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("NewApi")
            window.decorView.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }

        enableEdgeToEdge()
        hideSystemBars()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    exitToHome()
                }
            },
        )

        handleIntent(intent)
        val initialLock = lockStore.lock(lockId.value)
        if (initialLock == null || targetPackage.value.isEmpty()) {
            finish()
            return
        }

        val darkTheme = when (settingsStore.themeMode) {
            ThemeMode.SYSTEM -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        window.setBackgroundDrawable(
            ColorDrawable(if (darkTheme) Color.rgb(11, 16, 32) else Color.rgb(247, 248, 252)),
        )

        setContent {
            val pkg = targetPackage.value
            val currentLockId = lockId.value
            val lock = lockStore.lock(currentLockId)
            if (lock == null) {
                LaunchedEffect(currentLockId) { finish() }
            } else {
                // A new target starts a fresh lock screen with empty input and a fresh shuffle.
                key(pkg, currentLockId) {
                    ScrambleLockTheme(darkTheme = darkTheme) {
                        LockScreen(
                            lock = lock,
                            onVerify = { candidate -> lockStore.verify(lock.id, candidate) },
                            onUnlocked = {
                                LockState.unlockedPackage = pkg
                                finish()
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        LockState.lockScreenVisible = true
        hideSystemBars()
    }

    override fun onPause() {
        LockState.lockScreenVisible = false
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        LockState.lockScreenVisible = false
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        val pkg = intent?.getStringExtra(EXTRA_TARGET_PACKAGE)?.takeIf { it.isNotBlank() } ?: return
        val id = intent.getStringExtra(EXTRA_LOCK_ID)?.takeIf { it.isNotBlank() } ?: return
        targetPackage.value = pkg
        lockId.value = id
    }

    private fun exitToHome() {
        LockState.lockAll()
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "io.github.illiadol.scramblelock.extra.TARGET_PACKAGE"
        const val EXTRA_LOCK_ID = "io.github.illiadol.scramblelock.extra.LOCK_ID"
    }
}
