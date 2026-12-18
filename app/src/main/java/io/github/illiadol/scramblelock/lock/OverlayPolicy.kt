package io.github.illiadol.scramblelock.lock

internal sealed interface OverlayAction {
    data object Keep : OverlayAction
    data class DropAndEvaluate(val packageName: String) : OverlayAction
}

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
