/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuSampler;
import combatant.client.render.engine.ui.effect.UiBloom;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiMultiscalePassSinkTest {
    @Test
    void contentBlurAxisPassReusesOneSinkAndClearsReferences() {
        GpuSampler firstSampler = sampler();
        GpuSampler secondSampler = sampler();

        var first = UiContentBlurPass.acquireMultiscalePass(firstSampler, true, true);
        assertSame(firstSampler, first.sampler);
        assertTrue(first.vertical);
        assertTrue(first.clampEdges);
        UiContentBlurPass.releaseMultiscalePass(first);
        assertNull(first.sampler);
        assertFalse(first.vertical);
        assertFalse(first.clampEdges);

        var second = UiContentBlurPass.acquireMultiscalePass(secondSampler, false, false);
        assertSame(first, second);
        assertSame(secondSampler, second.sampler);
        assertFalse(second.vertical);
        assertFalse(second.clampEdges);
        UiContentBlurPass.releaseMultiscalePass(second);
        assertNull(second.sampler);
    }

    @Test
    void coverageMaskMultiscalePassReusesOneSinkAndClearsReferences() {
        GpuSampler firstSampler = sampler();
        GpuSampler secondSampler = sampler();

        var first = UiCoverageMask.acquireMultiscalePass(firstSampler, true);
        assertSame(firstSampler, first.sampler);
        assertTrue(first.vertical);
        UiCoverageMask.releaseMultiscalePass(first);
        assertNull(first.sampler);
        assertFalse(first.vertical);

        var second = UiCoverageMask.acquireMultiscalePass(secondSampler, false);
        assertSame(first, second);
        assertSame(secondSampler, second.sampler);
        assertFalse(second.vertical);
        UiCoverageMask.releaseMultiscalePass(second);
        assertNull(second.sampler);
    }

    @Test
    void bloomMultiscalePassReusesOneSinkAndClearsReferences() {
        GpuSampler firstSampler = sampler();
        GpuSampler secondSampler = sampler();
        var firstBloom = new UiBloom(0.5f, 0.1f, 4f, 1f);
        var secondBloom = new UiBloom(0.25f, 0.2f, 8f, 0.5f);

        var first = UiBloomPass.acquireMultiscalePass(firstSampler, firstBloom, true);
        assertSame(firstSampler, first.sampler);
        assertSame(firstBloom, first.bloom);
        assertTrue(first.vertical);
        UiBloomPass.releaseMultiscalePass(first);
        assertNull(first.sampler);
        assertNull(first.bloom);
        assertFalse(first.vertical);

        var second = UiBloomPass.acquireMultiscalePass(secondSampler, secondBloom, false);
        assertSame(first, second);
        assertSame(secondSampler, second.sampler);
        assertSame(secondBloom, second.bloom);
        assertFalse(second.vertical);
        UiBloomPass.releaseMultiscalePass(second);
        assertNull(second.sampler);
        assertNull(second.bloom);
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
