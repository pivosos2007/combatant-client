/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autoanchor;

import net.minecraft.world.InteractionResult;
import org.junit.jupiter.api.Test;

import static combatant.client.features.module.modules.combat.autoanchor.AutoAnchorActionUtil.Outcome.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Covers the local interaction-result boundary; no inventory or server acknowledgement is simulated. */
class AutoAnchorActionUtilTest {
    @Test
    void passDoesNotConsumeAnAction() {
        assertEquals(NOT_CONSUMED, fromResult(InteractionResult.PASS));
    }

    @Test
    void failDoesNotConsumeAnAction() {
        assertEquals(NOT_CONSUMED, fromResult(InteractionResult.FAIL));
    }

    @Test
    void emptyHandRetryDoesNotConsumeAnAction() {
        assertEquals(NOT_CONSUMED, fromResult(InteractionResult.TRY_WITH_EMPTY_HAND));
    }

    @Test
    void nullResultDoesNotConsumeAnAction() {
        assertEquals(NOT_CONSUMED, fromResult(null));
    }

    @Test
    void consumingVanillaResultsAreClassifiedWithoutAssumingAcknowledgement() {
        assertEquals(CONSUMED, fromResult(InteractionResult.SUCCESS));
        assertEquals(CONSUMED, fromResult(InteractionResult.SUCCESS_SERVER));
        assertEquals(CONSUMED, fromResult(InteractionResult.CONSUME));
    }
}
