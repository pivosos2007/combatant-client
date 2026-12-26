/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AirJumpQueueTest {
    @Test
    void airborneRequestIsConsumedExactlyOnceOnTheNextMovementTick() {
        AirJumpQueue queue = new AirJumpQueue();
        queue.request();
        assertTrue(queue.pending());
        assertTrue(queue.consume(true));
        assertFalse(queue.pending());
        assertFalse(queue.consume(true), "one key press may only produce one air jump");
    }

    @Test
    void landingBeforeTheMovementTickDiscardsTheQueuedJump() {
        AirJumpQueue queue = new AirJumpQueue();
        queue.request();
        assertFalse(queue.consume(false));
        assertFalse(queue.consume(true), "a cancelled request cannot fire later");
    }

    @Test
    void worldChangeClearDropsPendingRequest() {
        AirJumpQueue queue = new AirJumpQueue();
        queue.request();
        queue.clear();
        assertFalse(queue.consume(true));
    }
}