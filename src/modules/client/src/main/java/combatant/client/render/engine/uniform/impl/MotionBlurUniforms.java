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
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public enum MotionBlurUniforms {
    ;

    public static final int SIZE = new Std140SizeCalculator()
            .putMat4f()
            .putMat4f()
            .putMat4f()
            .putMat4f()
            .putVec4()
            .putVec4()
            .putVec4()
            .putVec4()
            .get();

    private static final Data DATA = new Data();
    private static final String UNIFORM_NAME = "Combatant - MotionBlur Raster UBO";
    private static final int EXPECTED_WRITES_PER_FRAME = 4;

    public static void update(
            Matrix4fc currentInverseView,
            Matrix4fc currentInverseProjection,
            Matrix4fc previousView,
            Matrix4fc previousProjection,
            float deltaX,
            float deltaY,
            float deltaZ,
            int width,
            int height,
            float strength,
            float maxPixels,
            float minMotionPixels,
            float shutterScale,
            int samples,
            float depthEdgeProtection,
            boolean zeroToOneDepth
    ) {
        DATA.currentInverseView.set(currentInverseView);
        DATA.currentInverseProjection.set(currentInverseProjection);
        DATA.previousView.set(previousView);
        DATA.previousProjection.set(previousProjection);
        DATA.deltaX = deltaX;
        DATA.deltaY = deltaY;
        DATA.deltaZ = deltaZ;
        DATA.width = width;
        DATA.height = height;
        DATA.invW = width > 0 ? 1.0f / width : 0.0f;
        DATA.invH = height > 0 ? 1.0f / height : 0.0f;
        DATA.strength = strength;
        DATA.maxPixels = maxPixels;
        DATA.minMotionPixels = minMotionPixels;
        DATA.shutterScale = shutterScale;
        DATA.samples = samples;
        DATA.depthEdgeProtection = depthEdgeProtection;
        DATA.depthNdcScale = zeroToOneDepth ? 1.0f : 2.0f;
        DATA.depthNdcBias = zeroToOneDepth ? 0.0f : -1.0f;
        CombatantRenderSystem.uniforms().write(UNIFORM_NAME, SIZE, EXPECTED_WRITES_PER_FRAME, DATA);
    }

    public static GpuBufferSlice get() {
        return CombatantRenderSystem.uniforms().current(UNIFORM_NAME);
    }

    private static final class Data implements CombatantUniformAllocator.UniformWriter {
        private final Matrix4f currentInverseView = new Matrix4f();
        private final Matrix4f currentInverseProjection = new Matrix4f();
        private final Matrix4f previousView = new Matrix4f();
        private final Matrix4f previousProjection = new Matrix4f();
        private float deltaX, deltaY, deltaZ;
        private float width, height, invW, invH;
        private float strength, maxPixels, minMotionPixels, shutterScale;
        private float samples, depthEdgeProtection, depthNdcScale, depthNdcBias;

        @Override
        public void write(java.nio.ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                    .putMat4f(currentInverseView)
                    .putMat4f(currentInverseProjection)
                    .putMat4f(previousView)
                    .putMat4f(previousProjection)
                    .putVec4(deltaX, deltaY, deltaZ, 0.0f)
                    .putVec4(width, height, invW, invH)
                    .putVec4(strength, maxPixels, minMotionPixels, shutterScale)
                    .putVec4(samples, depthEdgeProtection, depthNdcScale, depthNdcBias);
        }

        @Override
        public boolean equals(Object o) {
            return false;
        }
    }
}
