/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.postprocess.impl;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.MainConfig;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.postprocess.PostProcessBackendResourceOwner;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessExecutionPolicy;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.PostProcessRegister;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.logging.SkyTaaDiagnostics;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Canonical production TAA pass; selection is owned by VisualConfig.
 *  Native-resolution reprojection reconstructs the current jittered screen sample
 *  through the stable projection: the raster jitter is not cancelled before
 *  history lookup, so a static output pixel accumulates different sub-pixel samples over time.
 */
@PostProcessRegister
public final class TemporalAntiAliasingPass implements PostProcessPass, PostProcessBackendResourceOwner {
    private final TemporalAntiAliasingBackend backend = new TemporalAntiAliasingBackend();
    private final Matrix4f capturedView = new Matrix4f();
    private final Matrix4f capturedProjection = new Matrix4f();
    private Matrix4f previousView;
    private Matrix4f previousProjection;
    private Vec3 previousCameraPosition;
    private Object previousWorld;
    private boolean historyValid;
    private boolean computeSupported = true;
    private boolean wasSelected;

    public static boolean shouldJitter() {
        if (!MainConfig.get().isTaaRuntimeActive()) return false;
        try {
            return PostProcessManager.get(TemporalAntiAliasingPass.class).computeSupported && PostProcessExecutionPolicy.useCompute(CombatantRenderSystem.rhi());
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean isActive() {
        boolean selected = MainConfig.get().isTaaRuntimeActive();
        if (!selected && wasSelected) invalidateHistory();
        wasSelected = selected;
        return selected && computeSupported;
    }

    @Override public int getPriority() { return -100; }
    @Override public Phase getPhase() { return Phase.PRE_HAND; }

    @Override
    public boolean prefersStorageOutput(CombatantRhi rhi) {
        return isActive() && PostProcessExecutionPolicy.useCompute(rhi);
    }

    @Override
    public boolean supportsStorageFormat(com.mojang.renderpearl.api.GpuFormat format) {
        return format == com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM
                || format == combatant.client.render.engine.hdr.SceneColor.FORMAT;
    }

    @Override
    public boolean render(PostProcessExecutionContext execution) {
        if (!isActive() || execution == null || execution.context() == null || execution.destinationStorage() == null) {
            invalidateHistory();
            return false;
        }

        CombatantRhi rhi = execution.rhi();
        boolean zeroToOne = rhi.capabilities().zeroToOneDepth();
        var matrices = execution.context().worldMatrices();
        if (matrices == null || matrices.cameraPosition() == null) {
            invalidateHistory();
            return false;
        }
        return renderResources(rhi, execution.destinationStorage(), execution.source(),
                execution.context().mainDepth(),
                matrices.copyPosition(capturedView),
                matrices.copyProjection(CombatantWorldMatrices.Projection.UNJITTERED_RENDER, capturedProjection),
                matrices.cameraPosition(),
                zeroToOne ? 1.0f : 2.0f, zeroToOne ? 0.0f : -1.0f,
                0.0f, true);
    }

    private boolean renderResources(CombatantRhi rhi,
                                    RhiStorageImage destination,
                                    GpuTextureView currentColor,
                                    GpuTextureView currentDepth,
                                    Matrix4fc currentViewSource,
                                    Matrix4fc currentProjectionSource,
                                    Vec3 currentCamera,
                                    float depthNdcScale,
                                    float depthNdcBias,
                                    float backgroundDepth,
                                    boolean greaterDepthIsCloser) {
        // render() already filled the owned capture buffers; reuse them instead of copying twice per frame.
        Matrix4f currentView = currentViewSource == null ? null
                : currentViewSource instanceof Matrix4f existing ? existing : new Matrix4f(currentViewSource);
        Matrix4f currentProjection = currentProjectionSource == null ? null
                : currentProjectionSource instanceof Matrix4f existingProjection ? existingProjection : new Matrix4f(currentProjectionSource);
        if (currentView == null || currentProjection == null
                || currentCamera == null || currentDepth == null) {
            capture(currentView, currentProjection, currentCamera);
            backend.invalidateHistory();
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean sameWorld = mc != null && previousWorld == mc.level;
        boolean usableHistory = historyValid && sameWorld && previousView != null && previousProjection != null
                && previousCameraPosition != null && currentCamera.distanceToSqr(previousCameraPosition) < 4096.0;
        Matrix4f reprojectionView = usableHistory ? previousView : currentView;
        Matrix4f reprojectionProjection = usableHistory ? previousProjection : currentProjection;
        Vec3 cameraDelta = usableHistory ? currentCamera.subtract(previousCameraPosition) : Vec3.ZERO;
        try {
            MainConfig config = MainConfig.get();
            boolean fxaa = config.isTaaFxaaEnabled();
            boolean sharpen = config.isTaaSharpenEnabled();
            SkyTaaDiagnostics.taaResolve(String.valueOf(destination.descriptor().format()),
                    usableHistory, sameWorld, historyValid, computeSupported, fxaa, sharpen,
                    depthNdcScale, backgroundDepth, greaterDepthIsCloser);
            backend.render(
                    rhi, destination, currentColor, currentDepth,
                    currentView, currentProjection, reprojectionView, reprojectionProjection,
                    cameraDelta, usableHistory,
                    depthNdcScale, depthNdcBias, backgroundDepth, greaterDepthIsCloser,
                    fxaa, sharpen, config.getTaaSharpeningIntensity());
            capture(currentView, currentProjection, currentCamera);
            PostProcessExecutionPolicy.logComputeActive("taa", "Temporal AA");
            return true;
        } catch (Throwable t) {
            computeSupported = false;
            backend.close();
            invalidateHistory();
            DebugLog.error("[Combatant] TAA compute path failed", t);
            return false;
        }
    }

    private void capture(Matrix4f view, Matrix4f projection, Vec3 cameraPosition) {
        if (view == null || projection == null || cameraPosition == null) {
            invalidateHistory();
            return;
        }
        if (previousView == null) previousView = new Matrix4f(view);
        else if (previousView != view) previousView.set(view);
        if (previousProjection == null) previousProjection = new Matrix4f(projection);
        else if (previousProjection != projection) previousProjection.set(projection);
        previousCameraPosition = cameraPosition;
        Minecraft mc = Minecraft.getInstance();
        previousWorld = mc != null ? mc.level : null;
        historyValid = true;
    }

    @Override
    public void prewarm(CombatantRhi rhi) {
        backend.prewarm(rhi);
    }

    /** Latest canonical TAA history, before optional presentation filtering. */
    public GpuTextureView currentHistoryColorView() {
        return backend.currentHistoryColorView();
    }

    public void invalidateHistory() {
        previousView = null;
        previousProjection = null;
        previousCameraPosition = null;
        previousWorld = null;
        historyValid = false;
        backend.invalidateHistory();
    }

    @Override
    public void releaseBackendResources(CombatantRhi owner) {
        backend.release(owner);
        computeSupported = true;
        invalidateHistory();
    }
}
