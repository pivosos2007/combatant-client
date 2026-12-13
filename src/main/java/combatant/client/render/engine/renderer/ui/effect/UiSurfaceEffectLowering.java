/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

import java.util.ArrayList;
import java.util.List;

/** Adds effect bindings to already encoded ordinary UI draws, before underlay retargeting. */
public final class UiSurfaceEffectLowering {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIEffectState");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    private static final int[] RANGE = new int[4];
    private static final int[] NO_INDICES = new int[0];

    private UiSurfaceEffectLowering() {}

    /** Frame-owned response range shared by ordinary and native surface draws. */
    public record Prepared(ReadOnlyTableArena.Slice table, GpuBufferSlice state) {}

    public static Prepared prepare(UiEffectChain chain, float framebufferWidth, float framebufferHeight) {
        return prepareSampled(chain, UiSurfaceEffectExtent.capture(framebufferWidth, framebufferHeight,
                ViewportContext.current()));
    }

    private static Prepared prepareSampled(UiEffectChain chain, UiSurfaceEffectExtent extent) {
        if (!chain.active()) throw new IllegalArgumentException("Active effect chain required");
        return prepare(chain, extent, UiEffectRecords.upload(CombatantRenderSystem.rhi(), chain));
    }

    /** Native bindings must use the exact admitted viewport, not a second read of mutable UI state. */
    public static Prepared prepare(UiEffectChain chain, ViewportContext viewport,
                                   ReadOnlyTableArena.Slice table) {
        return prepare(chain, UiSurfaceEffectExtent.capture(viewport.framebufferWidth(),
                viewport.framebufferHeight(), viewport), table);
    }

    /** Storage bindings expose a range-relative word zero; sampled bindings use an absolute texel. */
    private static Prepared prepare(UiEffectChain chain, UiSurfaceEffectExtent extent,
                                    ReadOnlyTableArena.Slice table) {
        if (!chain.active()) throw new IllegalArgumentException("Active effect chain required");
        var rhi = CombatantRenderSystem.rhi();
        table.requireBackend(rhi.advancedShaders());
        RANGE[0] = table.transport() == ReadOnlyTableArena.Transport.STORAGE_BUFFER ? 0 : table.firstTexel();
        RANGE[1] = chain.steps().size();
        WRITER.ints("uEffectRange", RANGE, NO_INDICES)
                .vec4("uEffectScreen", extent.framebufferWidth(), extent.framebufferHeight(),
                        extent.logicalWidth(), extent.logicalHeight());
        var state = CombatantRenderSystem.uniforms().write(
                "Combatant - UI Surface Effect", BLOCK.size(), 128, WRITER);
        return new Prepared(table, state);
    }

    public static void apply(List<RhiDrawCommand> draws, int from, UiEffectChain chain,
                             float framebufferWidth, float framebufferHeight) {
        int end = draws.size();
        if (from < 0 || from > end) throw new IllegalArgumentException("Invalid effect draw range");
        if (!chain.active() || from == end) return;

        UiSurfaceEffectExtent extent = UiSurfaceEffectExtent.capture(framebufferWidth, framebufferHeight,
                ViewportContext.current());
        // Preflight the complete range before allocating a response table or mutating the stream.
        for (int i = from; i < end; i++) {
            RhiDrawCommand draw = draws.get(i);
            if (draw == null || draw.colorAttachments.size() != 1 || !extent.accepts(draw.colorAttachment)
                    || draw.depthAttachment != null || draw.clearsAnyColorAttachment() || draw.clearDepth.isPresent())
                throw new IllegalStateException("Surface effect requires a live full-size load-only single-sample RGBA8 UI attachment");
            UiSurfaceEffectPipelines.requireSupported(draw.pipeline);
        }
        var prepared = prepareSampled(chain, extent);
        // Replacements share the original mesh handles. Publish only after every builder succeeded.
        if (end - from == 1) {
            draws.set(from, specialize(draws.get(from), prepared));
            return;
        }
        var replacements = new ArrayList<RhiDrawCommand>(end - from);
        for (int i = from; i < end; i++) replacements.add(specialize(draws.get(i), prepared));
        for (int i = from; i < end; i++) draws.set(i, replacements.get(i - from));
    }

    private static RhiDrawCommand specialize(RhiDrawCommand draw, Prepared prepared) {
        var pipeline = UiSurfaceEffectPipelines.resolve(draw.pipeline);
        return draw.withPipelineAndBindings(pipeline, builder -> builder
                .uniform("UIEffectState", prepared.state()).tableSampler("uEffectTable", prepared.table()));
    }
}
