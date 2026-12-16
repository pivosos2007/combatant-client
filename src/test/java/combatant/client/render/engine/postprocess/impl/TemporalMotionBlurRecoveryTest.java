/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.postprocess.impl;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.RhiResourceOwnershipException;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

final class TemporalMotionBlurRecoveryTest {
    @Test
    void directOwnershipMismatchDoesNotDisableCompute() {
        try (var backend = new TemporalMotionBlurBackend()) {
            var owner = identity(CombatantRhi.class);
            assertTrue(backend.recordFailure(owner, new RhiResourceOwnershipException("stale texture")));
            assertFalse(backend.isComputeBlocked());
        }
    }

    @Test
    void wrappedOwnershipMismatchRemainsRetryable() {
        try (var backend = new TemporalMotionBlurBackend()) {
            var owner = identity(CombatantRhi.class);
            var failure = new IllegalStateException("dispatch failed",
                    new RhiResourceOwnershipException("stale descriptor"));
            assertTrue(backend.recordFailure(owner, failure));
            assertFalse(backend.isComputeBlocked());
            assertTrue(backend.recordFailure(owner, failure));
            assertFalse(backend.isComputeBlocked());
        }
    }

    @Test
    void permanentFailureBlocksAdmissionUntilMatchingOwnerRelease() {
        try (var backend = new TemporalMotionBlurBackend()) {
            var owner = identity(CombatantRhi.class);
            var foreignOwner = identity(CombatantRhi.class);
            assertFalse(backend.recordFailure(owner, new IllegalStateException("shader compilation failed")));
            assertTrue(backend.isComputeBlocked());
            // The blocked path must not query either the image descriptor or the device.
            assertFalse(backend.supported(owner, identity(RhiStorageImage.class)));
            backend.release(foreignOwner);
            assertTrue(backend.isComputeBlocked());
            backend.release(owner);
            assertFalse(backend.isComputeBlocked());
        }
    }

    @Test
    void explicitLifecycleResetReenablesCompute() {
        try (var backend = new TemporalMotionBlurBackend()) {
            var owner = identity(CombatantRhi.class);
            var failure = new IllegalArgumentException("invalid shader binding");
            assertFalse(backend.recordFailure(owner, failure));
            assertTrue(backend.isComputeBlocked());
            backend.resetFailure();
            assertFalse(backend.isComputeBlocked());
            assertFalse(backend.recordFailure(owner, failure));
            backend.close();
            assertFalse(backend.isComputeBlocked());
        }
    }

    private static <T> T identity(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> { throw new AssertionError("Unexpected call: " + method.getName()); }));
    }
}
