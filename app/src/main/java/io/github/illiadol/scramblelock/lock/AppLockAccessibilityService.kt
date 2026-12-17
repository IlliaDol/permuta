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
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import io.github.illiadol.scramblelock.R
import io.github.illiadol.scramblelock.data.LockStore
import io.github.illiadol.scramblelock.data.TamperGuardPackages
import io.github.illiadol.scramblelock.data.VaultStatus
import io.github.illiadol.scramblelock.notifications.Notifications
import io.github.illiadol.scramblelock.security.AuthSession

/**
 * Watches which app comes to the foreground and shows the lock screen for protected apps.
 *
 * The lock screen is an accessibility overlay window. This service also:
 * - ties each overlay to the app that opened it and unlocks only when that app is still in front,
 * - guards Settings, installers, stores and OEM security screens when they show Permuta's label,
 *   also on throttled window content changes while a guarded package is in front,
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
    private var foregroundPackage: String? = null
    private var lastTamperContentCheckAt = 0L
    private var lastFailClosedAt = 0L
    private val tamperToken = Any()
    private val homeToken = Any()
    private var relockRetriesLeft = 0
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
                    foregroundPackage = null
                    lastTamperContentCheckAt = 0L
                    hideOverlay()
                    handler.removeCallbacks(relockCheck)
                    handler.removeCallbacksAndMessages(tamperToken)
                    handler.removeCallbacksAndMessages(homeToken)
                    relockRetriesLeft = 0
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
        val pkg = foregroundAppPackage()
        if (pkg != null) handleForegroundPackage(pkg)
        scheduleRelockCheck()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleForegroundPackage(pkg)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> handleWindowContentChanged(pkg)
        }
    }

    private fun handleForegroundPackage(pkg: String) {
        if (isTransient(pkg)) return
        val activeOverlay = overlay?.takeIf { it.isShowing }
        if (activeOverlay != null) {
            val target = activeOverlay.targetPackage ?: return
            if (pkg == target) return
            // Foreign window events do not prove that the locked app left the front.
            // Assistants, edge panels, permission dialogs and split-screen changes can emit
            // events while the target is still the top app. Check the real front app first.
            val actual = foregroundAppPackage()?.takeUnless { isTransient(it) }
            when (val action = decideOverlayEvent(target, pkg, packageName, actual)) {
                OverlayAction.Keep -> return
                is OverlayAction.DropAndEvaluate -> {
                    cancelOverlay()
                    handleForegroundPackage(action.packageName)
                    return
                }
            }
        } else if (pkg == packageName) {
            val actual = foregroundAppPackage()
            if (actual != null && actual != packageName) {
                // A late event from our own overlay window. Evaluate the real app in front.
                handleForegroundPackage(actual)
                return
            }
            foregroundPackage = packageName
            LockState.onForegroundChanged(packageName)
            return
        }

        foregroundPackage = pkg
        LockState.onForegroundChanged(pkg)

        val vault = lockStore.vaultStatus()
        if (vault != VaultStatus.OK) {
            // No unlock or tamper session can survive while the vault cannot be read.
            LockState.lockAll()
            if (pkg in lockStore.protectedPackages()) {
                // Fail closed: protected apps go home while the vault cannot be read.
                failClosed(unreadable = vault == VaultStatus.UNREADABLE)
                return
            }
            if (pkg in TamperGuardPackages.all) {
                if (vault == VaultStatus.UNREADABLE) {
                    // Let Settings and installers open, but still block pages that show
                    // Permuta's label. The owner can use Hold to erase Permuta data.
                    scheduleTamperCheck(pkg, 0)
                } else {
                    failClosed(unreadable = false)
                }
            }
            return
        }

        if (pkg in TamperGuardPackages.all) {
            scheduleTamperCheck(pkg, 0)
            return
        }

        if (!isLockingActive()) return
        if (pkg == LockState.unlockedPackage) return
        val lock = lockStore.lockForPackage(pkg) ?: return
        showLockScreen(pkg, lock.id, OverlayMode.APP, null)
    }

    /** Throttled content-change checks keep the tamper guard alive while a guarded app is in front. */
    private fun handleWindowContentChanged(pkg: String) {
        if (pkg !in TamperGuardPackages.all) return
        if (pkg != foregroundPackage) return
        if (overlay?.isShowing == true) return
        if (LockState.tamperUnlockedPackage == pkg) return
        val now = SystemClock.uptimeMillis()
        if (now - lastTamperContentCheckAt < TAMPER_CONTENT_CHECK_MS) return
        lastTamperContentCheckAt = now
        checkTamperWindow(pkg, 0)
    }

    /**
     * Settings, installers, stores and OEM security screens: lock only when the window shows
     * Permuta's own label (App info, force stop, uninstall, Accessibility page, uninstall dialog).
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
        val vault = lockStore.vaultStatus()
        val admin = if (vault == VaultStatus.OK) lockStore.adminLock() else null
        if (vault == VaultStatus.OK && admin == null) return
        val root = rootInActiveWindow
        if (root == null) {
            if (attempt < MAX_TAMPER_RETRIES) scheduleTamperCheck(pkg, attempt + 1)
            return
        }
        val rootPackage = root.packageName?.toString()
        if (rootPackage != null &&
            rootPackage != pkg &&
            rootPackage !in TamperGuardPackages.all &&
            rootPackage != packageName
        ) {
            return
        }
        if (windowMentionsSelfFrom(root)) {
            if (LockState.tamperUnlockedPackage == pkg) return
            if (vault != VaultStatus.OK || admin == null) {
                // No admin code can be checked while the vault is not readable. Send home.
                failClosed(unreadable = vault == VaultStatus.UNREADABLE)
                return
            }
            showLockScreen(pkg, admin.id, OverlayMode.ADMIN_TAMPER, TAMPER_NOTE)
            return
        }
        // The window exists but Permuta's label is not rendered yet. Keep checking during the
        // first second so a slow-loading App info or Accessibility page cannot slip through.
        if (attempt < MAX_TAMPER_LABEL_RETRIES) scheduleTamperCheck(pkg, attempt + 1)
    }

    private fun windowMentionsSelfFrom(root: AccessibilityNodeInfo): Boolean {
        for (label in selfLabels) {
            val found = runCatching { root.findAccessibilityNodeInfosByText(label) }.getOrNull()
            if (!found.isNullOrEmpty()) return true
        }
        return false
    }

    /**
     * After screen on or user present, lock the real foreground app again. Slow ROMs can report
     * a null or transient window for a moment after unlock, so retry for up to 3 seconds.
     */
    private fun relockIfProtectedForeground() {
        if (isKeyguardLocked()) {
            retryRelockCheck()
            return
        }
        val pkg = foregroundAppPackage()
        if (pkg == null || isTransient(pkg)) {
            if (relockRetriesLeft > 0) {
                retryRelockCheck()
            } else {
                // The screen is unlocked but the front app cannot be read: fail closed.
                failClosed()
            }
            return
        }
        if (pkg == packageName) return
        LockState.lockAll()
        handleForegroundPackage(pkg)
    }

    private fun retryRelockCheck() {
        if (relockRetriesLeft <= 0) return
        relockRetriesLeft -= 1
        handler.removeCallbacks(relockCheck)
        handler.postDelayed(relockCheck, RELOCK_RETRY_MS)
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
        verifyOverlayTarget(request, 0)
    }

    /**
     * Confirms the app that is really in front after the overlay is hidden. Unlocks only if it
     * is still the overlay's target. When the window state is not updated yet (null or our own
     * package), retries briefly before it fails closed.
     */
    private fun verifyOverlayTarget(request: OverlayRequest, attempt: Int) {
        val front = foregroundAppPackage()
        if (front == request.targetPackage) {
            foregroundPackage = request.targetPackage
            when (request.mode) {
                OverlayMode.APP -> LockState.unlockedPackage = request.targetPackage
                OverlayMode.ADMIN_TAMPER -> LockState.tamperUnlockedPackage = request.targetPackage
            }
            return
        }
        if ((front == null || front == packageName) && attempt < MAX_UNLOCK_FRONT_RETRIES) {
            handler.postDelayed(
                { verifyOverlayTarget(request, attempt + 1) },
                UNLOCK_FRONT_RETRY_MS,
            )
            return
        }
        // Another app is in front (or it cannot be read). Do not unlock it.
        LockState.lockAll()
        if (front != null && front != packageName) {
            handleForegroundPackage(front)
        } else {
            // Fail closed: put the lock back so nothing behind the overlay is usable.
            val lock = lockStore.lock(request.lock.id) ?: return
            foregroundPackage = request.targetPackage
            LockState.onForegroundChanged(request.targetPackage)
            showLockScreen(request.targetPackage, lock.id, request.mode, request.note)
        }
    }

    private fun cancelOverlay() {
        LockState.lockScreenVisible = false
        hideOverlay()
        handler.removeCallbacksAndMessages(tamperToken)
    }

    private fun exitToHomeFromLock() {
        val target = overlay?.targetPackage ?: foregroundPackage
        LockState.lockAll()
        LockState.lockScreenVisible = false
        foregroundPackage = null
        goHomeThenHideOverlay(target)
    }

    private fun failClosed(unreadable: Boolean = false, degraded: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val target = overlay?.targetPackage ?: foregroundPackage
        LockState.lockAll()
        LockState.lockScreenVisible = false
        foregroundPackage = null
        if (unreadable || degraded) {
            if (now - lastFailClosedAt > FAIL_CLOSED_THROTTLE_MS) {
                lastFailClosedAt = now
                when {
                    unreadable -> Notifications.vaultUnreadable(this)
                    degraded -> Notifications.overlayFailed(this)
                }
            }
        }
        goHomeThenHideOverlay(target)
    }

    private fun hideOverlay() {
        overlay?.hide()
    }

    /**
     * Sends the phone home with GLOBAL_ACTION_HOME first. ROMs with background-activity-start
     * limits can silently block a HOME intent, so the overlay is hidden only after the real
     * front app changes. If HOME does not work, a shown lock overlay stays in place (fail closed).
     */
    private fun goHomeThenHideOverlay(targetPackage: String?, attempt: Int = 0) {
        if (attempt == 0 || attempt % HOME_ACTION_RETRY_EVERY == 0) {
            val performed = runCatching {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }.getOrDefault(false)
            if (!performed) startHomeActivity()
        }
        handler.removeCallbacksAndMessages(homeToken)
        handler.postAtTime(
            Runnable {
                val front = foregroundAppPackage()
                if (front != null && front != targetPackage) {
                    hideOverlay()
                    foregroundPackage = front
                    LockState.onForegroundChanged(front)
                    handleForegroundPackage(front)
                    return@Runnable
                }
                if (attempt < MAX_HOME_RETRIES) {
                    goHomeThenHideOverlay(targetPackage, attempt + 1)
                }
            },
            homeToken,
            SystemClock.uptimeMillis() + HOME_CHECK_DELAY_MS,
        )
    }

    private fun startHomeActivity() {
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
        relockRetriesLeft = MAX_RELOCK_RETRIES
        relockCheck.run()
    }

    /** Topmost application (non-overlay) window package, including Permuta itself. */
    private fun foregroundAppPackage(): String? {
        val fromWindows = runCatching {
            windows.orEmpty().asSequence()
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNull { window -> runCatching { window.root?.packageName?.toString() }.getOrNull() }
                .firstOrNull { it.isNotBlank() }
        }.getOrNull()
        return fromWindows ?: currentRootPackage()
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
        foregroundPackage = null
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
        foregroundPackage = null
        if (receiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            receiverRegistered = false
        }
        super.onDestroy()
    }

    private companion object {
        const val RELOCK_RETRY_MS = 250L
        const val MAX_RELOCK_RETRIES = 12
        const val HOME_CHECK_DELAY_MS = 100L
        const val MAX_HOME_RETRIES = 20
        const val HOME_ACTION_RETRY_EVERY = 4
        const val UNLOCK_FRONT_RETRY_MS = 40L
        const val MAX_UNLOCK_FRONT_RETRIES = 4
        const val TAMPER_RETRY_MS = 250L
        const val TAMPER_CONTENT_CHECK_MS = 400L
        const val MAX_TAMPER_RETRIES = 8
        const val MAX_TAMPER_LABEL_RETRIES = 4
        const val IME_CACHE_MS = 5_000L
        const val FAIL_CLOSED_THROTTLE_MS = 1_500L
        const val TAMPER_NOTE = "Enter your Permuta code to change Permuta settings"
    }
}
