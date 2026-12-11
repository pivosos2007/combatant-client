/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiBlurRevisionsTest {
    @Test
    void writingOneDomainDoesNotInvalidateOtherDomains() {
        var revisions = new UiBlurRevisions();
        long captured = revisions.current(UiEffectTargets.Domain.CAPTURED_WORLD);
        long surface = revisions.current(UiEffectTargets.Domain.SURFACE);
        long underlay = revisions.current(UiEffectTargets.Domain.UI_UNDERLAY);
        assertNotEquals(surface, revisions.advance(UiEffectTargets.Domain.SURFACE));
        assertEquals(captured, revisions.current(UiEffectTargets.Domain.CAPTURED_WORLD));
        assertEquals(underlay, revisions.current(UiEffectTargets.Domain.UI_UNDERLAY));
    }

    @Test
    void recaptureAndFailedWritesCannotReusePreviousStamp() {
        var revisions = new UiBlurRevisions();
        var domain = UiEffectTargets.Domain.CAPTURED_WORLD;
        long cached = revisions.current(domain);
        long firstWrite = revisions.advance(domain);
        long retry = revisions.advance(domain);
        assertTrue(firstWrite > cached);
        assertTrue(retry > firstWrite);
        assertEquals(retry, revisions.current(domain));
    }

    @Test
    void frameAndBackendChangesInvalidateEveryDomain() {
        var revisions = new UiBlurRevisions();
        var domains = UiEffectTargets.Domain.values();
        long[] previous = new long[domains.length];
        for (int i = 0; i < domains.length; i++) previous[i] = revisions.current(domains[i]);
        revisions.advanceAll();
        for (int i = 0; i < domains.length; i++) {
            assertTrue(revisions.current(domains[i]) > previous[i]);
            for (int j = 0; j < i; j++) {
                assertNotEquals(revisions.current(domains[j]), revisions.current(domains[i]));
            }
        }
    }
}
