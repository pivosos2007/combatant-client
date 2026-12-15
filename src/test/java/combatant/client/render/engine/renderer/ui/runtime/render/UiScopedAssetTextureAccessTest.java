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
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetResolver;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

final class UiScopedAssetTextureAccessTest {
    private static final UiProps REQUEST = new UiProps(Map.of("assetType", " Native_ART ", "asset", "original"));

    private static OwnerScope owner() {
        return new OwnerScope(UiScopedAssetTextureAccessTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static UiAssetRef ref(long generation, long revision) {
        return new UiAssetRef(UiAssetKind.TEXTURE, "resolved", 24, 32, UiAssetRef.Availability.READY,
                generation, revision, UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    @Test void metadataAndAcquisitionUseOneRegisteredProviderAndOriginalRequest() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        try (var resources = new RenderResourceManager(); var owner = owner()) {
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            assertNotNull(expected);
            assertSame(registry, access.registry());
            try (var lease = access.acquire(REQUEST, expected, resources)) {
                assertNotNull(lease);
                assertSame(REQUEST, provider.request);
                assertEquals(expected, lease.reference());
                assertSame(resources, lease.resources());
                assertTrue(lease.isCurrent());
                assertEquals(1, provider.resolved);
                assertEquals(1, provider.acquired);
                provider.pin.current = false;
                assertFalse(lease.isCurrent());
                assertEquals(0, provider.pin.closes);
            }
            assertEquals(1, provider.pin.closes);
        }
    }

    @Test void staleGenerationInactiveOwnerAndLegacyProviderNeverAcquire() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        var active = new AtomicBoolean(true);
        try (var resources = new RenderResourceManager(); var first = owner();
             var second = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, active::get)) {
            var registration = registry.registerScoped("native-art", UiAssetKind.TEXTURE, first, provider);
            var stale = new UiAssetResolver(registry).resolve(REQUEST);
            registration.close();
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, second, provider);
            var current = new UiAssetResolver(registry).resolve(REQUEST);
            assertNull(access.acquire(REQUEST, stale, resources));
            active.set(false);
            assertNull(access.acquire(REQUEST, current, resources));
            active.set(true);
            registry.register("legacy", provider);
            assertNull(access.acquire(new UiProps(Map.of("assetType", "legacy", "asset", "original")), current, resources));
            assertNull(access.acquire(UiProps.EMPTY, current, resources));
            assertEquals(0, provider.acquired);
        }
    }

    @Test void replacementDuringAcquisitionClosesRejectedPinWithoutCallingReplacement() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        var replacement = new TestProvider();
        try (var resources = new RenderResourceManager(); var first = owner(); var second = owner()) {
            var token = registry.registerScoped("native-art", UiAssetKind.TEXTURE, first, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            provider.afterAcquire = () -> {
                token.close();
                registry.registerScoped("native-art", UiAssetKind.TEXTURE, second, replacement);
            };
            assertNull(access.acquire(REQUEST, expected, resources));
            assertEquals(1, provider.pin.closes);
            assertEquals(0, replacement.acquired);
        }
    }

    @Test void registrationRetirementInvalidatesAdmissionButDoesNotRevokeOutstandingPin() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        try (var resources = new RenderResourceManager(); var owner = owner()) {
            var token = registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            var lease = access.acquire(REQUEST, expected, resources);
            assertNotNull(lease);
            try (lease) {
                token.close();
                assertFalse(lease.isCurrent());
                assertEquals(0, provider.pin.closes);
            }
            lease.close();
            assertEquals(1, provider.pin.closes);
        }
    }

    @Test void ownerActivationDuringFinalAdmissionCanInvalidateTheAcquiredRevision() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        var invalidate = new AtomicBoolean(false);
        try (var resources = new RenderResourceManager();
             var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> {
                 if (invalidate.getAndSet(false)) provider.pin.current = false;
                 return true;
             })) {
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            provider.afterAcquire = () -> invalidate.set(true);
            assertNull(access.acquire(REQUEST, expected, resources));
            assertEquals(1, provider.pin.closes);
            assertEquals(1, provider.resolved);
            assertEquals(1, provider.acquired);
        }
    }

    @Test void presentedFrameInvalidatesAdmissionWithoutReleasingOutstandingPin() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        try (var resources = new RenderResourceManager(); var owner = owner()) {
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            try (var lease = access.acquire(REQUEST, expected, resources)) {
                assertNotNull(lease);
                assertTrue(lease.isCurrent());
                var oldPin = provider.pin;
                resources.onFramePresented();
                assertFalse(lease.isCurrent());
                assertTrue(oldPin.current);
                assertEquals(0, oldPin.closes);
                try (var fresh = access.acquire(REQUEST, expected, resources)) {
                    assertNotNull(fresh);
                    assertTrue(fresh.isCurrent());
                    assertNotSame(oldPin, provider.pin);
                }
                assertEquals(0, oldPin.closes);
                lease.close();
                assertEquals(1, oldPin.closes);
            }
        }
    }

    @Test void presentationDuringOwnerActivationInvalidatesLeaseAfterCallback() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        var present = new AtomicBoolean(false);
        try (var resources = new RenderResourceManager();
             var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> {
                 if (present.getAndSet(false)) resources.onFramePresented();
                 return true;
             })) {
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            try (var lease = access.acquire(REQUEST, expected, resources)) {
                assertNotNull(lease);
                present.set(true);
                assertFalse(lease.isCurrent());
                assertEquals(0, provider.pin.closes);
            }
            assertEquals(1, provider.pin.closes);
        }
    }

    @Test void frameChangeDuringAcquisitionRejectsAndReleasesPin() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        try (var resources = new RenderResourceManager(); var owner = owner()) {
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            provider.afterAcquire = resources::onFramePresented;
            assertNull(access.acquire(REQUEST, expected, resources));
            assertEquals(1, provider.pin.closes);
        }
    }

    @Test void recoverableAcquisitionFailureIsReportedOnlyToItsOwner() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        var reports = new ArrayList<RuntimeException>();
        var problem = new IllegalStateException("independent pin acquisition failed");
        try (var resources = new RenderResourceManager();
             var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true,
                     (phase, failure) -> {
                         assertEquals("ui.asset.acquire", phase);
                         reports.add(failure);
                     })) {
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            provider.afterAcquire = () -> { throw problem; };
            assertNull(access.acquire(REQUEST, expected, resources));
            assertEquals(List.of(problem), reports);
            assertEquals(1, provider.pin.closes);
            assertEquals(1, provider.resolved);
            provider.afterAcquire = () -> {};
            try (var lease = access.acquire(REQUEST, expected, resources)) {
                assertNotNull(lease);
                assertTrue(lease.isCurrent());
            }
        }
    }

    @Test void failureAfterRegistrationReplacementIsNotReportedToNewOwner() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        var reports = new ArrayList<RuntimeException>();
        var problem = new IllegalStateException("retired acquisition failed");
        try (var resources = new RenderResourceManager(); var old = owner();
             var replacement = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true,
                     (phase, failure) -> reports.add(failure))) {
            var registration = registry.registerScoped("native-art", UiAssetKind.TEXTURE, old, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            provider.afterAcquire = () -> {
                registration.close();
                // Even reusing the same provider instance must not attribute to the new generation.
                registry.registerScoped("native-art", UiAssetKind.TEXTURE, replacement, provider);
                throw problem;
            };
            assertSame(problem, assertThrows(IllegalStateException.class,
                    () -> access.acquire(REQUEST, expected, resources)));
            assertTrue(reports.isEmpty());
            assertEquals(1, provider.pin.closes);
            assertEquals(1, provider.acquired);
        }
    }

    @Test void fatalAcquisitionFailureIsNotIsolated() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        var reports = new ArrayList<RuntimeException>();
        var fatal = new AssertionError("fatal acquisition failure");
        try (var resources = new RenderResourceManager();
             var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true,
                     (phase, failure) -> reports.add(failure))) {
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            provider.afterAcquire = () -> { throw fatal; };
            assertSame(fatal, assertThrows(AssertionError.class,
                    () -> access.acquire(REQUEST, expected, resources)));
            assertTrue(reports.isEmpty());
            assertEquals(1, provider.pin.closes);
        }
    }

    @Test void acquisitionFailureWithSuppressedCleanupFailureIsNotIsolated() {
        var registry = new UiAssetRegistry();
        var access = new UiScopedAssetTextureAccess(registry);
        var provider = new TestProvider();
        var reports = new ArrayList<RuntimeException>();
        var problem = new IllegalStateException("acquisition failed");
        var cleanup = new IllegalStateException("partial pin rollback failed");
        problem.addSuppressed(cleanup);
        try (var resources = new RenderResourceManager();
             var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true,
                     (phase, failure) -> reports.add(failure))) {
            registry.registerScoped("native-art", UiAssetKind.TEXTURE, owner, provider);
            var expected = new UiAssetResolver(registry).resolve(REQUEST);
            provider.afterAcquire = () -> { throw problem; };
            assertSame(problem, assertThrows(IllegalStateException.class,
                    () -> access.acquire(REQUEST, expected, resources)));
            assertArrayEquals(new Throwable[]{cleanup}, problem.getSuppressed());
            assertTrue(reports.isEmpty());
        }
    }

    private static final class TestProvider implements UiScopedAssetTextureAccess.Provider {
        int resolved, acquired;
        UiProps request;
        TestPin pin;
        Runnable afterAcquire = () -> {};
        @Override public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
            resolved++;
            return ref(0, 7);
        }
        @Override public UiAssetTextureAccess.Lease acquire(UiProps props, UiAssetRef expected, RenderResourceManager resources) {
            acquired++;
            request = props;
            pin = new TestPin(expected, resources);
            try {
                afterAcquire.run();
                return pin;
            } catch (RuntimeException | Error failure) {
                pin.close();
                throw failure;
            }
        }
    }

    private static final class TestPin implements UiAssetTextureAccess.Lease {
        final UiAssetRef reference;
        final RenderResourceManager resources;
        boolean current = true;
        int closes;
        TestPin(UiAssetRef reference, RenderResourceManager resources) {
            this.reference = reference;
            this.resources = resources;
        }
        @Override public UiAssetRef reference() { return reference; }
        @Override public RenderResourceManager resources() { return resources; }
        @Override public GpuTextureView view() { return null; }
        @Override public GpuSampler sampler() { return null; }
        @Override public boolean isCurrent() { return current; }
        @Override public void close() { closes++; }
    }
}
