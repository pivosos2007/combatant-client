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

/**
 * Std140 uniform block for the procedural {@code Plasma} hand material.
 *
 * <p>The block contains nine {@code vec4} slots. RGB components are display-referred material
 * colors in {@code 0..1}; alpha components are {@code 0..1} strength factors. Each
 * {@link #update} call replaces the whole block and {@link #get} returns the slice registered
 * for the current frame. Writes are expected from the render thread during the hand
 * post-process pass.
 */
public enum HandPlasmaUniforms {
    ;

    /** Byte size of the nine-vector std140 block. */
    public static final int SIZE = new Std140SizeCalculator()
            .putVec4() // u_Fill
            .putVec4() // u_Glow
            .putVec4() // u_Shadow
            .putVec4() // u_Params0
            .putVec4() // u_Params1
            .putVec4() // u_Params2
            .putVec4() // u_PaletteEnd
            .putVec4() // u_PaletteOptions
            .putVec4() // u_PaletteTime
            .get();

    private static final String UNIFORM_NAME = "Combatant - HandPlasma UBO";
    private static final int EXPECTED_WRITES_PER_FRAME = 16;
    private static final Data DATA = new Data();

    /**
     * Replaces the hand plasma material parameters for the current frame.
     *
     * @param fillR palette start color red channel in {@code 0..1}
     * @param fillG palette start color green channel in {@code 0..1}
     * @param fillB palette start color blue channel in {@code 0..1}
     * @param fillA body fill opacity in {@code 0..1}
     * @param glowR energy glow color red channel in {@code 0..1}
     * @param glowG energy glow color green channel in {@code 0..1}
     * @param glowB energy glow color blue channel in {@code 0..1}
     * @param glowA glow opacity in {@code 0..1}; zero disables the glow contribution
     * @param shadowR halo and contour shadow color red channel in {@code 0..1}
     * @param shadowG halo and contour shadow color green channel in {@code 0..1}
     * @param shadowB halo and contour shadow color blue channel in {@code 0..1}
     * @param shadowA shadow opacity in {@code 0..1}; zero disables the shadow contribution
     * @param edgeWidth outer halo width in framebuffer pixels; values at or below {@code 0.001} disable the halo
     * @param quality halo sampling quality in {@code 1..4}
     * @param detail procedural octave count in {@code 1..6}; the material clamps it to its loop bound
     * @param time pattern time in seconds, already multiplied by the configured flow speed
     * @param resX framebuffer width in pixels
     * @param resY framebuffer height in pixels
     * @param scale pattern-space scale in texture-coordinate units before aspect correction
     * @param contrast contrast exponent; the material raises normalized energy to {@code 1 / contrast}
     * @param swirl domain-warp and rotation amount in {@code 0..2.5}
     * @param glowStrength user glow strength multiplier
     * @param shadowStrength user shadow strength multiplier
     * @param edgeStrength silhouette contour highlight strength
     * @param paletteEndR palette secondary color red channel in {@code 0..1}
     * @param paletteEndG palette secondary color green channel in {@code 0..1}
     * @param paletteEndB palette secondary color blue channel in {@code 0..1}
     * @param paletteEndA palette secondary color alpha channel in {@code 0..1}
     * @param paletteMode animated palette mode identifier documented in {@code hand_palette.glsl}
     * @param paletteSpeed palette phase rate in cycles per second
     * @param paletteSpan spatial gradient span multiplier
     * @param paletteAngle gradient axis angle in degrees
     * @param paletteTime unscaled time in seconds for palette animation
     */
    public static void update(
            float fillR, float fillG, float fillB, float fillA,
            float glowR, float glowG, float glowB, float glowA,
            float shadowR, float shadowG, float shadowB, float shadowA,
            float edgeWidth, float quality, float detail, float time,
            float resX, float resY, float scale, float contrast,
            float swirl, float glowStrength, float shadowStrength, float edgeStrength,
            float paletteEndR, float paletteEndG, float paletteEndB, float paletteEndA,
            float paletteMode, float paletteSpeed, float paletteSpan, float paletteAngle, float paletteTime
    ) {
        DATA.fillR = fillR;
        DATA.fillG = fillG;
        DATA.fillB = fillB;
        DATA.fillA = fillA;
        DATA.glowR = glowR;
        DATA.glowG = glowG;
        DATA.glowB = glowB;
        DATA.glowA = glowA;
        DATA.shadowR = shadowR;
        DATA.shadowG = shadowG;
        DATA.shadowB = shadowB;
        DATA.shadowA = shadowA;
        DATA.edgeWidth = edgeWidth;
        DATA.quality = quality;
        DATA.detail = detail;
        DATA.time = time;
        DATA.resX = resX;
        DATA.resY = resY;
        DATA.scale = scale;
        DATA.contrast = contrast;
        DATA.swirl = swirl;
        DATA.glowStrength = glowStrength;
        DATA.shadowStrength = shadowStrength;
        DATA.edgeStrength = edgeStrength;
        DATA.paletteEndR = paletteEndR;
        DATA.paletteEndG = paletteEndG;
        DATA.paletteEndB = paletteEndB;
        DATA.paletteEndA = paletteEndA;
        DATA.paletteMode = paletteMode;
        DATA.paletteSpeed = paletteSpeed;
        DATA.paletteSpan = paletteSpan;
        DATA.paletteAngle = paletteAngle;
        DATA.paletteTime = paletteTime;
        CombatantRenderSystem.uniforms().write(UNIFORM_NAME, SIZE, EXPECTED_WRITES_PER_FRAME, DATA);
    }

    /**
     * Returns the uniform buffer slice written by the latest {@link #update} call.
     *
     * @return the slice bound to the {@code HandPlasma} block for this frame
     */
    public static GpuBufferSlice get() {
        return CombatantRenderSystem.uniforms().current(UNIFORM_NAME);
    }

    private static final class Data implements CombatantUniformAllocator.UniformWriter {
        private float fillR, fillG, fillB, fillA;
        private float glowR, glowG, glowB, glowA;
        private float shadowR, shadowG, shadowB, shadowA;
        private float edgeWidth, quality, detail, time;
        private float resX, resY, scale, contrast;
        private float swirl, glowStrength, shadowStrength, edgeStrength;
        private float paletteEndR, paletteEndG, paletteEndB, paletteEndA;
        private float paletteMode, paletteSpeed, paletteSpan, paletteAngle;
        private float paletteTime;

        @Override
        public void write(java.nio.ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                    .putFloat(fillR).putFloat(fillG).putFloat(fillB).putFloat(fillA)
                    .putFloat(glowR).putFloat(glowG).putFloat(glowB).putFloat(glowA)
                    .putFloat(shadowR).putFloat(shadowG).putFloat(shadowB).putFloat(shadowA)
                    .putFloat(edgeWidth).putFloat(quality).putFloat(detail).putFloat(time)
                    .putFloat(resX).putFloat(resY).putFloat(scale).putFloat(contrast)
                    .putFloat(swirl).putFloat(glowStrength).putFloat(shadowStrength).putFloat(edgeStrength)
                    .putFloat(paletteEndR).putFloat(paletteEndG).putFloat(paletteEndB).putFloat(paletteEndA)
                    .putFloat(paletteMode).putFloat(paletteSpeed).putFloat(paletteSpan).putFloat(paletteAngle)
                    .putFloat(paletteTime).putFloat(0.0f).putFloat(0.0f).putFloat(0.0f);
        }

        @Override
        public boolean equals(Object o) {
            return false;
        }
    }
}
