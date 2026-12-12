/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

import java.util.List;

/** Adds effect bindings to already encoded ordinary UI draws, before underlay retargeting. */
public final class UiSurfaceEffectLowering {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIEffectState");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    private static final int[] RANGE = new int[4];
    private static final int[] NO_INDICES = new int[0];

    private UiSurfaceEffectLowering() {}

    public static void apply(List<RhiDrawCommand> draws, int from, UiEffectChain chain,
                             float framebufferWidth, float framebufferHeight) {
        if (!chain.active() || from == draws.size()) return;
        if (from < 0 || from > draws.size()) throw new IllegalArgumentException("Invalid effect draw range");
        if (!(framebufferWidth > 0f) || !(framebufferHeight > 0f))
            throw new IllegalArgumentException("Invalid effect target dimensions");
        var viewport = ViewportContext.current();
        float logicalWidth = viewport != null ? viewport.width() : framebufferWidth;
        float logicalHeight = viewport != null ? viewport.height() : framebufferHeight;
        var rhi = CombatantRenderSystem.rhi();
        var table = UiEffectRecords.upload(rhi, chain);
        RANGE[0] = table.firstTexel();
        RANGE[1] = chain.steps().size();
        WRITER.ints("uEffectRange", RANGE, NO_INDICES)
                .vec4("uEffectScreen", framebufferWidth, framebufferHeight, logicalWidth, logicalHeight);
        var state = CombatantRenderSystem.uniforms().write(
                "Combatant - UI Surface Effect", BLOCK.size(), 128, WRITER);
        for (int i = from; i < draws.size(); i++) {
            RhiDrawCommand draw = draws.get(i);
            if (draw.colorAttachments.size() != 1 || draw.colorAttachment.texture().getFormat() != GpuFormat.RGBA8_UNORM
                    || draw.depthAttachment != null || draw.clearsAnyColorAttachment())
                throw new IllegalStateException("Surface effect requires an ordinary straight-color UI attachment");
            var pipeline = UiSurfaceEffectPipelines.resolve(draw.pipeline);
            draws.set(i, draw.withPipelineAndBindings(pipeline, builder -> builder
                    .uniform("UIEffectState", state).tableSampler("uEffectTable", table)));
        }
    }
}
