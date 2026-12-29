/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.uniform.impl;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.clip.UiClipRecords;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.shader.PipelineUniformBinding;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

/** Binds frame-owned clip table ranges to ordinary and native graphics commands. */
public enum UiClipUniforms {
    ;
    private static final ShaderUniformBindings.Block RANGE_BLOCK = ShaderUniformBindings.block("UIClipTableRange");
    private static final ShaderUniformBindings.Writer RANGE_WRITER = RANGE_BLOCK.writer();
    private static final ShaderUniformBindings.Block RECT_BLOCK = ShaderUniformBindings.block("UIClipRect");
    private static final ShaderUniformBindings.Writer RECT_WRITER = RECT_BLOCK.writer();
    private static final int[] VALUES = new int[4];
    private static final int[] NO_INDICES = new int[0];
    private static final int EXPECTED_WRITES_PER_FRAME = 128;

    public static PipelineUniformBinding writeRect(int binding, UiRect bounds) {
        RECT_WRITER.vec4("uClipRect", bounds.x(), bounds.y(), bounds.width(), bounds.height());
        return new PipelineUniformBinding(binding, CombatantRenderSystem.uniforms().write(
                "Combatant - UI Clip Rect", RECT_BLOCK.size(), EXPECTED_WRITES_PER_FRAME, RECT_WRITER));
    }

    /** Ordinary shader variants use named sampled bindings; the draw retains the table lease. */
    public static void bind(RhiDrawCommand.Builder command, UiClipSnapshot snapshot) {
        var rhi = CombatantRenderSystem.rhi();
        var table = UiClipRecords.uploadCached(rhi, ReadOnlyTableArena.Preference.SAMPLED_TEXTURE, snapshot);
        command.uniform("UIClipTableRange", writeRange(table)).tableSampler("uClipTable", table);
    }

    /** Sampled table metadata; both the range and the returned uniform belong to the current frame. */
    public static PipelineUniformBinding writeSampledRange(int binding, ReadOnlyTableArena.Slice table) {
        if (binding < 0) throw new IllegalArgumentException("Invalid clip range binding");
        return new PipelineUniformBinding(binding, writeRange(table));
    }

    private static GpuBufferSlice writeRange(ReadOnlyTableArena.Slice table) {
        if (table == null || table.transport() != ReadOnlyTableArena.Transport.SAMPLED_TEXTURE)
            throw new IllegalArgumentException("Sampled clip table required");
        table.requireBackend(CombatantRenderSystem.rhi().advancedShaders());
        VALUES[0] = table.firstTexel();
        VALUES[1] = UiClipRecords.count(table);
        RANGE_WRITER.ints("uClipTableRange", VALUES, NO_INDICES);
        return CombatantRenderSystem.uniforms().write(
                "Combatant - UI Clip Table Range", RANGE_BLOCK.size(), EXPECTED_WRITES_PER_FRAME, RANGE_WRITER);
    }
}
