package io.github.illiadol.scramblelock.lock

/**
 * In-memory unlock session shared by the accessibility service and the lock screen.
 * The session is never saved to disk, so restarting the service or killing the app locks again.
 */
object LockState {
    /** The package unlocked by a correct code. Cleared when another app comes to the front. */
    @Volatile
    var unlockedPackage: String? = null

    /** A settings or installer package unlocked with the owner code. Cleared on leaving it. */
    @Volatile
    var tamperUnlockedPackage: String? = null

    /** True while the accessibility overlay lock screen is shown. */
    @Volatile
    var lockScreenVisible: Boolean = false

    /** True after Android starts the accessibility service and before it is unbound or destroyed. */
    @Volatile
    var accessibilityServiceConnected: Boolean = false

    fun lockAll() {
        unlockedPackage = null
        tamperUnlockedPackage = null
    }

    fun clearTamper() {
        tamperUnlockedPackage = null
    }

    fun onForegroundChanged(packageName: String) {
        val unlocked = unlockedPackage
        if (unlocked != null && unlocked != packageName) unlockedPackage = null
        val tamper = tamperUnlockedPackage
        if (tamper != null && tamper != packageName) tamperUnlockedPackage = null
    }
}
