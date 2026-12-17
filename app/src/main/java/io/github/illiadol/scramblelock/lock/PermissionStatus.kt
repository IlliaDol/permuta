package io.github.illiadol.scramblelock.lock

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

object PermissionStatus {
    fun isAccessibilityEnabled(context: Context): Boolean {
        val serviceClass = AppLockAccessibilityService::class.java.name

        val manager = context.getSystemService(AccessibilityManager::class.java)
        val enabledList = manager?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).orEmpty()
        if (enabledList.any { info ->
                val serviceInfo = info.resolveInfo?.serviceInfo
                serviceInfo != null &&
                    serviceInfo.packageName == context.packageName &&
                    serviceInfo.name == serviceClass
            }
        ) {
            return true
        }

        // Fallback for the short time before AccessibilityManager refreshes its cache.
        val stored = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        return stored.split(':').any { entry ->
            val slash = entry.indexOf('/')
            if (slash <= 0) return@any false
            val pkg = entry.substring(0, slash).trim()
            val rawClass = entry.substring(slash + 1).trim()
            if (pkg != context.packageName) return@any false
            val fullClass = if (rawClass.startsWith(".")) pkg + rawClass else rawClass
            fullClass == serviceClass
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * True when this app was not installed by a known app store. On Android 13 and newer,
     * sideloaded apps can have Accessibility and Display over other apps greyed out until
     * the user allows restricted settings from the App info three-dot menu.
     */
    fun isRestrictedSettingsLikely(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isSideloaded(context)

    fun isSideloaded(context: Context): Boolean {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                context.packageManager.getInstallerPackageName(context.packageName)
            }.getOrNull()
        }
        if (installer.isNullOrBlank()) return true
        return installer !in KNOWN_STORE_INSTALLERS
    }

    private val KNOWN_STORE_INSTALLERS = setOf(
        "com.android.vending",
        "com.sec.android.app.samsungapps",
        "com.amazon.venezia",
        "com.huawei.appmarket",
        "com.xiaomi.market",
        "com.heytap.market",
        "com.oppo.market",
        "com.vivo.appstore",
    )
}
