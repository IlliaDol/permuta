package io.github.illiadol.scramblelock.data

/**
 * Shared app search used by the Apps tab and the lock editor's app picker.
 * Matching is case-insensitive on the app name and package name.
 */
object AppSearch {
    fun filter(apps: List<LockableApp>, query: String): List<LockableApp> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return apps
        return apps.filter { app ->
            app.label.contains(trimmed, ignoreCase = true) ||
                app.packageName.contains(trimmed, ignoreCase = true)
        }
    }
}
