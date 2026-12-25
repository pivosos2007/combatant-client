/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.uniform.impl;

import combatant.client.render.engine.core.CombatantRenderSystem;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.rhi.uniform.CombatantUniformAllocator;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

/**
 * Std140 UBO for batched 2D UI shaders.
 * <p>
 * Layout (std140):
 * vec4 uScreen; // xy = full framebuffer size, zw = full logical size
 * vec4 uLayer;  // xy = active target logical origin, zw = active target logical extent
 */
public enum UIBatchUniforms {
    ;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIBatch");
    public static final int SIZE = BLOCK.size();

    private static final ShaderUniformBindings.Writer DATA = BLOCK.writer();
    private static final String UNIFORM_NAME = "Combatant - UI Batch UBO";
    private static final int EXPECTED_WRITES_PER_FRAME = 16;
    private static long lastFrameId = Long.MIN_VALUE;
    private static float lastFramebufferW = Float.NaN;
    private static float lastFramebufferH = Float.NaN;
    private static float lastLogicalW = Float.NaN;
    private static float lastLogicalH = Float.NaN;

    public static void update(float framebufferW, float framebufferH) {
        float safeW = framebufferW <= 0f ? 1f : framebufferW;
        float safeH = framebufferH <= 0f ? 1f : framebufferH;

        ViewportContext viewport = ViewportContext.current();
        float logicalW = viewport != null ? Math.max(1.0f, viewport.width()) : safeW;
        float logicalH = viewport != null ? Math.max(1.0f, viewport.height()) : safeH;

        CombatantUniformAllocator allocator = CombatantRenderSystem.uniforms();
        long frameId = allocator.frameId();
        if (allocator.hasCurrent(UNIFORM_NAME)
                && lastFrameId == frameId
                && Float.compare(lastFramebufferW, safeW) == 0
                && Float.compare(lastFramebufferH, safeH) == 0
                && Float.compare(lastLogicalW, logicalW) == 0
                && Float.compare(lastLogicalH, logicalH) == 0) {
            return;
        }

        DATA.vec4("uScreen", safeW, safeH, logicalW, logicalH)
                .vec4("uLayer", 0f, 0f, logicalW, logicalH);

        allocator.write(UNIFORM_NAME, SIZE, EXPECTED_WRITES_PER_FRAME, DATA);
        lastFrameId = frameId;
        lastFramebufferW = safeW;
        lastFramebufferH = safeH;
        lastLogicalW = logicalW;
        lastLogicalH = logicalH;
    }

    public static GpuBufferSlice get() {
        return CombatantRenderSystem.uniforms().current(UNIFORM_NAME);
    }

}
