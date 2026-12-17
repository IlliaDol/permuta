package io.github.illiadol.scramblelock.data

import android.content.Context

internal const val PREFS_NAME = "scramblelock"

enum class ThemeMode { SYSTEM, LIGHT, DARK }

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = enumOrDefault(prefs.getString(KEY_THEME_MODE, null), ThemeMode.SYSTEM)
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    var notificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, value).apply()

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        if (name == null) default else runCatching { enumValueOf<T>(name) }.getOrDefault(default)

    private companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
    }
}
