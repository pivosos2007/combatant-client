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
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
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
