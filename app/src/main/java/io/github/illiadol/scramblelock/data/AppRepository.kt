package io.github.illiadol.scramblelock.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.provider.Settings
import androidx.core.graphics.drawable.toBitmap
import java.util.Locale

data class LockableApp(
    val packageName: String,
    val label: String,
    val icon: Bitmap?,
    val isSettings: Boolean,
)

/**
 * Lists launchable apps that are safe to lock. Launchers, the default dialer, System UI
 * and Permuta itself are always skipped. The Settings app is returned with
 * [LockableApp.isSettings] set so the UI can hide it by default.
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

        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        pm.queryIntentActivities(homeIntent, 0).forEach { excluded += it.activityInfo.packageName }

        pm.resolveActivity(Intent(Intent.ACTION_DIAL), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.let { excluded += it }

        val settingsPackage = pm.resolveActivity(Intent(Settings.ACTION_SETTINGS), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName ?: "com.android.settings"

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
                    isSettings = pkg == settingsPackage || pkg == "com.android.settings",
                )
            }
            .sortedWith(compareBy<LockableApp> { it.label.lowercase(Locale.ROOT) }.thenBy { it.packageName })
    }
}
