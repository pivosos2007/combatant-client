/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.particle;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ParticleExtractGateTest {
    @Test
    void extractionIsSkippedOnlyWhenNoGroupsExist() {
        assertFalse(ParticleExtractGate.shouldExtract(null));
        assertFalse(ParticleExtractGate.shouldExtract(Map.of()));
        assertTrue(ParticleExtractGate.shouldExtract(Map.of("group", 1)));
    }
}
