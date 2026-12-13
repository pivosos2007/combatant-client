/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiNativeTablePaintTest {
    @Test void combinedStorageChecksHighestBindingAndTotalCount() {
        AdvancedShaderBackend backend = (AdvancedShaderBackend) Proxy.newProxyInstance(
                AdvancedShaderBackend.class.getClassLoader(), new Class<?>[]{AdvancedShaderBackend.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("supportsFragmentStorageTables")) throw new AssertionError(method);
                    return (int) args[0] <= 8 && (int) args[1] <= 2;
                });
        assertTrue(UiNativeTablePaint.supportsStorageCombination(backend, false, false, false));
        assertTrue(UiNativeTablePaint.supportsStorageCombination(backend, true, true, false));
        assertTrue(UiNativeTablePaint.supportsStorageCombination(backend, true, false, true));
        assertTrue(UiNativeTablePaint.supportsStorageCombination(backend, false, true, true));
        assertFalse(UiNativeTablePaint.supportsStorageCombination(backend, true, true, true));
    }

    @Test void fourTableCompositionChecksHighestBindingAndTotalCount() {
        AdvancedShaderBackend backend = (AdvancedShaderBackend) Proxy.newProxyInstance(
                AdvancedShaderBackend.class.getClassLoader(), new Class<?>[]{AdvancedShaderBackend.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("supportsFragmentStorageTables")) throw new AssertionError(method);
                    return (int) args[0] <= 6 && (int) args[1] <= 3;
                });
        assertTrue(UiNativeTablePaint.supportsStorageCombination(backend, true, true, true, false));
        assertFalse(UiNativeTablePaint.supportsStorageCombination(backend, true, true, true, true));
        assertFalse(UiNativeTablePaint.supportsStorageCombination(backend, false, false, false, true));
    }

    @Test void composedDescriptorsKeepFourTableSlotsIndependent() {
        var key = new combatant.client.render.engine.ui.material.UiMaterialRegistry.Key<>(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("combatant", "material/shader/tint-band"),
                combatant.client.render.engine.ui.material.UiShaderMaterialSpec.class);
        var material = combatant.client.render.engine.ui.material.UiMaterialCatalog.registry().instantiate(key, java.util.Map.of());
        var changed = material.with(java.util.Map.of("intensity", .2f));
        var shaders = new java.util.HashSet<net.minecraft.resources.Identifier>();
        for (int clip = 0; clip < 3; clip++) for (int response = 0; response < 3; response++) {
            for (boolean paint : new boolean[]{false, true}) for (boolean storage : new boolean[]{false, true}) {
                var d = UiNativeTablePaint.descriptor(clip, paint, response, material.value(), true, storage);
                assertTrue(shaders.add(d.fragmentShader()));
                assertEquals(d, UiNativeTablePaint.descriptor(clip, paint, response, changed.value(), true, storage));
                assertEquals(paint ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE, d.resources().slot(4).kind());
                assertEquals(storage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE, d.resources().slot(6).kind());
                assertEquals(ShaderResourceKind.UNIFORM_BUFFER, d.resources().slot(7).kind());
                assertEquals(clip == 0, d.resources().slot(2) == null);
                assertEquals(response == 0, d.resources().slot(8) == null);
                var single = UiNativeTablePaint.descriptor(clip, paint, response, material.value());
                assertNull(single.resources().slot(6));
                assertNotEquals(single.fragmentShader(), d.fragmentShader());
            }
        }
        assertEquals(36, shaders.size());
    }

    @Test void shaderMaterialUsesSameTableSlotsAndValueIndependentPipelineKey() {
        var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("combatant", "material/shader/tint-band");
        var key = new combatant.client.render.engine.ui.material.UiMaterialRegistry.Key<>(id,
                combatant.client.render.engine.ui.material.UiShaderMaterialSpec.class);
        var original = combatant.client.render.engine.ui.material.UiMaterialCatalog.registry().instantiate(key, java.util.Map.of());
        var changed = original.with(java.util.Map.of("intensity", .1f));
        for (int clip = 0; clip < 3; clip++) for (boolean storage : new boolean[]{false, true}) {
            for (int response = 0; response < 3; response++) {
                var gradient = UiNativeTablePaint.descriptor(clip, storage, response);
                var material = UiNativeTablePaint.descriptor(clip, storage, response, original.value());
                assertEquals(gradient.resources(), material.resources());
                assertEquals(gradient.vertexLayout(), material.vertexLayout());
                assertEquals(gradient.blendMode(), material.blendMode());
                assertNotEquals(gradient.fragmentShader(), material.fragmentShader());
                assertEquals(material, UiNativeTablePaint.descriptor(clip, storage, response, changed.value()));
            }
        }
    }

    @Test void tableAndClipTransportsAreIndependent() {
        for (int clip = 0; clip < 3; clip++) for (boolean storage : new boolean[]{false,true}) {
            var descriptor = UiNativeTablePaint.descriptor(clip, storage);
            var slots = descriptor.resources();
            assertNotNull(slots.slot(0));
            assertEquals(clip == 0, slots.slot(2) == null);
            assertEquals(clip != 2, slots.slot(3) == null);
            assertEquals(ShaderResourceKind.UNIFORM_BUFFER, slots.slot(5).kind());
            assertEquals(storage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE,
                    slots.slot(4).kind());
            assertSame(descriptor, UiNativeTablePaint.descriptor(clip, storage));
            for (int response = 1; response <= 2; response++) {
                var specialized = UiNativeTablePaint.descriptor(clip, storage, response);
                assertSame(specialized, UiNativeTablePaint.descriptor(clip, storage, response));
                assertEquals(descriptor.vertexLayout(), specialized.vertexLayout());
                assertEquals(descriptor.blendMode(), specialized.blendMode());
                assertEquals(descriptor.resources().slot(4), specialized.resources().slot(4));
                assertEquals(descriptor.resources().slot(5), specialized.resources().slot(5));
                assertEquals(response == 2 ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE,
                        specialized.resources().slot(8).kind());
                assertEquals(ShaderResourceKind.UNIFORM_BUFFER, specialized.resources().slot(9).kind());
            }
        }
    }

    @Test void sampledAdmissionCountsFallbackTablesAlongsideMaterialTextures() {
        var backend = (AdvancedShaderBackend) Proxy.newProxyInstance(AdvancedShaderBackend.class.getClassLoader(),
                new Class<?>[]{AdvancedShaderBackend.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("supportsFragmentSampledTextures")) throw new AssertionError(method);
                    return (int) args[0] <= 11 && (int) args[1] <= 2;
                });
        var slot = combatant.client.render.engine.rhi.shader.StorageAccess.READ_ONLY;
        var texture = new combatant.client.render.engine.rhi.shader.ShaderResourceSlot(10, ShaderResourceKind.SAMPLED_TEXTURE, slot);
        var clip = new combatant.client.render.engine.rhi.shader.ShaderResourceSlot(2, ShaderResourceKind.SAMPLED_TEXTURE, slot);
        var response = new combatant.client.render.engine.rhi.shader.ShaderResourceSlot(8, ShaderResourceKind.SAMPLED_TEXTURE, slot);
        var storage = new combatant.client.render.engine.rhi.shader.ShaderResourceSlot(8, ShaderResourceKind.STORAGE_BUFFER, slot);
        var high = new combatant.client.render.engine.rhi.shader.ShaderResourceSlot(12, ShaderResourceKind.SAMPLED_TEXTURE, slot);
        assertTrue(UiNativeTablePaint.supportsSampledCombination(backend,
                new combatant.client.render.engine.rhi.shader.ShaderResourceLayout(java.util.List.of(texture, clip, storage))));
        assertFalse(UiNativeTablePaint.supportsSampledCombination(backend,
                new combatant.client.render.engine.rhi.shader.ShaderResourceLayout(java.util.List.of(texture, clip, response))));
        assertFalse(UiNativeTablePaint.supportsSampledCombination(backend,
                new combatant.client.render.engine.rhi.shader.ShaderResourceLayout(java.util.List.of(high))));
    }


    @Test void texturedMaterialDescriptorsKeepResourceIdentityOutOfPipelineKey() {
        var registry = new combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry();
        var access = new combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess() {
            public combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry registry() { return registry; }
            public Lease acquire(combatant.client.render.engine.renderer.ui.runtime.core.UiProps request,
                    combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef expected,
                    combatant.client.render.engine.rhi.resource.RenderResourceManager resources) {
                throw new AssertionError("Descriptor construction must not acquire a texture");
            }
        };
        var ref = new combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef(
                combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind.TEXTURE, "test", 8, 8,
                combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Availability.READY, 1, 1,
                combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Sampling.DEFAULT,
                combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.ColorEncoding.UNSPECIFIED);
        var first = new combatant.client.render.engine.ui.material.UiMaterialTextureInput(access, ref,
                java.util.Map.of("assetType", "test", "asset", "original"));
        var second = new combatant.client.render.engine.ui.material.UiMaterialTextureInput(access, ref,
                java.util.Map.of("assetType", "test", "asset", "other"));
        var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("test", "textured");
        var resource = net.minecraft.resources.Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/texture_tint.glsl");
        var def = combatant.client.render.engine.ui.material.UiShaderMaterialSpec.definition(id, resource,
                java.util.List.of(new combatant.client.render.engine.ui.material.UiShaderMaterialSpec.Scalar("intensity",
                        combatant.client.render.engine.ui.material.UiMaterialRegistry.Unit.FRACTION, 0f, 1f, .5f)),
                java.util.List.of(new combatant.client.render.engine.ui.material.UiShaderMaterialSpec.Texture("pattern", first)));
        var original = def.instantiate(java.util.Map.of());
        var changed = original.with(java.util.Map.of("pattern", second));
        var descriptor = UiNativeTablePaint.descriptor(2, false, 1, original.value(), true, false);
        assertEquals(ShaderResourceKind.SAMPLED_TEXTURE, descriptor.resources().slot(10).kind());
        assertEquals(5, descriptor.resources().count(ShaderResourceKind.SAMPLED_TEXTURE));
        assertEquals(descriptor, UiNativeTablePaint.descriptor(2, false, 1, changed.value(), true, false));
        var pure = UiNativeTablePaint.descriptor(0, true, 0, original.value());
        assertEquals(ShaderResourceKind.SAMPLED_TEXTURE, pure.resources().slot(10).kind());
        assertNull(pure.resources().slot(6));
    }

}
