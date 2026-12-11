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
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.shader.NativeUniformBinding;
import combatant.client.render.engine.rhi.uniform.CombatantUniformAllocator;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Render-thread uniform writer for analytic clipping and sampled table ranges. */
public enum UiClipUniforms {
    ;
    private static final int MAX_CLIPS = UiClipStack.MAX_ANALYTIC_PRIMITIVES;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIClip");
    public static final int SIZE = BLOCK.size();
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();

    static {
        if (BLOCK.member("uClipBounds").count() != MAX_CLIPS
                || BLOCK.member("uClipParams0").count() != MAX_CLIPS
                || BLOCK.member("uClipParams1").count() != MAX_CLIPS
                || BLOCK.member("uClipParams2").count() != MAX_CLIPS
                || BLOCK.member("uClipParams3").count() != MAX_CLIPS
                || BLOCK.member("uClipKinds").count() != MAX_CLIPS / 4
                || UiPolyline.MAX_ANALYTIC_VERTICES != 8) {
            throw new IllegalStateException("UIClip shader/CPU array capacity mismatch");
        }
    }
    private static final String UNIFORM_NAME = "Combatant - UI Analytic Clip UBO";
    private static final int EXPECTED_WRITES_PER_FRAME = 128;
    private static final ByteBuffer RECORDS = ByteBuffer.allocate(UiClipRecords.byteSize(MAX_CLIPS))
            .order(ByteOrder.LITTLE_ENDIAN);

    private static long lastFrameId = Long.MIN_VALUE;
    private static UiClipSnapshot lastSnapshot;

    public static GpuBufferSlice write(UiClipSnapshot snapshot) {
        if (snapshot == null || !snapshot.usesAnalyticPipeline()) {
            throw new IllegalArgumentException("Analytic clip uniform requires an active analytic snapshot");
        }
        CombatantUniformAllocator allocator = CombatantRenderSystem.uniforms();
        long frameId = allocator.frameId();
        if (snapshot == lastSnapshot && frameId == lastFrameId && allocator.hasCurrent(UNIFORM_NAME)) {
            return allocator.current(UNIFORM_NAME);
        }
        pack(snapshot);
        GpuBufferSlice slice = allocator.write(UNIFORM_NAME, SIZE, EXPECTED_WRITES_PER_FRAME, WRITER);
        lastSnapshot = snapshot;
        lastFrameId = frameId;
        return slice;
    }

    /** Sampled table metadata; both the range and the returned uniform belong to the current frame. */
    public static NativeUniformBinding writeSampledRange(int binding, ReadOnlyTableArena.Slice table) {
        if (binding < 0 || table == null || table.transport() != ReadOnlyTableArena.Transport.SAMPLED_TEXTURE)
            throw new IllegalArgumentException("Sampled clip table required");
        table.requireBackend(CombatantRenderSystem.rhi().advancedShaders());
        SampledRange.VALUES[0] = table.firstTexel();
        SampledRange.VALUES[1] = UiClipRecords.count(table);
        SampledRange.RANGE_WRITER.ints("uClipTableRange", SampledRange.VALUES, SampledRange.NO_INDICES);
        return new NativeUniformBinding(binding, CombatantRenderSystem.uniforms().write(
                "Combatant - UI Clip Table Range", SampledRange.RANGE_BLOCK.size(), EXPECTED_WRITES_PER_FRAME, SampledRange.RANGE_WRITER));
    }

    private static final class SampledRange {
        private static final ShaderUniformBindings.Block RANGE_BLOCK = ShaderUniformBindings.block("UIClipTableRange");
        private static final ShaderUniformBindings.Writer RANGE_WRITER = RANGE_BLOCK.writer();
        private static final int[] VALUES = new int[4];
        private static final int[] NO_INDICES = new int[0];
    }

    private static void pack(UiClipSnapshot snapshot) {
        int count = snapshot.primitives().size();
        if (count > MAX_CLIPS) throw new IllegalArgumentException("Analytic clip capacity exceeded");
        RECORDS.clear();
        UiClipRecords.write(snapshot.primitives(), RECORDS);
        WRITER.vec4("uClipHeader", count, 0f, 0f, 0f);
        for (int i = 0; i < MAX_CLIPS / 4; i++) {
            int offset = i * 4;
            WRITER.vec4("uClipKinds", i, kind(offset, count), kind(offset + 1, count),
                    kind(offset + 2, count), kind(offset + 3, count));
        }
        for (int i = 0; i < count; i++) {
            WRITER.vec4("uClipBounds", i, word(i, UiClipRecords.BOUNDS),
                    word(i, UiClipRecords.BOUNDS + 1), word(i, UiClipRecords.BOUNDS + 2), word(i, UiClipRecords.BOUNDS + 3));
            WRITER.vec4("uClipParams0", i, word(i, UiClipRecords.PARAMS0),
                    word(i, UiClipRecords.PARAMS0 + 1), word(i, UiClipRecords.PARAMS0 + 2), word(i, UiClipRecords.PARAMS0 + 3));
            WRITER.vec4("uClipParams1", i, word(i, UiClipRecords.PARAMS1),
                    word(i, UiClipRecords.PARAMS1 + 1), word(i, UiClipRecords.PARAMS1 + 2), word(i, UiClipRecords.PARAMS1 + 3));
            if (kind(i, count) > 12f) {
                WRITER.vec4("uClipParams2", i, word(i, UiClipRecords.PARAMS2),
                        word(i, UiClipRecords.PARAMS2 + 1), word(i, UiClipRecords.PARAMS2 + 2), word(i, UiClipRecords.PARAMS2 + 3));
                WRITER.vec4("uClipParams3", i, word(i, UiClipRecords.PARAMS3),
                        word(i, UiClipRecords.PARAMS3 + 1), word(i, UiClipRecords.PARAMS3 + 2), word(i, UiClipRecords.PARAMS3 + 3));
            }
        }
    }

    private static float kind(int index, int count) {
        return index < count ? UiClipRecords.get(RECORDS, index, UiClipRecords.KIND) : 0f;
    }

    private static float word(int index, int word) {
        return UiClipRecords.get(RECORDS, index, word);
    }
}
