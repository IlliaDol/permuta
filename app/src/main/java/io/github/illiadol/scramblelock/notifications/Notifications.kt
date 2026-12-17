package io.github.illiadol.scramblelock.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import io.github.illiadol.scramblelock.MainActivity
import io.github.illiadol.scramblelock.R

/** High-priority local alerts. The app has no network permission and sends nothing. */
object Notifications {
    private const val CHANNEL_ALERTS = "security_alerts"
    private const val ID_SERVICE_OFF = 1001
    private const val ID_OVERLAY_FAILED = 1002
    private const val ID_VAULT_UNREADABLE = 1003

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ALERTS,
                "Security alerts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Alerts when app lock protection is off or a lock cannot be shown."
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun serviceOff(context: Context) = post(
        context = context,
        id = ID_SERVICE_OFF,
        title = "Permuta protection is off",
        text = "The Accessibility service was turned off. Locked apps are not protected. Tap to fix.",
    )

    fun overlayFailed(context: Context) = post(
        context = context,
        id = ID_OVERLAY_FAILED,
        title = "Permuta could not show a lock",
        text = "The lock screen could not be shown, so the protected app was sent to the home screen.",
    )

    fun vaultUnreadable(context: Context) = post(
        context = context,
        id = ID_VAULT_UNREADABLE,
        title = "Permuta vault cannot be read",
        text = "Your lock settings could not be decrypted. Protected apps stay blocked. Nothing was changed.",
    )

    private fun post(context: Context, id: Int, title: String, text: String) {
        val app = context.applicationContext
        ensureChannels(app)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        val intent = Intent(app, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            app,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(app, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_lock)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setPriority(Notification.PRIORITY_HIGH)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pending)
        runCatching { manager.notify(id, builder.build()) }
    }
}
