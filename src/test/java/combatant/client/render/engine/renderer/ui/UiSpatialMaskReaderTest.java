/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiSpatialMaskReaderTest {
    private static final ViewportContext VIEWPORT = new ViewportContext(640, 360, 2f, 320f, 180f, 2f,
            ViewportContext.ProjectionMode.SCALED, new Matrix4f());

    @Test
    void maskReaderReusesAndClearsAllReferences() {
        GpuTextureView source = view();
        GpuTextureView first = view();
        GpuTextureView second = view();
        GpuSampler sampler = sampler();

        var reader = UiSpatialLayers.acquireMaskReader(source, first, second, sampler);
        assertSame(source, reader.source);
        assertSame(first, reader.first);
        assertSame(second, reader.second);
        assertSame(sampler, reader.sampler);
        assertFalse(reader.hasPrevious);
        assertNull(reader.result);

        reader.result = second;
        reader.hasPrevious = true;
        UiSpatialLayers.releaseMaskReader(reader);
        assertFalse(reader.retainsReferences());
        assertNull(reader.result);
        assertFalse(reader.hasPrevious);

        var reused = UiSpatialLayers.acquireMaskReader(second, source, first, sampler);
        assertSame(reader, reused);
        assertSame(second, reused.source);
        assertSame(source, reused.first);
        assertSame(first, reused.second);
        assertSame(sampler, reused.sampler);
        assertFalse(reused.hasPrevious);
        assertNull(reused.result);
        UiSpatialLayers.releaseMaskReader(reused);
        assertFalse(reused.retainsReferences());
    }

    @Test
    void identityLayerReturnsSourceWithoutPopulatingMaskCache() {
        GpuTextureView source = view();
        GpuTextureView first = view();
        GpuTextureView second = view();
        GpuSampler sampler = sampler();
        var effect = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(0f, 0f), 0f, 0f, 0xff112233, 1f);
        var plan = new UiSpatialLayerPlan();
        plan.resolve(160, 90, VIEWPORT, List.of(effect));
        assertTrue(plan.supportIdentity(0));

        var reader = UiSpatialLayers.acquireMaskReader(source, first, second, sampler);
        try {
            assertSame(source, reader.read(plan, 0));
            assertNull(reader.result);
            assertFalse(reader.hasPrevious);
        } finally {
            UiSpatialLayers.releaseMaskReader(reader);
        }
        assertFalse(reader.retainsReferences());
    }

    private static GpuTextureView view() {
        GpuTexture texture = (GpuTexture) Proxy.newProxyInstance(GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getFormat" -> GpuFormat.RGBA8_UNORM;
                    case "isClosed" -> false;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return (GpuTextureView) Proxy.newProxyInstance(GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "texture" -> texture;
                    case "isClosed" -> false;
                    case "baseMipLevel" -> 0;
                    case "getWidth" -> 320;
                    case "getHeight" -> 180;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static GpuSampler sampler() {
        return (GpuSampler) Proxy.newProxyInstance(GpuSampler.class.getClassLoader(),
                new Class<?>[]{GpuSampler.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == int.class) return 0;
                    return null;
                });
    }
}
