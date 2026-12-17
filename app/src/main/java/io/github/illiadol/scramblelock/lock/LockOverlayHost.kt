package io.github.illiadol.scramblelock.lock

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.key
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.illiadol.scramblelock.R
import io.github.illiadol.scramblelock.data.LockProfile
import io.github.illiadol.scramblelock.data.SettingsStore
import io.github.illiadol.scramblelock.data.ThemeMode
import io.github.illiadol.scramblelock.ui.screens.LockScreen
import io.github.illiadol.scramblelock.ui.theme.ScrambleLockTheme

enum class OverlayMode { APP, ADMIN_TAMPER }

data class OverlayRequest(
    val targetPackage: String,
    val lock: LockProfile,
    val mode: OverlayMode,
    val note: String? = null,
)

/**
 * Shows the lock screen in an accessibility overlay window (TYPE_ACCESSIBILITY_OVERLAY).
 * It needs no "Display over other apps" permission, sits above other app overlays, uses an
 * opaque format and blocks screenshots with FLAG_SECURE. Compose runs on a small manual
 * LifecycleOwner / SavedStateRegistryOwner / ViewModelStoreOwner.
 */
class LockOverlayHost(
    private val service: AccessibilityService,
    private val onVerify: (lockId: String, code: CharArray) -> Boolean,
    private val onUnlocked: (OverlayRequest) -> Unit,
    private val onExitHome: () -> Unit,
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var composeView: ComposeView? = null
    private var owner: OverlayOwner? = null
    private var current: OverlayRequest? = null

    val isShowing: Boolean get() = composeView != null

    /** Package this overlay is currently locking, or null when no overlay is shown. */
    val targetPackage: String? get() = current?.targetPackage

    fun show(request: OverlayRequest): Boolean {
        val existing = current
        if (composeView != null && existing != null) {
            if (existing.targetPackage == request.targetPackage &&
                existing.lock.id == request.lock.id &&
                existing.mode == request.mode
            ) {
                return true
            }
            hide()
        }
        val wm = windowManager ?: return false
        val newOwner = OverlayOwner()
        val themedContext = ContextThemeWrapper(service, R.style.Theme_ScrambleLock)
        val view = ComposeView(themedContext)
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.filterTouchesWhenObscured = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("NewApi")
            view.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        }
        view.setViewTreeLifecycleOwner(newOwner)
        view.setViewTreeSavedStateRegistryOwner(newOwner)
        view.setViewTreeViewModelStoreOwner(newOwner)

        val darkTheme = isDarkTheme()
        view.setContent {
            ScrambleLockTheme(darkTheme = darkTheme) {
                key(request.lock.id, request.targetPackage, request.mode) {
                    LockScreen(
                        lock = request.lock,
                        onVerify = { code -> onVerify(request.lock.id, code) },
                        onUnlocked = { onUnlocked(request) },
                        title = if (request.mode == OverlayMode.ADMIN_TAMPER) "Owner code" else "Permuta",
                        subtitle = if (request.mode == OverlayMode.ADMIN_TAMPER) {
                            "Enter your ${request.lock.length}-symbol Permuta code"
                        } else {
                            "Enter your ${request.lock.length}-symbol code for ${request.lock.name}"
                        },
                        note = request.note,
                        onCancel = onExitHome,
                        onWrong = if (request.mode == OverlayMode.ADMIN_TAMPER) onExitHome else null,
                    )
                }
            }
        }
        view.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                onExitHome()
                true
            } else {
                false
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_SECURE or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            title = "Permuta lock screen"
        }

        return try {
            newOwner.attachAndResume()
            wm.addView(view, params)
            view.requestFocus()
            composeView = view
            owner = newOwner
            current = request
            true
        } catch (_: Exception) {
            runCatching { wm.removeViewImmediate(view) }
            runCatching { newOwner.destroy() }
            composeView = null
            owner = null
            current = null
            false
        }
    }

    fun hide() {
        val view = composeView ?: return
        val oldOwner = owner
        composeView = null
        owner = null
        current = null
        runCatching { windowManager?.removeViewImmediate(view) }
        runCatching { oldOwner?.destroy() }
    }

    private fun isDarkTheme(): Boolean {
        val store = SettingsStore(service)
        val night = (service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return when (store.themeMode) {
            ThemeMode.SYSTEM -> night
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    }

    private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this)
        private val controller = SavedStateRegistryController.create(this)
        private val store = ViewModelStore()

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry
        override val viewModelStore: ViewModelStore get() = store

        fun attachAndResume() {
            controller.performAttach()
            controller.performRestore(null)
            registry.currentState = Lifecycle.State.CREATED
            registry.currentState = Lifecycle.State.STARTED
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            if (registry.currentState != Lifecycle.State.DESTROYED) {
                registry.currentState = Lifecycle.State.DESTROYED
            }
            store.clear()
        }
    }
}
