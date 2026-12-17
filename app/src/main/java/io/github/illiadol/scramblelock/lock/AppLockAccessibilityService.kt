package io.github.illiadol.scramblelock.lock

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import io.github.illiadol.scramblelock.R
import io.github.illiadol.scramblelock.data.LockStore
import io.github.illiadol.scramblelock.data.VaultStatus
import io.github.illiadol.scramblelock.notifications.Notifications
import io.github.illiadol.scramblelock.security.AuthSession

/**
 * Watches which app comes to the foreground and shows the lock screen for protected apps.
 *
 * The lock screen is an accessibility overlay window. This service also:
 * - guards Settings, installers and the app store when they show Permuta's own app label,
 * - sends protected apps HOME and reports a problem when the vault is unreadable or the overlay
 *   cannot be shown (fail closed),
 * - posts a high-priority alert when the service is turned off.
 */
class AppLockAccessibilityService : AccessibilityService() {
    private val lockStore by lazy { LockStore.get(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false
    private var imeCache: Pair<Long, Set<String>>? = null
    private var overlay: LockOverlayHost? = null
    private var lastFailClosedAt = 0L
    private val tamperToken = Any()
    private val selfLabels by lazy {
        listOf(getString(R.string.app_name), getString(R.string.accessibility_service_label))
            .filter { it.isNotBlank() }
            .distinct()
    }

    private val relockCheck = Runnable { relockIfProtectedForeground() }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    LockState.lockAll()
                    LockState.lockScreenVisible = false
                    AuthSession.clear()
                    hideOverlay()
                    handler.removeCallbacks(relockCheck)
                    handler.removeCallbacksAndMessages(tamperToken)
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> scheduleRelockCheck()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        LockState.accessibilityServiceConnected = true
        LockState.lockAll()
        LockoutTracker.init(this)
        Notifications.ensureChannels(this)
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        // Immediately lock the app that is in front when the service connects.
        val pkg = currentRootPackage()
        if (pkg != null) handleForegroundPackage(pkg)
        scheduleRelockCheck()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        handleForegroundPackage(pkg)
    }

    private fun handleForegroundPackage(pkg: String) {
        if (pkg == packageName) return
        if (isTransient(pkg)) return
        if (overlay?.isShowing == true) return

        LockState.onForegroundChanged(pkg)

        val vault = lockStore.vaultStatus()
        if (vault != VaultStatus.OK) {
            // Fail closed: block apps protected by the mirror list, and block settings/installer
            // screens because the owner code cannot be checked without the vault.
            if (pkg in lockStore.protectedPackages() || pkg in TAMPER_PACKAGES) {
                failClosed(unreadable = vault == VaultStatus.UNREADABLE)
                return
            }
            return
        }

        if (pkg in TAMPER_PACKAGES) {
            scheduleTamperCheck(pkg, 0)
            return
        }

        if (!isLockingActive()) return
        if (pkg == LockState.unlockedPackage) return
        val lock = lockStore.lockForPackage(pkg) ?: return
        showLockScreen(pkg, lock.id, OverlayMode.APP, null)
    }

    /**
     * Settings, installer, permission controller and Play Store: lock only when the window
     * shows Permuta's own label (App info, Accessibility page, overlay page, uninstall dialog).
     */
    private fun scheduleTamperCheck(pkg: String, attempt: Int) {
        handler.removeCallbacksAndMessages(tamperToken)
        val delay = if (attempt == 0) 0L else TAMPER_RETRY_MS
        handler.postAtTime(
            Runnable { checkTamperWindow(pkg, attempt) },
            tamperToken,
            SystemClock.uptimeMillis() + delay,
        )
    }

    private fun checkTamperWindow(pkg: String, attempt: Int) {
        if (overlay?.isShowing == true) return
        if (LockState.tamperUnlockedPackage == pkg) return
        if (pkg == packageName || isTransient(pkg)) return
        val admin = lockStore.adminLock() ?: return
        val root = rootInActiveWindow
        if (root == null) {
            if (attempt < MAX_TAMPER_RETRIES) scheduleTamperCheck(pkg, attempt + 1)
            return
        }
        val rootPackage = root.packageName?.toString()
        if (rootPackage != null && rootPackage != pkg && rootPackage !in TAMPER_PACKAGES && rootPackage != packageName) {
            return
        }
        if (!windowMentionsSelfFrom(root)) return
        if (LockState.tamperUnlockedPackage == pkg) return
        showLockScreen(pkg, admin.id, OverlayMode.ADMIN_TAMPER, TAMPER_NOTE)
    }

    private fun windowMentionsSelfFrom(root: AccessibilityNodeInfo): Boolean {
        for (label in selfLabels) {
            val found = runCatching { root.findAccessibilityNodeInfosByText(label) }.getOrNull()
            if (!found.isNullOrEmpty()) return true
        }
        return false
    }

    private fun relockIfProtectedForeground() {
        if (overlay?.isShowing == true) return
        if (isKeyguardLocked()) return
        val pkg = currentRootPackage() ?: return
        if (pkg == packageName || isTransient(pkg)) return

        if (lockStore.vaultStatus() != VaultStatus.OK) {
            if (pkg in lockStore.protectedPackages() || pkg in TAMPER_PACKAGES) {
                failClosed(unreadable = lockStore.isUnreadable())
            }
            return
        }
        if (pkg in TAMPER_PACKAGES) {
            scheduleTamperCheck(pkg, 0)
            return
        }
        if (!isLockingActive()) return
        val lock = lockStore.lockForPackage(pkg) ?: return
        LockState.lockAll()
        showLockScreen(pkg, lock.id, OverlayMode.APP, null)
    }

    private fun showLockScreen(targetPackage: String, lockId: String, mode: OverlayMode, note: String?) {
        if (overlay?.isShowing == true) return
        val lock = lockStore.lock(lockId) ?: return
        if (mode == OverlayMode.ADMIN_TAMPER && lockStore.adminLock() == null) return

        val host = overlay ?: LockOverlayHost(
            service = this,
            onVerify = { id, code -> lockStore.verify(id, code) },
            onUnlocked = { request -> handleOverlayUnlocked(request) },
            onExitHome = { exitToHomeFromLock() },
        ).also { overlay = it }

        val shown = host.show(OverlayRequest(targetPackage, lock, mode, note))
        if (!shown) {
            // Fail closed: never leave the protected app usable without its lock.
            LockState.lockScreenVisible = false
            failClosed(degraded = true)
            return
        }
        LockState.lockScreenVisible = true
    }

    private fun handleOverlayUnlocked(request: OverlayRequest) {
        LockState.lockScreenVisible = false
        overlay?.hide()
        when (request.mode) {
            OverlayMode.APP -> LockState.unlockedPackage = request.targetPackage
            OverlayMode.ADMIN_TAMPER -> LockState.tamperUnlockedPackage = request.targetPackage
        }
    }

    private fun exitToHomeFromLock() {
        LockState.lockAll()
        LockState.lockScreenVisible = false
        hideOverlay()
        goHome()
    }

    private fun failClosed(unreadable: Boolean = false, degraded: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        LockState.lockAll()
        LockState.lockScreenVisible = false
        hideOverlay()
        if (unreadable || degraded) {
            if (now - lastFailClosedAt > FAIL_CLOSED_THROTTLE_MS) {
                lastFailClosedAt = now
                when {
                    unreadable -> Notifications.vaultUnreadable(this)
                    degraded -> Notifications.overlayFailed(this)
                }
            }
        }
        goHome()
    }

    private fun hideOverlay() {
        overlay?.hide()
    }

    private fun goHome() {
        runCatching {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun scheduleRelockCheck() {
        handler.removeCallbacks(relockCheck)
        handler.postDelayed(relockCheck, RELOCK_CHECK_DELAY_MS)
    }

    private fun currentRootPackage(): String? =
        runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun isKeyguardLocked(): Boolean =
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    private fun isLockingActive(): Boolean =
        lockStore.locks().isNotEmpty() && lockStore.assignments().isNotEmpty()

    private fun isTransient(pkg: String): Boolean =
        pkg == "com.android.systemui" || pkg in imePackages()

    private fun imePackages(): Set<String> {
        val now = SystemClock.elapsedRealtime()
        val cached = imeCache
        if (cached != null && now - cached.first < IME_CACHE_MS) return cached.second
        val imm = getSystemService(InputMethodManager::class.java)
        val packages = imm?.enabledInputMethodList.orEmpty().mapNotNull { it.packageName }.toSet()
        imeCache = now to packages
        return packages
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        LockState.accessibilityServiceConnected = false
        LockState.lockAll()
        LockState.lockScreenVisible = false
        hideOverlay()
        handler.removeCallbacksAndMessages(null)
        AuthSession.clear()
        Notifications.serviceOff(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        hideOverlay()
        LockState.accessibilityServiceConnected = false
        LockState.lockAll()
        LockState.lockScreenVisible = false
        if (receiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            receiverRegistered = false
        }
        super.onDestroy()
    }

    private companion object {
        const val RELOCK_CHECK_DELAY_MS = 500L
        const val TAMPER_RETRY_MS = 500L
        const val MAX_TAMPER_RETRIES = 6
        const val IME_CACHE_MS = 5_000L
        const val FAIL_CLOSED_THROTTLE_MS = 1_500L
        const val TAMPER_NOTE = "Enter your Permuta code to change Permuta settings"

        val TAMPER_PACKAGES = setOf(
            "com.android.settings",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.google.android.permissioncontroller",
            "com.android.vending",
        )
    }
}
