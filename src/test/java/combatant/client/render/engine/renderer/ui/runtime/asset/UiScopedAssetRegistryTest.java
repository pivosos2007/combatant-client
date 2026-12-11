/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.asset;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Availability.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScopedAssetRegistryTest {
    private static OwnerScope owner() {
        return new OwnerScope(UiScopedAssetRegistryTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static UiProps props(String type) {
        return new UiProps(Map.of("assetType", type, "asset", "combatant:requested"));
    }

    private static UiAssetRef asset(UiAssetRef.Availability availability, long revision) {
        return new UiAssetRef(UiAssetKind.TEXTURE, "combatant:resolved", 24, 32, availability,
                0, revision, UiAssetRef.Sampling.LINEAR, UiAssetRef.ColorEncoding.SRGB);
    }

    @Test void builtInAliasesAndLegacyFallbackRemainCompatible() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        assertEquals(UiAssetKind.GUI_SPRITE, resolver.resolve(props("gui_sprite")).kind());
        assertEquals(UiAssetKind.PLAYER_HEAD, resolver.resolve(props("head")).kind());
        assertEquals(UiAssetKind.MEDIA_ARTWORK, resolver.resolve(props("media")).kind());
        assertEquals(UiAssetKind.SVG, resolver.resolve(props("svg")).kind());
        assertEquals(UiAssetKind.ITEM, resolver.resolve(props("item")).kind());
        assertNull(resolver.resolve(UiProps.EMPTY));
        registry.register("legacy_type", (p, t, i, w, h) -> null);
        assertEquals("combatant:requested", resolver.resolve(props(" LEGACY-TYPE ")).id());
        var ready = UiAssetRef.texture("combatant:legacy", 16, 16);
        registry.register("LEGACY-type", (p, t, i, w, h) -> ready);
        assertSame(ready, resolver.resolve(props("legacy_type")));
        registry.unregister("legacy_type");
        assertEquals("combatant:requested", resolver.resolve(props("legacy_type")).id());
    }

    @Test void scopedStatesDoNotFallBackToTexture() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var value = new AtomicReference<UiAssetRef>();
        try (var scope = owner()) {
            var registration = registry.registerScoped("custom_media", UiAssetKind.TEXTURE, scope,
                    (p, t, i, w, h) -> value.get());
            var request = props("CUSTOM-media");
            assertEquals(ABSENT, resolver.resolveReference(request).availability());
            assertNull(resolver.resolve(request));
            for (var status : new UiAssetRef.Availability[]{PENDING, ABSENT, FAILED, READY}) {
                value.set(asset(status, 7));
                UiAssetRef ref = resolver.resolveReference(request);
                assertEquals(status, ref.availability());
                assertEquals(registration.generation(), ref.generation());
                assertEquals(7L, ref.revision());
                assertEquals(24.0f, ref.intrinsicWidth());
                assertEquals(32.0f, ref.intrinsicHeight());
                assertEquals(UiAssetRef.Sampling.LINEAR, ref.sampling());
                assertEquals(UiAssetRef.ColorEncoding.SRGB, ref.colorEncoding());
                assertEquals(status == READY, resolver.resolve(request) != null);
            }
        }
        assertEquals(ABSENT, resolver.resolveReference(props("custom-media")).availability());
        assertNull(resolver.resolve(props("custom-media")));
    }

    @Test void ownerCloseAndReregistrationRetireTheOldGeneration() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var first = owner();
        var request = props("texture");
        var a = registry.registerScoped("texture", UiAssetKind.TEXTURE, first, (p,t,i,w,h) -> asset(READY, 1));
        var old = resolver.resolve(request);
        first.close();
        assertEquals(ABSENT, resolver.resolveReference(request).availability());
        assertNull(resolver.resolve(request));
        try (var second = owner()) {
            var b = registry.registerScoped("texture", UiAssetKind.TEXTURE, second, (p,t,i,w,h) -> asset(READY, 1));
            assertTrue(b.generation() > a.generation());
            a.close();
            assertEquals(b.generation(), resolver.resolve(request).generation());
            assertEquals(a.generation(), old.generation());
            assertEquals(1L, old.revision());
            registry.clear();
            assertNull(resolver.resolve(request));
            assertEquals(b.generation(), resolver.resolveReference(request).generation());
        }
    }

    @Test void typeReservationsRejectConflictsAndRetainKind() {
        var registry = new UiAssetRegistry();
        UiAssetProvider provider = (p,t,i,w,h) -> asset(READY, 1);
        try (var one = owner(); var two = owner()) {
            registry.register("legacy", provider);
            assertThrows(IllegalStateException.class, () -> registry.registerScoped("legacy", UiAssetKind.TEXTURE, one, provider));
            var token = registry.registerScoped("dynamic_type", UiAssetKind.TEXTURE, one, provider);
            assertThrows(IllegalStateException.class, () -> registry.registerScoped("DYNAMIC-TYPE", UiAssetKind.TEXTURE, two, provider));
            assertThrows(IllegalStateException.class, () -> registry.register("dynamic-type", provider));
            token.close();
            assertThrows(IllegalStateException.class, () -> registry.registerScoped("dynamic-type", UiAssetKind.SVG, two, provider));
            assertThrows(IllegalStateException.class, () -> registry.register("dynamic-type", provider));
            registry.registerScoped("dynamic-type", UiAssetKind.TEXTURE, two, provider);
            registry.unregister("dynamic-type");
            assertEquals(ABSENT, new UiAssetResolver(registry).resolveReference(props("dynamic-type")).availability());
        }
    }

    @Test void inactiveOwnerDoesNotInvokeProvider() {
        var active = new AtomicBoolean(true);
        var calls = new AtomicInteger();
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        try (var scope = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, active::get)) {
            var token = registry.registerScoped("video", UiAssetKind.TEXTURE, scope, (p,t,i,w,h) -> {
                calls.incrementAndGet(); return asset(READY, 4);
            });
            active.set(false);
            assertEquals(ABSENT, resolver.resolveReference(props("video")).availability());
            assertEquals(0, calls.get());
            active.set(true);
            assertEquals(token.generation(), resolver.resolve(props("video")).generation());
            assertEquals(1, calls.get());
        }
    }

    @Test void reentrantRetirementDiscardsResultWithoutCallingReplacement() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var one = owner();
        try (var two = owner()) {
            var calls = new AtomicInteger();
            var first = registry.registerScoped("video", UiAssetKind.TEXTURE, one, (p,t,i,w,h) -> {
                one.close();
                registry.registerScoped("video", UiAssetKind.TEXTURE, two, (a,b,c,d,e) -> {
                    calls.incrementAndGet(); return asset(READY, 2);
                });
                return asset(READY, 1);
            });
            var retired = resolver.resolveReference(props("video"));
            assertEquals(ABSENT, retired.availability());
            assertEquals(first.generation(), retired.generation());
            assertEquals(0, calls.get());
            var ready = resolver.resolve(props("video"));
            assertTrue(ready.generation() > first.generation());
            assertEquals(2L, ready.revision());
            assertEquals(1, calls.get());
        } finally { one.close(); }
    }

    @Test void reentrantActivationCannotDispatchRetiredProvider() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var scope = new AtomicReference<OwnerScope>();
        var calls = new AtomicInteger();
        scope.set(new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> {
            scope.get().close(); return true;
        }));
        registry.registerScoped("video", UiAssetKind.TEXTURE, scope.get(), (p,t,i,w,h) -> {
            calls.incrementAndGet(); return asset(READY, 1);
        });
        assertEquals(ABSENT, resolver.resolveReference(props("video")).availability());
        assertEquals(0, calls.get());
    }

    @Test void invalidProviderMetadataAndFailuresReportThroughOwner() {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var result = new AtomicReference<UiAssetRef>();
        var failures = new AtomicInteger();
        try (var scope = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true,
                (phase, failure) -> { assertEquals("ui.asset.resolve", phase); failures.incrementAndGet(); })) {
            registry.registerScoped("video", UiAssetKind.TEXTURE, scope, (p,t,i,w,h) -> {
                if (result.get() == null) throw new IllegalStateException("test");
                return result.get();
            });
            assertEquals(FAILED, resolver.resolveReference(props("video")).availability());
            result.set(new UiAssetRef(UiAssetKind.SVG, "combatant:wrong", 10, 10));
            assertNull(resolver.resolve(props("video")));
            result.set(UiAssetRef.texture("combatant:wrong", Float.NaN, 10));
            assertEquals(FAILED, resolver.resolveReference(props("video")).availability());
            result.set(new UiAssetRef(UiAssetKind.TEXTURE, "combatant:stale", 10, 10, READY, 999, 1,
                    UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED));
            assertEquals(FAILED, resolver.resolveReference(props("video")).availability());
            result.set(UiAssetRef.texture("", 10, 10));
            assertEquals(FAILED, resolver.resolveReference(props("video")).availability());
            assertEquals(5, failures.get());
        }
    }

    @Test void invalidIntrinsicDimensionsUseFiniteFallback() {
        var resolver = new UiAssetResolver();
        var ref = resolver.resolve(new UiProps(Map.of("id", "combatant:icon", "intrinsicWidth", "NaN", "intrinsicHeight", -5)));
        assertEquals(16.0f, ref.intrinsicWidth());
        assertEquals(16.0f, ref.intrinsicHeight());
        ref = resolver.resolve(new UiProps(Map.of("id", "combatant:icon", "intrinsicWidth", "24", "intrinsicHeight", 0)));
        assertEquals(24.0f, ref.intrinsicWidth());
        assertEquals(0.0f, ref.intrinsicHeight());
    }

    @Test void boundedReservationsAllowReusingRetiredNames() {
        var registry = new UiAssetRegistry();
        try (var scope = owner()) {
            for (int i = 0; i < 256; i++) {
                registry.registerScoped("type-" + i, UiAssetKind.TEXTURE, scope, (p,t,id,w,h) -> asset(READY, 1)).close();
            }
            registry.clear();
            assertThrows(IllegalStateException.class, () -> registry.registerScoped("extra", UiAssetKind.TEXTURE, scope,
                    (p,t,i,w,h) -> asset(READY, 1)));
            registry.registerScoped("type-0", UiAssetKind.TEXTURE, scope, (p,t,i,w,h) -> asset(READY, 2));
            assertEquals(2L, new UiAssetResolver(registry).resolve(props("type-0")).revision());
        }
    }

    @Test void registryIsOwnerThreadConfined() throws InterruptedException {
        var registry = new UiAssetRegistry();
        var error = new AtomicReference<Throwable>();
        Thread other = new Thread(() -> {
            try {
                registry.resolve(props("texture"), "texture", "combatant:icon", 16, 16);
            } catch (Throwable ex) { error.set(ex); }
        });
        other.start();
        other.join();
        assertTrue(error.get() instanceof IllegalStateException);
    }
}
