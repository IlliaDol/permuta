package io.github.illiadol.scramblelock.lock

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayPolicyTest {
    private val own = "io.github.illiadol.scramblelock"
    private val target = "com.example.bank"

    @Test
    fun eventFromTargetKeepsOverlay() {
        assertEquals(
            OverlayAction.Keep,
            decideOverlayEvent(target, target, own, target),
        )
    }

    @Test
    fun foreignWindowEventWhileTargetStaysInFrontKeepsOverlay() {
        // Examples: Assistant / Circle to Search, Bixby, edge panel, permission dialog,
        // split-screen divider. The event package differs, but the real front app is target.
        val events = listOf(
            "com.google.android.googlequicksearchbox",
            "com.samsung.android.bixby.agent",
            "com.samsung.android.app.cocktailbarservice",
            "com.google.android.permissioncontroller",
            "com.android.systemui",
        )
        for (eventPackage in events) {
            assertEquals(
                "event from $eventPackage must not drop the lock",
                OverlayAction.Keep,
                decideOverlayEvent(target, eventPackage, own, target),
            )
        }
    }

    @Test
    fun ownOverlayEventKeepsOverlayWhenTargetOrUnknownIsInFront() {
        assertEquals(
            OverlayAction.Keep,
            decideOverlayEvent(target, own, own, target),
        )
        assertEquals(
            OverlayAction.Keep,
            decideOverlayEvent(target, own, own, null),
        )
        assertEquals(
            OverlayAction.Keep,
            decideOverlayEvent(target, own, own, own),
        )
        assertEquals(
            OverlayAction.Keep,
            decideOverlayEvent(target, "com.google.android.googlequicksearchbox", own, null),
        )
    }

    @Test
    fun overlayIsDroppedOnlyWhenAnotherAppIsReallyInFront() {
        assertEquals(
            OverlayAction.DropAndEvaluate("com.example.maps"),
            decideOverlayEvent(target, "com.example.maps", own, "com.example.maps"),
        )
        assertEquals(
            OverlayAction.DropAndEvaluate("com.example.maps"),
            decideOverlayEvent(target, "com.google.android.googlequicksearchbox", own, "com.example.maps"),
        )
        assertEquals(
            OverlayAction.DropAndEvaluate("com.example.maps"),
            decideOverlayEvent(target, own, own, "com.example.maps"),
        )
    }
}
