/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RhiResidentTextureTest {
    @Test void sharedImageSurvivesEarlierOwnerRetirements() {
        var closes = new ArrayList<String>();
        var image = image(closes, false);
        image.retain();
        image.retain();
        image.release();
        assertTrue(closes.isEmpty());
        image.release();
        assertTrue(closes.isEmpty());
        image.retain();
        image.release();
        assertTrue(closes.isEmpty());
        image.release();
        assertEquals(List.of("view", "texture"), closes);
        assertThrows(IllegalStateException.class, image::retain);
        assertThrows(IllegalStateException.class, image::release);
        assertEquals(List.of("view", "texture"), closes);
    }

    @Test void textureClosesEvenWhenViewCloseFails() {
        var closes = new ArrayList<String>();
        var image = image(closes, true);
        image.retain();
        image.release();
        assertTrue(closes.isEmpty());
        assertThrows(IllegalStateException.class, image::release);
        assertEquals(List.of("view", "texture"), closes);
        assertThrows(IllegalStateException.class, image::release);
        assertEquals(List.of("view", "texture"), closes);
    }

    private static RhiResidentTexture.SharedImage image(List<String> closes, boolean failView) {
        var texture = closeOnly(GpuTexture.class, () -> closes.add("texture"));
        var view = closeOnly(GpuTextureView.class, () -> {
            closes.add("view");
            if (failView) throw new IllegalStateException("view close failed");
        });
        return new RhiResidentTexture.SharedImage(null, texture, view, SamplerCache.MipChain.COMPLETE);
    }

    private static <T> T closeOnly(Class<T> type, Runnable close) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (method.getName().equals("close")) {
                close.run();
                return null;
            }
            throw new AssertionError(method);
        }));
    }
}
