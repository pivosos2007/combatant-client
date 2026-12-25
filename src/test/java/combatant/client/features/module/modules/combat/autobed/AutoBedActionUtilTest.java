/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autobed;

import net.minecraft.world.InteractionResult;
import org.junit.jupiter.api.Test;

import static combatant.client.features.module.modules.combat.autobed.AutoBedActionUtil.Outcome.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Local consumption is independent of inventory completion and world observation. */
class AutoBedActionUtilTest {
    @Test
    void passIsNotConsumption() {
        assertEquals(NOT_CONSUMED, fromResult(InteractionResult.PASS));
    }

    @Test
    void failureIsNotConsumption() {
        assertEquals(NOT_CONSUMED, fromResult(InteractionResult.FAIL));
    }

    @Test
    void emptyHandRetryIsNotConsumption() {
        assertEquals(NOT_CONSUMED, fromResult(InteractionResult.TRY_WITH_EMPTY_HAND));
    }

    @Test
    void nullResultIsNotConsumption() {
        assertEquals(NOT_CONSUMED, fromResult(null));
    }

    @Test
    void consumingResultsDoNotRequireServerConfirmation() {
        assertEquals(CONSUMED, fromResult(InteractionResult.SUCCESS));
        assertEquals(CONSUMED, fromResult(InteractionResult.SUCCESS_SERVER));
        assertEquals(CONSUMED, fromResult(InteractionResult.CONSUME));
    }
}
