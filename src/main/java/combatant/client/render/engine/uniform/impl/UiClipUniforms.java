/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.uniform.impl;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.rhi.uniform.CombatantUniformAllocator;
import combatant.client.render.engine.ui.geometry.UiCornerKind;
import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCircle;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import java.util.Arrays;

/** Std140 writer for the fixed-size analytic UI clip intersection. */
public enum UiClipUniforms {
    ;
    private static final int MAX_CLIPS = UiClipStack.MAX_ANALYTIC_PRIMITIVES;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIClip");
    public static final int SIZE = BLOCK.size();
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();

    static {
        if (BLOCK.member("uClipBounds").count() != MAX_CLIPS
                || BLOCK.member("uClipParams0").count() != MAX_CLIPS
                || BLOCK.member("uClipParams1").count() != MAX_CLIPS) {
            throw new IllegalStateException("UIClip shader/CPU array capacity mismatch");
        }
    }
    private static final String UNIFORM_NAME = "Combatant - UI Analytic Clip UBO";
    private static final int EXPECTED_WRITES_PER_FRAME = 128;
    private static final Data DATA = new Data();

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
        DATA.set(snapshot);
        DATA.pack();
        GpuBufferSlice slice = allocator.write(UNIFORM_NAME, SIZE, EXPECTED_WRITES_PER_FRAME, WRITER);
        lastSnapshot = snapshot;
        lastFrameId = frameId;
        return slice;
    }

    private static final class Data {
        private final float[] header = new float[4];
        private final float[] kinds = new float[MAX_CLIPS];
        private final float[][] bounds = new float[MAX_CLIPS][4];
        private final float[][] params0 = new float[MAX_CLIPS][4];
        private final float[][] params1 = new float[MAX_CLIPS][4];

        void set(UiClipSnapshot snapshot) {
            clear();
            int count = Math.min(MAX_CLIPS, snapshot.primitives().size());
            header[0] = count;
            for (int i = 0; i < count; i++) encode(i, snapshot.primitives().get(i));
        }

        private void encode(int index, UiShape shape) {
            UiRect b = shape.bounds();
            bounds[index][0] = b.x();
            bounds[index][1] = b.y();
            bounds[index][2] = b.width();
            bounds[index][3] = b.height();

            if (shape instanceof UiCircle) {
                kinds[index] = 3f;
                return;
            }
            if (shape instanceof UiPolyline polygon && polygon.supportsAnalyticClip()) {
                kinds[index] = 4f;
                for (int i = 0; i < 4; i++) {
                    params0[index][i] = (float) (polygon.coordinates().x(i) - b.x());
                    params1[index][i] = (float) (polygon.coordinates().y(i) - b.y());
                }
                return;
            }
            if (!(shape instanceof UiBoxShape box) || !box.supportsAnalyticClip()) {
                throw new IllegalArgumentException("Unsupported analytic clip geometry: " + shape.getClass().getName());
            }
            for (int cornerIndex = 0; cornerIndex < 4; cornerIndex++) {
                UiCornerSpec corner = box.corner(cornerIndex);
                if (corner.kind() == UiCornerKind.ROUNDED) {
                    kinds[index] = 1f;
                    params0[index][cornerIndex] = corner.radiusX();
                } else if (corner.kind() == UiCornerKind.CHAMFERED) {
                    kinds[index] = 2f;
                    params0[index][cornerIndex] = corner.cutX();
                    params1[index][cornerIndex] = corner.cutY();
                }
            }
        }

        private void clear() {
            Arrays.fill(header, 0f);
            Arrays.fill(kinds, 0f);
            for (int i = 0; i < MAX_CLIPS; i++) {
                Arrays.fill(bounds[i], 0f);
                Arrays.fill(params0[i], 0f);
                Arrays.fill(params1[i], 0f);
            }
        }

        private static void set4(float[] target, float x, float y, float z, float w) {
            target[0] = x;
            target[1] = y;
            target[2] = z;
            target[3] = w;
        }

        void pack() {
            WRITER.vec4("uClipHeader", header[0], header[1], header[2], header[3])
                    .vec4("uClipKinds", kinds[0], kinds[1], kinds[2], kinds[3]);
            for (int i = 0; i < MAX_CLIPS; i++) {
                WRITER.vec4("uClipBounds", i, bounds[i][0], bounds[i][1], bounds[i][2], bounds[i][3]);
                WRITER.vec4("uClipParams0", i, params0[i][0], params0[i][1], params0[i][2], params0[i][3]);
                WRITER.vec4("uClipParams1", i, params1[i][0], params1[i][1], params1[i][2], params1[i][3]);
            }
        }
    }
}
