/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.logging;

import combatant.client.render.sky.SkyRenderPolicy;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;

/**
 * Opt-in sky/TAA transition diagnostics. Emission is gated by the render-thread
 * debug mode and by per-topic state gates, so an unchanged frame produces no log.
 */
public final class SkyTaaDiagnostics {
    private static final StateGate SKY_PASS = new StateGate();
    private static final StateGate SKY_RENDER = new StateGate();
    private static final StateGate TAA_RESOLVE = new StateGate();

    private SkyTaaDiagnostics() {}

    public static boolean isEnabled() {
        return DebugLog.isRenderThreadDebugEnabled();
    }

    public static void skyPass(FogType fogType, DimensionType.Skybox skybox, boolean irisLoaded,
                               boolean shaderSkyEnabled, boolean canRender, SkyRenderPolicy.SkyPassChoice choice,
                               boolean waterFogDisabled, boolean fogModify) {
        if (!isEnabled()) return;
        String state = skyPassState(fogType, skybox, irisLoaded, shaderSkyEnabled, canRender,
                choice, waterFogDisabled, fogModify);
        if (SKY_PASS.accept(state)) DebugLog.renderThread("[D1] sky pass {}", state);
    }

    static String skyPassState(FogType fogType, DimensionType.Skybox skybox, boolean irisLoaded,
                               boolean shaderSkyEnabled, boolean canRender, SkyRenderPolicy.SkyPassChoice choice,
                               boolean waterFogDisabled, boolean fogModify) {
        return "fog=" + fogType + " skybox=" + skybox + " iris=" + irisLoaded
                + " shaderSky=" + shaderSkyEnabled + " canRender=" + canRender + " choice=" + choice
                + " waterDisabled=" + waterFogDisabled + " fogModify=" + fogModify;
    }

    public static void skyRender(FogType fogType, boolean waterMediumSuppressed, boolean hdrTarget,
                                 int skyMode, boolean fogModify, boolean waterFogDisabled) {
        if (!isEnabled()) return;
        String state = skyRenderState(fogType, waterMediumSuppressed, hdrTarget, skyMode,
                fogModify, waterFogDisabled);
        if (SKY_RENDER.accept(state)) DebugLog.renderThread("[D1] sky render {}", state);
    }

    static String skyRenderState(FogType fogType, boolean waterMediumSuppressed, boolean hdrTarget,
                                 int skyMode, boolean fogModify, boolean waterFogDisabled) {
        return "fog=" + fogType + " waterMediumSuppressed=" + waterMediumSuppressed
                + " hdrTarget=" + hdrTarget + " skyMode=" + skyMode
                + " fogModify=" + fogModify + " waterDisabled=" + waterFogDisabled;
    }

    public static void taaResolve(boolean shaderpackPath, String outputFormat, boolean usableHistory,
                                  boolean sameWorld, boolean historyValid, boolean computeSupported,
                                  boolean fxaa, boolean sharpen, float depthScale,
                                  float backgroundDepth, boolean greaterDepthIsCloser) {
        if (!isEnabled()) return;
        String state = taaResolveState(shaderpackPath, outputFormat, usableHistory, sameWorld,
                historyValid, computeSupported, fxaa, sharpen, depthScale, backgroundDepth,
                greaterDepthIsCloser);
        if (TAA_RESOLVE.accept(state)) DebugLog.renderThread("[D1] TAA resolve {}", state);
    }

    static String taaResolveState(boolean shaderpackPath, String outputFormat, boolean usableHistory,
                                  boolean sameWorld, boolean historyValid, boolean computeSupported,
                                  boolean fxaa, boolean sharpen, float depthScale,
                                  float backgroundDepth, boolean greaterDepthIsCloser) {
        return "shaderpack=" + shaderpackPath + " format=" + outputFormat
                + " usableHistory=" + usableHistory + " sameWorld=" + sameWorld
                + " historyValid=" + historyValid + " compute=" + computeSupported
                + " fxaa=" + fxaa + " sharpen=" + sharpen + " depthScale=" + depthScale
                + " backgroundDepth=" + backgroundDepth + " reverseZ=" + greaterDepthIsCloser;
    }

    public static final class StateGate {
        private String last;

        public synchronized boolean accept(String state) {
            String next = String.valueOf(state);
            if (next.equals(last)) return false;
            last = next;
            return true;
        }

        public synchronized void reset() {
            last = null;
        }
    }
}
