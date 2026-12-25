/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.offhand;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Packet-order regression tests for Offhand use/cancel sequencing and pre/post-move safety. */
class OffhandPacketOrderTest {
    @Test
    void releaseIsDeniedInTheSameTickAsUseStart() {
        OffhandPacketOrder order = new OffhandPacketOrder();
        assertFalse(order.canRelease(true, 40, 40, false),
                "cancel must wait for the next tick after our own use packet");
        assertTrue(order.canRelease(true, 41, 40, false),
                "a later pre-move tick is allowed once the window is clean");
    }

    @Test
    void releaseRequiresMatchingActiveUseState() {
        OffhandPacketOrder order = new OffhandPacketOrder();
        assertFalse(order.canRelease(false, 41, 40, false),
                "no cancel/stop packet may be sent without an active use");
        assertTrue(order.canRelease(true, 41, -1, false),
                "a manual use from an earlier tick may still be cancelled");
    }

    @Test
    void conflictingActionInTheSameWindowBlocksReleaseUntilMovement() {
        OffhandPacketOrder order = new OffhandPacketOrder();
        order.onAction();
        assertFalse(order.canRelease(true, 41, 40, false),
                "release-use while rightClicking/attacking/digging in the same window flags PacketOrderI");
        order.onMovement();
        assertTrue(order.canRelease(true, 41, 40, false),
                "movement closes the action window before the next pre-move tick");
        order.onTickEnd();
        order.onMovement();
        order.onAction();
        assertFalse(order.canRelease(true, 41, 40, false),
                "an action after movement closes the next window as well");
    }

    @Test
    void postMovementReleaseIsNeverAllowed() {
        OffhandPacketOrder order = new OffhandPacketOrder();
        order.onAction();
        order.onMovement();
        order.onTickEnd();
        order.onAction();
        order.onMovement();
        assertFalse(order.canRelease(true, 42, 40, true),
                "post-move release flags Grim Post");
        assertFalse(order.canRelease(true, 42, 40, true),
                "tick end does not make a post-move release legal");
    }

    @Test
    void postMovementActionStaysConflictingUntilTheNextTickBoundary() {
        OffhandPacketOrder order = new OffhandPacketOrder();
        order.onMovement();
        order.onAction();
        order.onTickEnd();
        assertFalse(order.canRelease(true, 42, 40, false),
                "a post-move action must not be cleared by a tick-end Grim ignores");
        order.onTickEnd();
        assertTrue(order.canRelease(true, 43, 40, false),
                "the next stationary tick-end is a real tick boundary");
    }

    @Test
    void tickEndWithoutMovementClearsConflictForNextTickStart() {
        OffhandPacketOrder order = new OffhandPacketOrder();
        order.onAction();
        assertFalse(order.canRelease(true, 42, 40, false));
        order.onTickEnd();
        assertTrue(order.canRelease(true, 43, 40, false),
                "a stationary tick-end resets the packet-order window");
    }

    @Test
    void useCancelAndSlotWindowOrderingAcrossTickStart() {
        OffhandPacketOrder order = new OffhandPacketOrder();
        order.onAction();
        assertFalse(order.canRelease(true, 40, 40, false));
        order.onMovement();
        assertFalse(order.canRelease(true, 40, 40, true),
                "post-move slot/use actions are outside the legal window");
        order.onTickEnd();
        order.onMovement();
        assertTrue(order.canRelease(true, 41, 40, false),
                "next pre-move tick can cancel the use before restoring slots");
        order.onAction();
        assertFalse(order.canRelease(true, 41, 40, false),
                "a cancel opens a conflict window until the next tick boundary");
    }
}
