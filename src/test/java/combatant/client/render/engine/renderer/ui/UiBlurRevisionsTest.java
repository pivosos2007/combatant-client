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
    void submissionInvalidatesEachCaptureDomainOnceWithoutTouchingSurface() {
        var revisions = new UiBlurRevisions();
        var world = UiEffectTargets.Domain.CAPTURED_WORLD;
        var underlay = UiEffectTargets.Domain.UI_UNDERLAY;
        var snapshot = UiEffectTargets.Domain.CURRENT_TARGET;
        var surface = UiEffectTargets.Domain.SURFACE;
        long untouched = revisions.current(surface);
        long oldWorld = revisions.current(world);
        long oldUnderlay = revisions.current(underlay);
        long oldSnapshot = revisions.current(snapshot);
        int seen = UiPassExecutor.invalidateCaptureDomain(0, world, revisions::advance);
        long firstWorld = revisions.current(world);
        seen = UiPassExecutor.invalidateCaptureDomain(seen, underlay, revisions::advance);
        seen = UiPassExecutor.invalidateCaptureDomain(seen, snapshot, revisions::advance);
        seen = UiPassExecutor.invalidateCaptureDomain(seen, world, revisions::advance);
        seen = UiPassExecutor.invalidateCaptureDomain(seen, underlay, revisions::advance);
        assertEquals(seen, UiPassExecutor.invalidateCaptureDomain(seen, surface, revisions::advance));
        assertEquals(seen, UiPassExecutor.invalidateCaptureDomain(seen, null, revisions::advance));
        assertTrue(firstWorld > oldWorld);
        assertEquals(firstWorld, revisions.current(world));
        assertTrue(revisions.current(underlay) > oldUnderlay);
        assertTrue(revisions.current(snapshot) > oldSnapshot);
        assertEquals(untouched, revisions.current(surface));
        // A new submission is a new write, even if the physical target did not change.
        UiPassExecutor.invalidateCaptureDomain(0, world, revisions::advance);
        assertTrue(revisions.current(world) > firstWorld);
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
