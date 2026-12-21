/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.uniform.impl;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.rhi.uniform.CombatantUniformAllocator;

public enum BloomUniforms {
    ;

    public static final int SIZE = new Std140SizeCalculator()
            .putVec4()
            .putVec4()
            .putVec4()
            .get();

    private static final Data DATA = new Data();
    private static final String UNIFORM_NAME = "Combatant - Bloom UBO";
    private static final int EXPECTED_WRITES_PER_FRAME = 4;

    public static void update(
            float invW,
            float invH,
            float radius,
            float threshold,
            float tintR,
            float tintG,
            float tintB,
            float intensity,
            float softKnee,
            boolean hdrScene
    ) {
        DATA.invW = invW;
        DATA.invH = invH;
        DATA.radius = radius;
        DATA.threshold = threshold;
        DATA.tintR = tintR;
        DATA.tintG = tintG;
        DATA.tintB = tintB;
        DATA.intensity = intensity;
        DATA.softKnee = softKnee;
        DATA.hdrMode = hdrScene ? 1.0f : 0.0f;
        CombatantRenderSystem.uniforms().write(UNIFORM_NAME, SIZE, EXPECTED_WRITES_PER_FRAME, DATA);
    }

    public static GpuBufferSlice get() {
        return CombatantRenderSystem.uniforms().current(UNIFORM_NAME);
    }

    private static final class Data implements CombatantUniformAllocator.UniformWriter {
        private float invW, invH, radius, threshold;
        private float tintR, tintG, tintB, intensity;
        private float softKnee, hdrMode;

        @Override
        public void write(java.nio.ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                    .putVec4(invW, invH, radius, threshold)
                    .putVec4(tintR, tintG, tintB, intensity)
                    .putVec4(softKnee, hdrMode, 0.0f, 0.0f);
        }

        @Override
        public boolean equals(Object o) {
            return false;
        }
    }
}
