/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.mixininterface.IVulkanCommandEncoderAccess;
import combatant.client.render.engine.rhi.resource.NativeMeshPipelineCache;
import combatant.client.render.engine.rhi.shader.AdvancedCullMode;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.shader.CombatantShaderSources;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicInteger;

import static combatant.client.render.engine.renderer.ui.UiNativeClip.Family.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiNativeSurfaceEffectsTest {
    @Test
    void mojangRenderPassActiveGuardTracksEncoderState() {
        var active = (IVulkanCommandEncoderAccess) Proxy.newProxyInstance(
                IVulkanCommandEncoderAccess.class.getClassLoader(),
                new Class<?>[]{IVulkanCommandEncoderAccess.class},
                (proxy, method, args) -> method.getName().equals("combatant$renderPassActive"));
        var inactive = (IVulkanCommandEncoderAccess) Proxy.newProxyInstance(
                IVulkanCommandEncoderAccess.class.getClassLoader(),
                new Class<?>[]{IVulkanCommandEncoderAccess.class},
                (proxy, method, args) -> false);
        assertTrue(UiNativeClip.isMojangRenderPassActive(active));
        assertFalse(UiNativeClip.isMojangRenderPassActive(inactive));
        assertFalse(UiNativeClip.isMojangRenderPassActive(new Object()));
        assertFalse(UiNativeClip.isMojangRenderPassActive(null));
    }

    @Test
    void allNativeClipFamiliesDisableBackFaceCulling() {
        for (var family : UiNativeClip.Family.values()) {
            assertEquals(AdvancedCullMode.NONE, family.storage.cullMode(),
                    family.name() + " storage descriptor must disable culling");
            assertEquals(AdvancedCullMode.NONE, family.sampled.cullMode(),
                    family.name() + " sampled descriptor must disable culling");
        }
    }

    @Test
    void onlyExplicitColorContractsAcquireResponseDescriptors() {
        var color = EnumSet.of(TEXTURED, COLORED, BITMAP_TEXT, MASK_TEXT, MSDF_TEXT, OUTLINE_TEXT);
        var fragColor = EnumSet.of(ROUNDED, TEXTURED_SHAPE, SHAPE, PATH, PRIMITIVE, MATERIAL_PRIMITIVE,
                MATERIAL_TEXTURED_PRIMITIVE);
        for (var family : UiNativeClip.Family.values()) {
            var output = family == PREMULTIPLIED_TEXTURE ? CombatantShaderSources.SurfaceOutput.PREMULTIPLIED_COLOR
                    : family == ROUNDED_GLOW ? CombatantShaderSources.SurfaceOutput.ALPHA_ADDITIVE_FRAG_COLOR
                    : color.contains(family) ? CombatantShaderSources.SurfaceOutput.COLOR
                    : fragColor.contains(family) ? CombatantShaderSources.SurfaceOutput.FRAG_COLOR : null;
            assertEquals(output, family.surfaceOutput(), family.name());
            var variants = family.effectVariants();
            if (output == null) {
                assertNull(variants, family.name());
                continue;
            }
            for (boolean storage : new boolean[]{true, false}) {
                var plain = storage ? family.storage : family.sampled;
                for (boolean responseStorage : new boolean[]{true, false}) {
                    var effect = variants.descriptor(storage, responseStorage);
                    assertSame(effect, variants.descriptor(storage, responseStorage));
                    assertEquals(responseStorage
                            ? CombatantShaderSources.nativeStorageSurfaceEffectVariantId(plain.fragmentShader(), output)
                            : CombatantShaderSources.surfaceEffectVariantId(plain.fragmentShader(), output), effect.fragmentShader());
                    assertEquals(plain.vertexShader(), effect.vertexShader());
                    assertEquals(plain.vertexLayout(), effect.vertexLayout());
                    assertEquals(plain.blendMode(), effect.blendMode());
                    assertEquals(plain.depthMode(), effect.depthMode());
                    assertEquals(plain.cullMode(), effect.cullMode());
                    assertEquals(plain.colorFormats(), effect.colorFormats());
                    assertEquals(plain.samples(), effect.samples());
                    assertNull(plain.resources().slot(8));
                    assertNull(plain.resources().slot(9));
                    assertEquals(responseStorage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE,
                            effect.resources().slot(8).kind());
                    assertEquals(ShaderResourceKind.UNIFORM_BUFFER, effect.resources().slot(9).kind());
                    assertEquals(plain.resources().slots().size() + 2, effect.resources().slots().size());
                    for (var slot : plain.resources().slots()) assertEquals(slot, effect.resources().slot(slot.binding()));
                }
            }
        }
    }

    @Test
    void incompatibleBlendOrOccupiedSlotCannotAcquireResponse() {
        var output = CombatantShaderSources.SurfaceOutput.COLOR;
        assertThrows(IllegalArgumentException.class, () -> UiNativeSurfaceEffects.specialize(PREMULTIPLIED_TEXTURE.storage, output, true));
        var premultiplied = CombatantShaderSources.SurfaceOutput.PREMULTIPLIED_COLOR;
        assertThrows(IllegalArgumentException.class, () -> UiNativeSurfaceEffects.specialize(TEXTURED.storage, premultiplied, true));
        assertThrows(IllegalArgumentException.class, () -> UiNativeSurfaceEffects.specialize(ROUNDED_GLOW.storage, premultiplied, true));
        assertThrows(IllegalArgumentException.class, () -> UiNativeSurfaceEffects.specialize(ROUNDED_GLOW.storage, output, true));
        var additive = CombatantShaderSources.SurfaceOutput.ALPHA_ADDITIVE_FRAG_COLOR;
        assertThrows(IllegalArgumentException.class, () -> UiNativeSurfaceEffects.specialize(ROUNDED.storage, additive, true));
        assertThrows(IllegalArgumentException.class, () -> UiNativeSurfaceEffects.specialize(PREMULTIPLIED_TEXTURE.storage, additive, true));
        assertThrows(IllegalArgumentException.class, () -> UiNativeSurfaceEffects.specialize(GLASS.storage, output, true));
    }

    @Test
    void onlyExplicitUnsupportedPipelinesAreCachedAsFallback() {
        var attempts = new AtomicInteger();
        var backend = failingBackend(attempts, new UnsupportedOperationException("fragment storage unavailable"));
        var cache = new NativeMeshPipelineCache();
        assertNull(cache.acquire(backend, TEXTURED.storage));
        assertNull(cache.acquire(backend, TEXTURED.storage));
        assertEquals(1, attempts.get(), "Unsupported descriptor must not compile again");

        attempts.set(0);
        var failure = new IllegalStateException("shader compilation failed");
        var broken = failingBackend(attempts, failure);
        var brokenCache = new NativeMeshPipelineCache();
        assertSame(failure, assertThrows(IllegalStateException.class, () -> brokenCache.acquire(broken, TEXTURED.storage)));
        assertSame(failure, assertThrows(IllegalStateException.class, () -> brokenCache.acquire(broken, TEXTURED.storage)));
        assertEquals(2, attempts.get(), "Real failures must never be cached as unsupported");
    }

    private static AdvancedShaderBackend failingBackend(AtomicInteger attempts, RuntimeException failure) {
        return (AdvancedShaderBackend) Proxy.newProxyInstance(AdvancedShaderBackend.class.getClassLoader(),
                new Class<?>[]{AdvancedShaderBackend.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("createMeshPipeline"))
                        throw new AssertionError("Unexpected backend call: " + method.getName());
                    attempts.incrementAndGet();
                    throw failure;
                });
    }
}
