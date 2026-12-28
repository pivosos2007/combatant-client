/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiSurfaceCompositorScratchTest {
    @Test
    void scratchSlotsNestReuseAndClearReferences() {
        GpuTextureView view = view();
        var outer = UiSurfaceCompositor.acquireScratch();
        outer.spatial.add(view);
        outer.energy.add(view);
        outer.colorBlur.add(view);
        outer.energyBlur.add(view);

        var inner = UiSurfaceCompositor.acquireScratch();
        assertNotSame(outer, inner);
        inner.colorBlur.add(view);
        assertThrows(IllegalStateException.class, outer::close);
        assertFalse(outer.spatial.isEmpty());
        assertFalse(outer.colorBlur.isEmpty());

        inner.close();
        assertTrue(inner.colorBlur.isEmpty());
        assertTrue(inner.spatial.isEmpty());
        inner.close();
        assertFalse(outer.spatial.isEmpty());

        outer.close();
        assertTrue(outer.spatial.isEmpty());
        assertTrue(outer.energy.isEmpty());
        assertTrue(outer.colorBlur.isEmpty());
        assertTrue(outer.energyBlur.isEmpty());

        var reused = UiSurfaceCompositor.acquireScratch();
        assertSame(outer, reused);
        assertTrue(reused.spatial.isEmpty());
        assertTrue(reused.energy.isEmpty());
        assertTrue(reused.colorBlur.isEmpty());
        assertTrue(reused.energyBlur.isEmpty());
        reused.spatial.add(view);
        reused.close();
        assertTrue(reused.spatial.isEmpty());

        var nestedAgain = UiSurfaceCompositor.acquireScratch();
        assertSame(outer, nestedAgain);
        nestedAgain.close();
    }

    private static GpuTextureView view() {
        return (GpuTextureView) Proxy.newProxyInstance(
                GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class},
                (proxy, method, args) -> {
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == int.class) return 0;
                    return null;
                });
    }
}
