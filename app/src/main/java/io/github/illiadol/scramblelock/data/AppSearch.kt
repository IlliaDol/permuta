package io.github.illiadol.scramblelock.data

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
