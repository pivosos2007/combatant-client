/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.ui.material.UiSurfaceMaterials;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import combatant.client.runtime.OwnerScope;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class UiRetainedMaterialTest {
    @Test
    void untexturedValuePreservesInstanceAndChecksDocumentAndOwnerPolicy() {
        var registry = new UiAssetRegistry();
        var definition = UiSurfaceMaterials.GRAPHITE;
        var current = new AtomicReference<>(definition);
        var allowed = new AtomicBoolean(true);
        var admission = new UiMaterialContract.Admission<>(definition, current::get, inputs -> allowed.get());
        var instance = admission.instantiate(Map.of("roughness", .25f));
        var binding = new UiRetainedMaterial<>(registry, admission, instance);
        assertSame(instance.value(), binding.resolve(registry, null));
        assertNull(binding.resolve(new UiAssetRegistry(), null));
        allowed.set(false);
        assertNull(binding.resolve(registry, null));
        allowed.set(true);
        current.set(null);
        assertNull(binding.resolve(registry, null));
    }

    @Test
    void foreignInstanceRejectedAtPublication() {
        var definition = UiSurfaceMaterials.GRAPHITE;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> true);
        assertThrows(IllegalArgumentException.class, () -> new UiRetainedMaterial<>(new UiAssetRegistry(),
                admission, UiSurfaceMaterials.CERAMIC.instantiate(Map.of())));
    }

    @Test
    void deferredTextureResolvesOnlyThroughCurrentDocumentAndNeverAcquiresAtMetadataBoundary() {
        var registry = new UiAssetRegistry();
        var access = new Access(registry);
        var deferred = UiMaterialTextureInput.deferred(Map.of("assetType", "test", "asset", "test:icon"));
        var definition = shader(deferred);
        var current = new AtomicReference<>(definition);
        var admission = new UiMaterialContract.Admission<>(definition, current::get, inputs -> true);
        var instance = admission.instantiate(Map.of());
        var binding = new UiRetainedMaterial<>(registry, admission, instance);
        var ref = new UiAssetRef(UiAssetKind.TEXTURE, "test:icon", 16, 16, UiAssetRef.Availability.READY,
                1L, 2L, UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
        registry.register("test", (props, type, id, w, h) -> ref);
        assertNull(binding.resolve(registry, new Access(new UiAssetRegistry())));
        assertNull(binding.resolve(registry, null));
        var resolved = assertInstanceOf(UiShaderMaterialSpec.class, binding.resolve(registry, access));
        assertTrue(resolved.texturesBound());
        assertSame(access, resolved.textures().getFirst().access());
        assertEquals(ref, resolved.textures().getFirst().expected());
        assertFalse(instance.value().texturesBound());
        registry.register("test", (props, type, id, w, h) -> {
            current.set(null);
            return ref;
        });
        assertNull(binding.resolve(registry, access));
    }

    @Test
    void deferredResourceGrantAllowsContentRefreshButNeverReplacementRegistration() {
        var registry = new UiAssetRegistry();
        var input = UiMaterialTextureInput.deferred(Map.of("assetType", "test", "asset", "test:icon"));
        var definition = shader(input);
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> true);
        var instance = admission.instantiate(Map.of());
        var access = new UiScopedAssetTextureAccess(registry);
        var calls = new AtomicInteger();
        var replacementCalls = new AtomicInteger();
        var available = new AtomicReference<>(reference(1L, UiAssetRef.Availability.PENDING));
        try (var first = new OwnerScope(String.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var second = new OwnerScope(Long.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            assertThrows(IllegalArgumentException.class, () -> UiRetainedMaterial.ResourceGrants.capture(registry, admission));
            var original = registry.registerScoped("test", UiAssetKind.TEXTURE, first,
                    provider(calls, available::get));
            var grants = UiRetainedMaterial.ResourceGrants.capture(registry, admission);
            var retained = new UiRetainedMaterial<>(registry, admission, instance, grants);
            assertTrue(retained.admitsPublication(registry));
            assertEquals(0, calls.get());
            assertNull(retained.resolve(registry, access)); // pending content is not a GPU binding
            assertEquals(1, calls.get());
            available.set(reference(2L, UiAssetRef.Availability.READY));
            var bound = assertInstanceOf(UiShaderMaterialSpec.class, retained.resolve(registry, access));
            assertEquals(original.generation(), bound.textures().getFirst().expected().generation());
            assertEquals(2L, bound.textures().getFirst().expected().revision());
            available.set(reference(3L, UiAssetRef.Availability.READY));
            var updated = assertInstanceOf(UiShaderMaterialSpec.class, retained.resolve(registry, access));
            assertEquals(3L, updated.textures().getFirst().expected().revision());
            assertEquals(2L, bound.textures().getFirst().expected().revision());
            assertTrue(retained.admitsPublication(registry));
            assertNull(retained.resolve(registry, new Access(registry))); // strict route cannot bypass scoped acquisition
            original.close();
            var replacement = registry.registerScoped("test", UiAssetKind.TEXTURE, second,
                    provider(replacementCalls, () -> reference(1L, UiAssetRef.Availability.READY)));
            assertFalse(grants.isCurrent());
            assertFalse(retained.admitsPublication(registry));
            assertNull(retained.resolve(registry, access));
            assertEquals(0, replacementCalls.get());
            assertThrows(IllegalArgumentException.class,
                    () -> new UiRetainedMaterial<>(registry, admission, instance, grants));
            var fresh = new UiRetainedMaterial<>(registry, admission, instance,
                    UiRetainedMaterial.ResourceGrants.capture(registry, admission));
            assertEquals(0, replacementCalls.get());
            var rebound = assertInstanceOf(UiShaderMaterialSpec.class, fresh.resolve(registry, access));
            assertEquals(replacement.generation(), rebound.textures().getFirst().expected().generation());
            assertEquals(1, replacementCalls.get());
            registry.clear();
            assertFalse(fresh.admitsPublication(registry));
            assertNull(fresh.resolve(registry, access));
        }
    }

    @Test
    void earlierTextureMetadataCannotResolveReplacementOfLaterGrantedInput() {
        var registry = new UiAssetRegistry();
        var firstInput = UiMaterialTextureInput.deferred(Map.of("assetType", "first", "asset", "test:icon"));
        var secondInput = UiMaterialTextureInput.deferred(Map.of("assetType", "second", "asset", "test:icon"));
        var definition = UiShaderMaterialSpec.definition(Identifier.fromNamespaceAndPath("test", "two_textures"),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/retained_test.glsl"),
                List.of(), List.of(new UiShaderMaterialSpec.Texture("image", firstInput),
                        new UiShaderMaterialSpec.Texture("detail", secondInput)));
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> true);
        var firstCalls = new AtomicInteger();
        var secondCalls = new AtomicInteger();
        var replacementCalls = new AtomicInteger();
        try (var first = new OwnerScope(String.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var second = new OwnerScope(Long.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var replacement = new OwnerScope(Integer.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var oldSecond = registry.registerScoped("second", UiAssetKind.TEXTURE, second,
                    provider(secondCalls, () -> reference(1L, UiAssetRef.Availability.READY)));
            registry.registerScoped("first", UiAssetKind.TEXTURE, first, provider(firstCalls, () -> {
                oldSecond.close();
                registry.registerScoped("second", UiAssetKind.TEXTURE, replacement,
                        provider(replacementCalls, () -> reference(2L, UiAssetRef.Availability.READY)));
                return reference(1L, UiAssetRef.Availability.READY);
            }));
            var grants = UiRetainedMaterial.ResourceGrants.capture(registry, admission);
            var instance = admission.instantiate(Map.of());
            var retained = new UiRetainedMaterial<>(registry, admission, instance, grants);
            // A native factory/override cannot trade the exact default request for a different one.
            var changed = instance.with(Map.of("detail", firstInput));
            assertThrows(IllegalArgumentException.class,
                    () -> new UiRetainedMaterial<>(registry, admission, changed, grants));
            assertEquals(0, firstCalls.get());
            assertNull(retained.resolve(registry, new UiScopedAssetTextureAccess(registry)));
            assertEquals(1, firstCalls.get());
            assertEquals(0, secondCalls.get());
            assertEquals(0, replacementCalls.get());
            assertFalse(retained.admitsPublication(registry));
        }
    }

    private static UiAssetRef reference(long revision, UiAssetRef.Availability availability) {
        return new UiAssetRef(UiAssetKind.TEXTURE, "test:icon", 16, 16, availability,
                0L, revision, UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    private static UiScopedAssetTextureAccess.Provider provider(AtomicInteger calls, Supplier<UiAssetRef> ref) {
        return new UiScopedAssetTextureAccess.Provider() {
            @Override public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
                calls.incrementAndGet();
                assertEquals("test:icon", id);
                return ref.get();
            }

            @Override public UiAssetTextureAccess.Lease acquire(UiProps request, UiAssetRef expected,
                    RenderResourceManager resources) {
                throw new AssertionError("Owner admission and metadata binding cannot acquire a GPU lease");
            }
        };
    }

    @Test
    void boundTexturesCannotBecomeRetainedPublicationState() {
        var registry = new UiAssetRegistry();
        var ref = new UiAssetRef(UiAssetKind.TEXTURE, "test:icon", 16, 16, UiAssetRef.Availability.READY,
                1L, 2L, UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
        var input = new UiMaterialTextureInput(new Access(registry), ref, Map.of("assetType", "test", "asset", "test:icon"));
        var definition = shader(input);
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> true);
        assertThrows(IllegalArgumentException.class, () -> new UiRetainedMaterial<>(registry, admission,
                admission.instantiate(Map.of())));
    }

    @Test
    void explicitBackdropDoesNotEnterRetainedContentPath() {
        var definition = new UiMaterialContract.Definition<>(
                new UiMaterialContract.Key<>(Identifier.fromNamespaceAndPath("test", "backdrop"), UiSurfaceMaterialSpec.class),
                UiSurfaceMaterials.GRAPHITE.defaults(), List.of(), value -> UiMaterialContract.Inputs.BACKDROP);
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> true);
        assertThrows(IllegalArgumentException.class, () -> new UiRetainedMaterial<>(new UiAssetRegistry(),
                admission, admission.instantiate(Map.of())));
    }

    @Test
    void onlyAdmittedGeometryRoutesAndNoLegacyMaterialMode() {
        assertTrue(UiRetainedMaterial.supportsRoute(UiProps.EMPTY, true, false, false));
        assertTrue(UiRetainedMaterial.supportsRoute(UiProps.EMPTY, false, true, false));
        assertTrue(UiRetainedMaterial.supportsRoute(UiProps.EMPTY, false, false, true));
        assertFalse(UiRetainedMaterial.supportsRoute(UiProps.EMPTY, false, false, false));
        assertFalse(UiRetainedMaterial.supportsRoute(UiProps.of("materialMode", "ice"), true, false, false));
    }

    private static UiMaterialContract.Definition<UiShaderMaterialSpec> shader(UiMaterialTextureInput input) {
        return UiShaderMaterialSpec.definition(Identifier.fromNamespaceAndPath("test", "retained_material"),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/retained_test.glsl"),
                List.of(), List.of(new UiShaderMaterialSpec.Texture("image", input)));
    }

    private record Access(UiAssetRegistry registry) implements UiAssetTextureAccess {
        @Override public Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources) {
            throw new AssertionError("Recording-time metadata binding must not acquire a GPU lease");
        }
    }
}
