package io.github.illiadol.scramblelock.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.Locale

data class LockableApp(
    val packageName: String,
    val label: String,
    val icon: Bitmap?,
)

/**
 * Settings, installers, stores, Play Protect and OEM security/app-management packages that the
 * accessibility service watches with its label check. They cannot be assigned a normal app
 * lock, so they are skipped in the app list. This list is best effort: OEM packages differ by
 * model and ROM.
 *
 * Launchers are not listed here. A launcher shows Permuta's label on the home screen and in
 * the app list, so a label check on a launcher would lock the home screen. Launchers are
 * skipped in the app list instead.
 */
object TamperGuardPackages {
    val all: Set<String> = setOf(
        // AOSP and Google
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.android.vending",
        "com.google.android.apps.security.securitycenter",
        // Google Play services: Play Protect scan and uninstall warning screens (best effort).
        "com.google.android.gms",
        // Samsung
        "com.samsung.android.lool",
        "com.samsung.android.sm",
        "com.samsung.android.sm_cn",
        "com.samsung.android.sm.devicesecurity",
        "com.samsung.android.packageinstaller",
        "com.sec.android.app.samsungapps",
        // Xiaomi / MIUI / HyperOS
        "com.miui.securitycenter",
        "com.miui.packageinstaller",
        "com.miui.securityadd",
        "com.xiaomi.market",
        // OPPO / OnePlus / Realme (ColorOS and OxygenOS)
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.oppo.safe",
        "com.coloros.securityguard",
        "com.heytap.market",
        "com.oplus.appstore",
        "com.oneplus.security",
        "com.oneplus.appstore",
        // Huawei / Honor
        "com.huawei.systemmanager",
        "com.huawei.packageinstaller",
        "com.huawei.appmarket",
        "com.hihonor.systemmanager",
        "com.hihonor.packageinstaller",
        "com.hihonor.appmarket",
        // vivo / iQOO
        "com.iqoo.secure",
        "com.vivo.appstore",
    )
}

/**
 * Lists launchable apps that are safe to lock. Launchers, the default dialer, System UI,
 * Permuta itself and the tamper-guard packages are always skipped.
 */
class AppRepository(context: Context) {
    private val appContext = context.applicationContext

    fun loadLockableApps(): List<LockableApp> {
        val pm = appContext.packageManager
        val excluded = mutableSetOf(
            appContext.packageName,
            "com.android.systemui",
            "com.android.phone",
            "com.android.emergency",
        )
        excluded += TamperGuardPackages.all

        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        pm.queryIntentActivities(homeIntent, 0).forEach { excluded += it.activityInfo.packageName }

        pm.resolveActivity(Intent(Intent.ACTION_DIAL), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.let { excluded += it }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val seen = mutableSetOf<String>()

        return pm.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg in excluded || !seen.add(pkg)) return@mapNotNull null

                val label = runCatching { info.loadLabel(pm).toString().trim() }
                    .getOrNull().orEmpty().ifEmpty { pkg }
                val icon = runCatching { info.loadIcon(pm).toBitmap(96, 96) }.getOrNull()
                LockableApp(
                    packageName = pkg,
                    label = label,
                    icon = icon,
                )
            }
            .sortedWith(compareBy<LockableApp> { it.label.lowercase(Locale.ROOT) }.thenBy { it.packageName })
    }
}
