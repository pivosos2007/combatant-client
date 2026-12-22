/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.gl;

import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import com.mojang.renderpearl.backend.opengl.GlStateManager;

/**
 * Differential tracker for GL state that Combatant owns outside Blaze3D's {@code GlStateManager}.
 *
 * <p>Do not mirror depth/cull/color/scissor here: Mojang already caches those states and Combatant
 * must mutate them through {@code GlStateManager}. Sample-alpha-to-coverage and native
 * line smoothing are not represented by that public cache in this Minecraft snapshot, so the RHI
 * owns them explicitly and invalidates the shadow state at foreign/native boundaries.</p>
 */
public final class GlNativeStateTracker {
    private static int generation = 1;
    private static long nativeGraphicsRevision;
    /**
     * Program id last bound by Mojang's GlCommandEncoder. Native Combatant compute/patch
     * submissions must restore this exact program instead of binding program 0, otherwise
     * GlCommandEncoder.lastProgram remains logically valid while the actual GL program differs.
     */
    private static int blaze3dProgram;

    private static boolean alphaToCoverageKnown;
    private static boolean alphaToCoverageEnabled;

    private static boolean lineSmoothKnown;
    private static boolean lineSmoothEnabled;
    private static boolean lineWidthKnown;
    private static float lineWidth;

    private GlNativeStateTracker() {
    }

    /** Native raster state may differ even when the next RenderPearl pipeline identity is unchanged. */
    public static void markNativeGraphicsMutation() {
        nativeGraphicsRevision++;
        invalidateAll();
    }

    public static long nativeGraphicsRevision() { return nativeGraphicsRevision; }

    public static int generation() {
        return generation;
    }

    public static void recordBlaze3dProgram(int program) {
        blaze3dProgram = Math.max(0, program);
    }

    public static void restoreBlaze3dProgram() {
        org.lwjgl.opengl.GL20C.glUseProgram(blaze3dProgram);
    }

    public static void resetBlaze3dProgram() {
        blaze3dProgram = 0;
    }

    /**
     * Marks all Combatant-owned native state unknown without issuing GL calls.
     * Use this when execution crosses a boundary at which foreign code may have mutated raw GL.
     */
    public static void invalidateAll() {
        generation++;
        if (generation == 0) generation = 1;
        alphaToCoverageKnown = false;
        lineSmoothKnown = false;
        lineWidthKnown = false;
    }

    public static void sampleAlphaToCoverage(boolean enabled) {
        if (alphaToCoverageKnown && alphaToCoverageEnabled == enabled) return;
        if (enabled) {
            GL11C.glEnable(GL13C.GL_SAMPLE_ALPHA_TO_COVERAGE);
        } else {
            GL11C.glDisable(GL13C.GL_SAMPLE_ALPHA_TO_COVERAGE);
        }
        alphaToCoverageEnabled = enabled;
        alphaToCoverageKnown = true;
    }

    public static void lineWidth(float width) {
        if (lineWidthKnown && Float.compare(lineWidth, width) == 0) return;
        GL11C.glLineWidth(width);
        lineWidth = width;
        lineWidthKnown = true;
    }

    public static void lineSmooth(boolean enabled) {
        if (lineSmoothKnown && lineSmoothEnabled == enabled) return;
        if (enabled) {
            GL11C.glEnable(GL11C.GL_LINE_SMOOTH);
        } else {
            GL11C.glDisable(GL11C.GL_LINE_SMOOTH);
        }
        lineSmoothEnabled = enabled;
        lineSmoothKnown = true;
    }
}
