/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Availability.*;
import static combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Sampling.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiAssetTextureAdmissionTest {
    private static UiAssetRef ref(long generation, long revision, UiAssetRef.Availability availability) {
        return new UiAssetRef(UiAssetKind.TEXTURE, "test:icon", 16, 16, availability,
                generation, revision, DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    @Test
    void eitherVersionRequiresAcquisition() {
        assertFalse(UiImageRendererBridge.requiresLease(ref(0, 0, READY)));
        assertTrue(UiImageRendererBridge.requiresLease(ref(1, 0, READY)));
        assertTrue(UiImageRendererBridge.requiresLease(ref(0, 1, READY)));
    }

    @Test
    void replacedGenerationRevisionAndUnavailableMetadataNeverRecord() {
        var expected = ref(3, 5, READY);
        for (var acquired : List.of(ref(4, 5, READY), ref(3, 6, READY),
                ref(3, 5, PENDING), ref(3, 5, ABSENT), ref(3, 5, FAILED))) {
            var lease = new TestLease(acquired);
            assertFalse(UiImageRendererBridge.submitAcquired(expected, lease,
                    ignored -> fail("Stale metadata reached compatibility check"), () -> true,
                    ignored -> fail("Unexpected retained pin"), ignored -> fail("Unexpected draw")));
            assertEquals(1, lease.closes);
        }
        assertFalse(UiImageRendererBridge.submitAcquired(expected, null,
                ignored -> fail("Unavailable acquisition"), () -> true, ignored -> fail("Unexpected pin"),
                ignored -> fail("Unexpected draw")));
    }

    @Test
    void ownerRetirementAndBackendRejectionReleaseWithoutRecording() {
        var expected = ref(1, 2, READY);
        var retired = new TestLease(expected);
        retired.current = false;
        assertFalse(UiImageRendererBridge.submitAcquired(expected, retired, ignored -> true, () -> true,
                ignored -> fail("Retired pin"), ignored -> fail("Retired draw")));
        assertEquals(1, retired.closes);
        var incompatible = new TestLease(expected);
        assertFalse(UiImageRendererBridge.submitAcquired(expected, incompatible, ignored -> false, () -> true,
                ignored -> fail("Incompatible pin"), ignored -> fail("Incompatible draw")));
        assertEquals(1, incompatible.closes);
    }

    @Test
    void readyAcquisitionTransfersExactlyOnceAfterPending() {
        var expected = ref(1, 2, READY);
        var pending = new TestLease(ref(1, 2, PENDING));
        List<UiAssetTextureAccess.Lease> pins = new ArrayList<>();
        assertFalse(UiImageRendererBridge.submitAcquired(expected, pending, ignored -> true, () -> true,
                pins::add, ignored -> fail("Pending draw")));
        assertEquals(1, pending.closes);
        var ready = new TestLease(expected);
        assertTrue(UiImageRendererBridge.submitAcquired(expected, ready, ignored -> true, () -> true, pins::add,
                accepted -> assertSame(ready, pins.getFirst())));
        assertEquals(List.of(ready), pins);
        assertEquals(0, ready.closes);
        ready.close();
        assertEquals(1, ready.closes);
    }

    @Test
    void pinTransfersBeforeRecordingAndSurvivesSubmissionFailure() {
        var expected = ref(1, 2, READY);
        var lease = new TestLease(expected);
        List<UiAssetTextureAccess.Lease> pins = new ArrayList<>();
        var failure = new IllegalStateException("submission failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                UiImageRendererBridge.submitAcquired(expected, lease, ignored -> true, () -> true, pins::add,
                        accepted -> {
                            assertEquals(List.of(lease), pins);
                            throw failure;
                        })));
        assertEquals(0, lease.closes);
        pins.getFirst().close();
        assertEquals(1, lease.closes);
    }

    @Test
    void failedTransferClosesUnsubmittedPin() {
        var expected = ref(1, 2, READY);
        var lease = new TestLease(expected);
        assertThrows(IllegalStateException.class, () -> UiImageRendererBridge.submitAcquired(expected,
                lease, ignored -> true, () -> true, ignored -> { throw new IllegalStateException("transfer failed"); },
                ignored -> fail("Draw after failed transfer")));
        assertEquals(1, lease.closes);
    }

    @Test
    void declaredSamplingCannotBeSilentlyOverridden() {
        assertEquals(LINEAR, UiImageRendererBridge.effectiveSampling(LINEAR, ""));
        assertEquals(NEAREST, UiImageRendererBridge.effectiveSampling(DEFAULT, "nearest"));
        assertEquals(DEFAULT, UiImageRendererBridge.effectiveSampling(DEFAULT, "default"));
        assertNull(UiImageRendererBridge.effectiveSampling(NEAREST, "linear"));
        assertNull(UiImageRendererBridge.effectiveSampling(DEFAULT, "unknown"));
    }

    @Test
    void identicalVersionMetadataDoesNotAuthorizeAnotherRegistry() {
        var first = new UiAssetRegistry();
        var second = new UiAssetRegistry();
        var access = new TestAccess(first);
        var bridge = new UiImageRendererBridge(first);
        assertTrue(bridge.matchesRegistry(access));
        assertFalse(new UiImageRendererBridge(second).matchesRegistry(access));
        assertFalse(new UiImageRendererBridge(null).matchesRegistry(access));
        assertFalse(bridge.matchesRegistry(null));
        access.registry = second;
        assertFalse(bridge.matchesRegistry(access));
    }

    @Test
    void registryReplacementDuringCompatibilityClosesPinWithoutRecording() {
        var first = new UiAssetRegistry();
        var access = new TestAccess(first);
        var bridge = new UiImageRendererBridge(first);
        var expected = ref(1, 2, READY);
        var lease = new TestLease(expected);
        assertFalse(UiImageRendererBridge.submitAcquired(expected, lease, ignored -> {
            access.registry = new UiAssetRegistry();
            return true;
        }, () -> bridge.matchesRegistry(access),
                ignored -> fail("Foreign registry pin retained"), ignored -> fail("Foreign registry draw")));
        assertEquals(1, lease.closes);
    }

    @Test
    void authorityRevokedByFinalProviderValidationCannotTransfer() {
        var first = new UiAssetRegistry();
        var access = new TestAccess(first);
        var bridge = new UiImageRendererBridge(first);
        var expected = ref(1, 2, READY);
        var lease = new TestLease(expected);
        lease.onCurrent = () -> access.registry = null;
        assertFalse(UiImageRendererBridge.submitAcquired(expected, lease, ignored -> true,
                () -> bridge.matchesRegistry(access),
                ignored -> fail("Revoked authority pin retained"), ignored -> fail("Revoked authority draw")));
        assertEquals(1, lease.closes);
    }

    private static final class TestAccess implements UiAssetTextureAccess {
        UiAssetRegistry registry;
        TestAccess(UiAssetRegistry registry) { this.registry = registry; }
        @Override public UiAssetRegistry registry() { return registry; }
        @Override public Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources) {
            throw new AssertionError("Unexpected acquisition");
        }
    }

    private static final class TestLease implements UiAssetTextureAccess.Lease {
        private final UiAssetRef reference;
        private boolean current = true;
        private Runnable onCurrent = () -> {};
        private int closes;

        private TestLease(UiAssetRef reference) { this.reference = reference; }
        @Override public UiAssetRef reference() { return reference; }
        @Override public RenderResourceManager resources() { return null; }
        @Override public GpuTextureView view() { return null; }
        @Override public GpuSampler sampler() { return null; }
        @Override public boolean isCurrent() { onCurrent.run(); return current; }
        @Override public void close() { closes++; }
    }
}
