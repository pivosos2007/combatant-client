/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.asset;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiScopedAssetTextureAccess;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.resource.RhiResidentTexture;
import combatant.client.render.engine.rhi.resource.RhiSamplerFallback;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;
import combatant.client.render.engine.rhi.resource.RhiTextureCopyPlan;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Availability.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiResidentAssetProviderTest {
    private static final UiProps REQUEST = new UiProps(Map.of("assetType", " Native_ART ", "asset", "original"));

    private static OwnerScope owner() {
        return new OwnerScope(UiResidentAssetProviderTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    @Test void unavailablePublicationHasStableMetadataAndMonotonicRevision() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.MEDIA_ARTWORK, 24, 32);
            var pending = resolver.resolveReference(REQUEST);
            assertEquals(PENDING, pending.availability());
            assertEquals(UiAssetKind.MEDIA_ARTWORK, pending.kind());
            assertTrue(pending.generation() > 0);
            assertSame(pending, resolver.resolveReference(REQUEST));
            provider.unavailable("original", PENDING, 24, 32);
            assertSame(pending, resolver.resolveReference(REQUEST));
            provider.unavailable("original", FAILED, 48, 64);
            var failed = resolver.resolveReference(REQUEST);
            assertEquals(FAILED, failed.availability());
            assertEquals(pending.revision() + 1, failed.revision());
            assertEquals(pending.generation(), failed.generation());
            assertEquals(48f, failed.intrinsicWidth());
            assertEquals(64f, failed.intrinsicHeight());
            assertNull(resolver.resolve(REQUEST));
            assertThrows(IllegalArgumentException.class, () -> provider.unavailable("original", READY, 48, 64));
            assertThrows(IllegalArgumentException.class, () -> provider.unavailable("original", PENDING, Float.NaN, 64));
            assertSame(failed, resolver.resolveReference(REQUEST));
        }
        assertEquals(ABSENT, resolver.resolveReference(REQUEST).availability());
    }

    @Test void unknownRequestAndUnavailableMetadataCannotAcquire() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var access = new UiScopedAssetTextureAccess(registry);
        var unknown = new UiProps(Map.of("assetType", "native-art", "asset", "other"));
        try (var scope = owner(); var resources = new RenderResourceManager()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var pending = resolver.resolveReference(REQUEST);
            var absent = resolver.resolveReference(unknown);
            assertEquals(ABSENT, absent.availability());
            assertEquals("other", absent.id());
            assertNull(access.acquire(REQUEST, pending, resources));
            assertNull(provider.acquire(unknown, pending, resources));
            var fabricatedReady = new UiAssetRef(pending.kind(), pending.id(), 16, 16, READY,
                    pending.generation(), pending.revision(), pending.sampling(), pending.colorEncoding());
            assertNull(access.acquire(REQUEST, fabricatedReady, resources));
        }
    }

    @Test void registrationRetirementRejectsPublicationAndReplacementHasNewGeneration() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var first = owner(); var second = owner()) {
            var old = pending(registry, first, UiAssetKind.TEXTURE, 16, 16);
            var prior = resolver.resolveReference(REQUEST);
            registry.unregister("native-art");
            assertThrows(IllegalStateException.class, () -> old.unavailable("original", FAILED, 16, 16));
            var replacement = pending(registry, second, UiAssetKind.TEXTURE, 32, 32);
            old.close();
            old.close();
            var fresh = resolver.resolveReference(REQUEST);
            assertEquals(PENDING, fresh.availability());
            assertTrue(fresh.generation() > prior.generation());
            assertEquals(32f, fresh.intrinsicWidth());
            replacement.close();
            assertEquals(ABSENT, resolver.resolveReference(REQUEST).availability());
        }
    }

    @Test void invalidRegistrationDoesNotReserveAssetType() {
        var registry = new UiAssetRegistry();
        try (var scope = owner()) {
            assertThrows(IllegalArgumentException.class, () -> UiResidentAssetProvider.register(registry, scope,
                    "native-art", UiAssetKind.SVG));
            var provider = UiResidentAssetProvider.register(registry, scope, "native-art", UiAssetKind.TEXTURE);
            assertThrows(IllegalArgumentException.class, () -> provider.unavailable("original", PENDING, -1, 16));
            assertThrows(IllegalArgumentException.class, () -> provider.unavailable(" ", PENDING, 16, 16));
            assertEquals(ABSENT, new UiAssetResolver(registry).resolveReference(REQUEST).availability());
            provider.unavailable("original", PENDING, 16, 16);
            assertEquals(PENDING, new UiAssetResolver(registry).resolveReference(REQUEST).availability());
        }
    }

    private static UiResidentAssetProvider pending(UiAssetRegistry registry, OwnerScope owner, UiAssetKind kind,
                                                  float width, float height) {
        var provider = UiResidentAssetProvider.register(registry, owner, "native-art", kind);
        provider.unavailable("original", PENDING, width, height);
        return provider;
    }

    @Test void sameTypeContainsIndependentExactIdsAndMetadata() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var other = new UiProps(Map.of("assetType", "native-art", "asset", "Original"));
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var first = resolver.resolveReference(REQUEST);
            provider.unavailable("Original", FAILED, 48, 64);
            var second = resolver.resolveReference(other);
            assertEquals(first.generation(), second.generation());
            assertNotEquals(first.revision(), second.revision());
            assertEquals("Original", second.id());
            assertEquals(FAILED, second.availability());
            assertSame(first, resolver.resolveReference(REQUEST));
            provider.unavailable("original", FAILED, 32, 32);
            assertSame(second, resolver.resolveReference(other));
            assertTrue(resolver.resolveReference(REQUEST).revision() > first.revision());
        }
        assertEquals(ABSENT, resolver.resolveReference(REQUEST).availability());
        assertEquals(ABSENT, resolver.resolveReference(other).availability());
    }

    @Test void moreThanTheRegistryTypeLimitCanShareOneRegistration() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            long generation = resolver.resolveReference(REQUEST).generation();
            for (int i = 0; i < 300; i++) {
                String id = "asset-" + i;
                provider.unavailable(id, PENDING, 16, 16);
                var reference = resolver.resolveReference(new UiProps(Map.of("assetType", "native-art", "asset", id)));
                assertEquals(generation, reference.generation());
                assertEquals(PENDING, reference.availability());
            }
        }
    }

    @Test void removalAndReinsertionCannotReuseARevisionOrDisturbOtherIds() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var other = new UiProps(Map.of("assetType", "native-art", "asset", "other"));
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var original = resolver.resolveReference(REQUEST);
            provider.unavailable("other", PENDING, 8, 8);
            var second = resolver.resolveReference(other);
            assertTrue(provider.remove("original"));
            assertFalse(provider.remove("original"));
            assertEquals(ABSENT, resolver.resolveReference(REQUEST).availability());
            assertSame(second, resolver.resolveReference(other));
            provider.unavailable("original", PENDING, 16, 16);
            var fresh = resolver.resolveReference(REQUEST);
            assertEquals(original.generation(), fresh.generation());
            assertTrue(fresh.revision() > original.revision());
            assertNotEquals(original, fresh);
            assertSame(second, resolver.resolveReference(other));
        }
    }

    @Test void undeclaredCopyConsumesSourceWithoutChangingAnotherAsset() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var previous = resolver.resolveReference(REQUEST);
            var source = new UnreadSource();
            var missing = new UiAssetRef(UiAssetKind.TEXTURE, "missing", 16, 16);
            assertThrows(IllegalStateException.class, () -> provider.publishCopy(missing, "test", source,
                    COPY_PLAN, RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, 16, 16,
                    UiAssetRef.Sampling.DEFAULT));
            assertEquals(1, source.closes);
            assertSame(previous, resolver.resolveReference(REQUEST));
        }
    }

    @Test void resamplingRequiresDeclaredReadyAssetAndPreservesOtherMetadata() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var otherRequest = new UiProps(Map.of("assetType", "native-art", "asset", "other"));
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 24, 32);
            provider.unavailable("other", FAILED, 8, 8);
            var original = resolver.resolveReference(REQUEST);
            var other = resolver.resolveReference(otherRequest);
            assertThrows(IllegalArgumentException.class, () -> provider.resample("missing",
                    RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, UiAssetRef.Sampling.DEFAULT));
            assertThrows(IllegalStateException.class, () -> provider.resample("original",
                    RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, UiAssetRef.Sampling.DEFAULT));
            assertThrows(IllegalStateException.class, () -> provider.resample("other",
                    RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, UiAssetRef.Sampling.DEFAULT));
            assertSame(original, resolver.resolveReference(REQUEST));
            assertSame(other, resolver.resolveReference(otherRequest));
        }
    }

    @Test void incompatibleResamplingRejectedBeforeAccessingGpu() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 24, 32);
            var previous = resolver.resolveReference(REQUEST);
            assertThrows(IllegalArgumentException.class, () -> provider.resample("original",
                    RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.QUALITY, UiAssetRef.Sampling.NEAREST));
            assertThrows(IllegalArgumentException.class, () -> provider.resample("original",
                    RhiSamplerSpec.CLAMP_LINEAR.withComparison(RhiSamplerSpec.Comparison.LESS),
                    RhiSamplerFallback.Policy.QUALITY, UiAssetRef.Sampling.DEFAULT));
            assertSame(previous, resolver.resolveReference(REQUEST));
        }
    }

    @Test void retiredProviderRejectsResamplingBeforeAccessingGpu() {
        var registry = new UiAssetRegistry();
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            registry.unregister("native-art");
            assertThrows(IllegalStateException.class, () -> provider.resample("original",
                    RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, UiAssetRef.Sampling.DEFAULT));
            assertEquals(ABSENT, new UiAssetResolver(registry).resolveReference(REQUEST).availability());
        }
    }

    private static final RhiTextureCopyPlan COPY_PLAN = RhiTextureCopyPlan.baseOnly(
            new RhiTextureCopyPlan.Region(0, 0, 16, 16));

    @Test void rejectedCopyConsumesSourceBeforeAnyGpuAccessAndKeepsPublication() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var previous = resolver.resolveReference(REQUEST);
            var invalid = new UnreadSource();
            assertThrows(IllegalArgumentException.class, () -> provider.publishCopy(previous, "test", invalid, COPY_PLAN,
                    RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, Float.NaN, 16,
                    UiAssetRef.Sampling.DEFAULT));
            assertEquals(1, invalid.closes);
            assertSame(previous, resolver.resolveReference(REQUEST));

            var incompatible = new UnreadSource();
            assertThrows(IllegalArgumentException.class, () -> provider.publishCopy(previous, "test", incompatible, COPY_PLAN,
                    RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, 16, 16,
                    UiAssetRef.Sampling.NEAREST));
            assertEquals(1, incompatible.closes);
            assertSame(previous, resolver.resolveReference(REQUEST));
        }
    }

    @Test void generatedCopyRejectsPreparedMipPyramidBeforeSourceAccess() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var expected = resolver.resolveReference(REQUEST);
            var pyramid = new RhiTextureCopyPlan(List.of(new RhiTextureCopyPlan.Region(0, 0, 16, 16),
                    new RhiTextureCopyPlan.Region(0, 0, 8, 8)));
            var source = new UnreadSource();
            assertThrows(IllegalArgumentException.class, () -> provider.publishGeneratedCopy(expected, "test",
                    source, pyramid, RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.QUALITY,
                    16, 16, UiAssetRef.Sampling.DEFAULT));
            assertEquals(1, source.closes);
            assertSame(expected, resolver.resolveReference(REQUEST));
            assertTrue(provider.canCompleteLoad(expected));
        }
    }

    @Test void generatedCopyRejectsStaleTokenAndPreservesSourceCleanupFailure() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var first = provider.beginLoad("original", 16, 16);
            var latest = provider.beginRefresh("original", 32, 32);
            var source = new UnreadSource();
            source.closeFailure = new IllegalStateException("source release failed");
            var failure = assertThrows(IllegalStateException.class, () -> provider.publishGeneratedCopy(first,
                    "test", source, COPY_PLAN, RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT,
                    16, 16, UiAssetRef.Sampling.DEFAULT));
            assertArrayEquals(new Throwable[]{source.closeFailure}, failure.getSuppressed());
            assertEquals(1, source.closes);
            assertSame(latest, resolver.resolveReference(REQUEST));
            assertTrue(provider.canCompleteLoad(latest));
        }
    }

    @Test void samplingStatusRequiresExactReadyPublication() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var expected = resolver.resolveReference(REQUEST);
            var fabricatedReady = new UiAssetRef(expected.kind(), expected.id(), 16, 16, READY,
                    expected.generation(), expected.revision(), expected.sampling(), expected.colorEncoding());
            assertNull(provider.samplingStatus(null));
            assertNull(provider.samplingStatus(expected));
            assertNull(provider.samplingStatus(fabricatedReady));
            provider.remove("original");
            assertNull(provider.samplingStatus(fabricatedReady));
            provider.close();
            assertNull(provider.samplingStatus(fabricatedReady));
        }
    }

    @Test void retiredProviderConsumesSourceAndPreservesPrimaryFailure() {
        var registry = new UiAssetRegistry();
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var previous = new UiAssetResolver(registry).resolveReference(REQUEST);
            provider.close();
            var source = new UnreadSource();
            source.closeFailure = new IllegalStateException("source release failed");
            var failure = assertThrows(IllegalStateException.class, () -> provider.publishCopy(previous, "test", source,
                    COPY_PLAN, RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, 16, 16,
                    UiAssetRef.Sampling.DEFAULT));
            assertEquals("Resident asset registration retired", failure.getMessage());
            assertArrayEquals(new Throwable[]{source.closeFailure}, failure.getSuppressed());
            assertEquals(1, source.closes);
            assertEquals(ABSENT, new UiAssetResolver(registry).resolveReference(REQUEST).availability());
        }
    }

    @Test void repeatedLoadSupersedesOlderCompletionWithoutAffectingOtherIds() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var otherRequest = new UiProps(Map.of("assetType", "native-art", "asset", "other"));
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var first = provider.beginLoad("original", 16, 16);
            var other = provider.beginLoad("other", 8, 8);
            var second = provider.beginLoad("original", 16, 16);
            assertTrue(second.revision() > first.revision());
            assertSame(second, resolver.resolveReference(REQUEST));
            assertFalse(provider.failLoad(first));
            var source = new UnreadSource();
            assertThrows(IllegalStateException.class, () -> provider.publishCopy(first, "test", source,
                    COPY_PLAN, RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, 16, 16,
                    UiAssetRef.Sampling.DEFAULT));
            assertEquals(1, source.closes);
            assertThrows(IllegalStateException.class, () -> provider.publish(first, null, 16, 16,
                    UiAssetRef.Sampling.DEFAULT));
            assertSame(second, resolver.resolveReference(REQUEST));
            assertTrue(provider.failLoad(second));
            assertFalse(provider.failLoad(second));
            assertEquals(FAILED, resolver.resolveReference(REQUEST).availability());
            assertSame(other, resolver.resolveReference(otherRequest));
        }
    }

    @Test void equalReferenceFromAnotherRegistryCannotCompleteLoad() {
        try (var a = owner(); var b = owner()) {
            var first = pending(new UiAssetRegistry(), a, UiAssetKind.TEXTURE, 16, 16);
            var second = pending(new UiAssetRegistry(), b, UiAssetKind.TEXTURE, 16, 16);
            var left = first.beginLoad("original", 16, 16);
            var right = second.beginLoad("original", 16, 16);
            assertEquals(left, right);
            assertNotSame(left, right);
            assertFalse(second.failLoad(left));
            var source = new UnreadSource();
            assertThrows(IllegalStateException.class, () -> second.publishCopy(left, "test", source,
                    COPY_PLAN, RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerFallback.Policy.EXACT, 16, 16,
                    UiAssetRef.Sampling.DEFAULT));
            assertEquals(1, source.closes);
            assertTrue(second.failLoad(right));
            assertTrue(first.failLoad(left));
        }
    }

    @Test void removedOrRetiredLoadCannotCompleteLater() {
        var registry = new UiAssetRegistry();
        try (var scope = owner(); var nextScope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var removed = provider.beginLoad("original", 16, 16);
            assertTrue(provider.remove("original"));
            var current = provider.beginLoad("original", 16, 16);
            assertFalse(provider.failLoad(removed));
            registry.unregister("native-art");
            var next = pending(registry, nextScope, UiAssetKind.TEXTURE, 16, 16);
            assertFalse(provider.failLoad(current));
            assertFalse(next.failLoad(current));
            assertEquals(PENDING, new UiAssetResolver(registry).resolveReference(REQUEST).availability());
        }
    }

    @Test void refreshWithoutReadyImageIsANewLoadAndRejectsPriorCompletion() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = owner()) {
            var provider = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var old = resolver.resolveReference(REQUEST);
            var refresh = provider.beginRefresh("original", 24, 32);
            assertSame(refresh, resolver.resolveReference(REQUEST));
            assertEquals(PENDING, refresh.availability());
            assertTrue(refresh.revision() > old.revision());
            assertFalse(provider.canCompleteLoad(old));
            assertTrue(provider.canCompleteLoad(refresh));
            assertTrue(provider.failLoad(refresh));
            assertFalse(provider.canCompleteLoad(refresh));
            assertEquals(FAILED, resolver.resolveReference(REQUEST).availability());
            assertEquals(24f, resolver.resolveReference(REQUEST).intrinsicWidth());
            var retry = provider.beginRefresh("original", 48, 64);
            assertTrue(provider.canCompleteLoad(retry));
            assertSame(retry, resolver.resolveReference(REQUEST));
        }
    }

    @Test void completionPreflightRejectsForeignRemovedAndRetiredAttempts() {
        var registry = new UiAssetRegistry();
        try (var a = owner(); var b = owner()) {
            var first = pending(registry, a, UiAssetKind.TEXTURE, 16, 16);
            var second = pending(new UiAssetRegistry(), b, UiAssetKind.TEXTURE, 16, 16);
            var left = first.beginRefresh("original", 16, 16);
            var right = second.beginRefresh("original", 16, 16);
            assertEquals(left, right);
            assertFalse(first.canCompleteLoad(right));
            assertFalse(first.canCompleteLoad(null));
            assertTrue(first.canCompleteLoad(left));
            first.remove("original");
            assertFalse(first.canCompleteLoad(left));
            var replacement = first.beginRefresh("original", 16, 16);
            assertTrue(first.canCompleteLoad(replacement));
            registry.unregister("native-art");
            assertFalse(first.canCompleteLoad(replacement));
            assertTrue(second.canCompleteLoad(right));
        }
    }

    @Test void registrationRetirementInvokesCleanupOnceBeforeOwnerCloses() {
        var registry = new UiAssetRegistry();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        try (var scope = owner()) {
            UiAssetProvider provider = (props, type, id, width, height) -> null;
            var registration = registry.registerScoped("native-art", UiAssetKind.TEXTURE, scope, provider, () -> {
                assertEquals(ABSENT, new UiAssetResolver(registry).resolveReference(REQUEST).availability());
                calls.incrementAndGet();
            });
            registry.unregister("native-art");
            assertEquals(1, calls.get());
            assertFalse(scope.isClosed());
            registration.close();
            registry.clear();
            var next = registry.registerScoped("native-art", UiAssetKind.TEXTURE, scope, provider,
                    calls::incrementAndGet);
            assertTrue(next.generation() > registration.generation());
            assertEquals(1, calls.get());
        }
        assertEquals(2, calls.get());
    }

    @Test void clearDetachesEverySlotBeforeCleanupAndPreservesFailures() {
        var registry = new UiAssetRegistry();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var firstFailure = new IllegalStateException("first release");
        var secondFailure = new IllegalArgumentException("second release");
        try (var scope = owner()) {
            UiAssetProvider provider = (props, type, id, width, height) -> null;
            var other = new UiProps(Map.of("assetType", "other-art", "asset", "original"));
            Runnable verifyDetached = () -> {
                assertEquals(ABSENT, new UiAssetResolver(registry).resolveReference(REQUEST).availability());
                assertEquals(ABSENT, new UiAssetResolver(registry).resolveReference(other).availability());
                calls.incrementAndGet();
            };
            var a = registry.registerScoped("native-art", UiAssetKind.TEXTURE, scope, provider, () -> {
                verifyDetached.run();
                throw firstFailure;
            });
            var b = registry.registerScoped("other-art", UiAssetKind.TEXTURE, scope, provider, () -> {
                verifyDetached.run();
                throw secondFailure;
            });
            var failure = assertThrows(RuntimeException.class, registry::clear);
            assertTrue(failure == firstFailure || failure == secondFailure);
            assertArrayEquals(new Throwable[]{failure == firstFailure ? secondFailure : firstFailure}, failure.getSuppressed());
            assertEquals(2, calls.get());
            assertFalse(a.isRegistered());
            assertFalse(b.isRegistered());
            assertDoesNotThrow(registry::clear);
            assertThrows(IllegalStateException.class, () -> registry.register("native-art", provider));
        }
        assertEquals(2, calls.get());
    }

    @Test void clearingRegistrySupersedesResidentLoadAndAllowsNewGeneration() {
        var registry = new UiAssetRegistry();
        try (var scope = owner()) {
            var old = pending(registry, scope, UiAssetKind.TEXTURE, 16, 16);
            var token = old.beginLoad("original", 16, 16);
            registry.clear();
            assertFalse(old.canCompleteLoad(token));
            assertFalse(scope.isClosed());
            var next = pending(registry, scope, UiAssetKind.TEXTURE, 32, 32);
            var fresh = new UiAssetResolver(registry).resolveReference(REQUEST);
            assertTrue(fresh.generation() > token.generation());
            old.close();
            assertSame(fresh, new UiAssetResolver(registry).resolveReference(REQUEST));
            assertTrue(next.canCompleteLoad(fresh));
        }
    }

    private static final class UnreadSource implements RhiResidentTexture.SourceBorrow {
        int closes;
        RuntimeException closeFailure;
        @Override public RenderResourceManager resources() { throw new AssertionError("Unexpected source access"); }
        @Override public GpuTextureView view() { throw new AssertionError("Unexpected source view"); }
        @Override public boolean isCurrent() { throw new AssertionError("Unexpected source validation"); }
        @Override public void close() {
            closes++;
            if (closeFailure != null) throw closeFailure;
        }
    }
}
