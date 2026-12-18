package io.github.illiadol.scramblelock.lock

object LockState {
    @Volatile
    var unlockedPackage: String? = null

    @Volatile
    var tamperUnlockedPackage: String? = null

    @Volatile
    var lockScreenVisible: Boolean = false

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
