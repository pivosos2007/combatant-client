/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExplosionDamageRulesTest {
    private record Candidate(float damage, float selfDamage, boolean overrideDamage)
            implements ExplosionDamageCandidate {
    }

    @Test
    void selfDamageLimitAndSurvivalMarginAreBothRequired() {
        assertTrue(ExplosionDamageRules.withinSelfDamageLimit(8.5f, 8, 8));
        assertFalse(ExplosionDamageRules.withinSelfDamageLimit(20, 8.01f, 8));
        assertFalse(ExplosionDamageRules.withinSelfDamageLimit(8, 8, 36));
        assertFalse(ExplosionDamageRules.withinSelfDamageLimit(8.49f, 8, 36));
        assertFalse(ExplosionDamageRules.withinSelfDamageLimit(20, Float.NaN, 8));
        assertFalse(ExplosionDamageRules.withinSelfDamageLimit(Float.NaN, 2, 8));
        assertFalse(ExplosionDamageRules.withinSelfDamageLimit(20, -1, 8));
        assertFalse(ExplosionDamageRules.withinSelfDamageLimit(20, 2, Float.POSITIVE_INFINITY));
    }

    @Test
    void sanitizeHealthFailsClosedOnNonFiniteInput() {
        assertEquals(20.0f, ExplosionDamageRules.sanitizeHealth(20.0f, 0.0f));
        assertEquals(0.0f, ExplosionDamageRules.sanitizeHealth(-5.0f, 2.0f));
        assertEquals(Float.NaN, ExplosionDamageRules.sanitizeHealth(Float.NaN, 0.0f));
        assertEquals(Float.NaN, ExplosionDamageRules.sanitizeHealth(20.0f, Float.POSITIVE_INFINITY));
        assertEquals(Float.MAX_VALUE,
                ExplosionDamageRules.sanitizeHealth(Float.MAX_VALUE, Float.MAX_VALUE));
    }

    @Test
    void guardsRejectNullAndNonFiniteInputs() {
        assertFalse(ExplosionDamageRules.shouldOverrideMinDamage(null, 10.0f, 5.0f));
        assertFalse(ExplosionDamageRules.shouldOverrideMinDamage(null, Float.NaN, 5.0f));
        assertFalse(ExplosionDamageRules.shouldOverrideMinDamage(null, 10.0f, Float.NaN));
        assertFalse(ExplosionDamageRules.shouldOverrideMinDamage(null, -1.0f, 5.0f));
        assertFalse(ExplosionDamageRules.isSafe(null, 1.0f, true));
        assertFalse(ExplosionDamageRules.isSafe(null, Float.NaN, true));
    }

    @Test
    void selectBestPicksHighestDamageAndSkipsInvalidCandidates() {
        Candidate weak = new Candidate(10.0f, 0.0f, false);
        Candidate strong = new Candidate(20.0f, 0.0f, false);
        Candidate invalid = new Candidate(Float.NaN, 0.0f, false);

        assertSame(strong, ExplosionDamageRules.selectBest(List.of(invalid, weak, strong), null, 5.0f, 0.0f));
    }

    @Test
    void selectBestPrefersLowerSelfDamageWithinOneDamage() {
        Candidate first = new Candidate(10.0f, 5.0f, false);
        Candidate gentler = new Candidate(10.5f, 1.0f, false);

        assertSame(gentler, ExplosionDamageRules.selectBest(List.of(first, gentler), null, 5.0f, 0.0f));
    }

    @Test
    void selectBestRejectsDamageAtOrBelowMinimum() {
        assertNull(ExplosionDamageRules.selectBest(
                List.of(new Candidate(5.0f, 0.0f, false)), null, 5.0f, 0.0f));
    }

    @Test
    void selectBestRejectsNullAndNonFiniteInputs() {
        assertNull(ExplosionDamageRules.selectBest(null, null, 5.0f, 0.0f));
        assertNull(ExplosionDamageRules.selectBest(
                List.of(new Candidate(10.0f, 0.0f, false)), null, Float.NaN, 0.0f));
        assertTrue(ExplosionDamageRules.sanitizeHealth(1.0f, 2.0f) > 0.0f);
    }
}
