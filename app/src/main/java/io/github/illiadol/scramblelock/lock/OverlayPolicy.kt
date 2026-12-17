package io.github.illiadol.scramblelock.lock

internal sealed interface OverlayAction {
    data object Keep : OverlayAction
    data class DropAndEvaluate(val packageName: String) : OverlayAction
}

/**
 * Decides what happens to a shown lock overlay when a window event arrives from [eventPackage].
 *
 * Events from other packages do not prove that the locked app left the front: Assistants,
 * edge panels, permission dialogs and split-screen divider changes can emit window events
 * while the locked app is still the top application window. The overlay is dropped only when
 * [actualForeground] is a different, readable app. A null or unreadable window keeps the lock.
 */
internal fun decideOverlayEvent(
    activeTarget: String,
    eventPackage: String,
    ownPackage: String,
    actualForeground: String?,
): OverlayAction {
    if (eventPackage == activeTarget) return OverlayAction.Keep
    if (actualForeground == null ||
        actualForeground == activeTarget ||
        actualForeground == ownPackage
    ) {
        return OverlayAction.Keep
    }
    return OverlayAction.DropAndEvaluate(actualForeground)
}
