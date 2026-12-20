/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.core;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.asset.model.gpu.ModelGpuResidencyManager;
import combatant.client.render.engine.asset.model.gpu.ModelGpuResidencyStats;
import combatant.client.render.engine.compat.immediatelyfast.ImmediatelyFastRuntime;
import combatant.client.render.engine.compat.immediatelyfast.ImmediatelyFastRuntimeSnapshot;
import combatant.client.render.engine.core.policy.LightPolicy;
import combatant.client.render.engine.core.policy.VanillaWorldFogProvider;
import combatant.client.render.engine.depth.EntityDepthLayer;
import combatant.client.render.engine.depth.PreTranslucentDepth;
import combatant.client.render.engine.depth.SeeInvisiblesVisualDepth;
import combatant.client.render.engine.depth.WorldSceneDepth;
import combatant.client.render.engine.framegraph.CombatantFrameGraph;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessBackendResourceOwner;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.ItemBatchRenderer;
import combatant.client.render.engine.renderer.ui.UiBlurResources;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiCapabilities;
import combatant.client.render.engine.rhi.RhiStatsSnapshot;
import combatant.client.render.engine.rhi.backend.gl.CombatantGlBackend;
import combatant.client.render.engine.rhi.backend.vulkan.CombatantVulkanBackend;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.resource.RenderResourceStatsSnapshot;
import combatant.client.render.engine.rhi.uniform.CombatantUniformAllocator;
import combatant.client.render.engine.rhi.uniform.UniformAllocatorStatsSnapshot;
import combatant.client.render.engine.scene.instance.SceneInstanceRegistry;
import combatant.client.render.engine.scene.instance.SceneInstanceStatsSnapshot;
import combatant.client.render.engine.scene.spatial.SceneSpatialRegistry;
import combatant.client.render.engine.scene.spatial.SceneSpatialStatsSnapshot;
import combatant.client.render.engine.scene.visibility.SceneViewContext;
import combatant.client.render.engine.scene.visibility.SceneVisibilityService;
import combatant.client.render.engine.scene.visibility.SceneVisibilityStatsSnapshot;
import combatant.client.render.engine.text.TextCommandStatsSnapshot;
import combatant.client.render.engine.text.TextRenderSystem;
import combatant.client.render.engine.world.WorldRenderStatsSnapshot;
import combatant.client.render.iris.IrisRuntime;
import combatant.client.render.iris.IrisRuntimeSnapshot;
import combatant.client.render.sodium.SodiumFrameContext;
import combatant.client.render.sodium.SodiumRenderBridge;
import combatant.client.render.sodium.SodiumTerrainInteropStatsSnapshot;
import combatant.client.render.sodium.SodiumVisibilityStatsSnapshot;
import combatant.client.util.logging.DebugLog;
import java.util.Locale;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Single owner of Combatant render lifecycle.
 * - one Combatant frame per Minecraft-presented frame;
 * - many scoped RenderPhase entries inside that frame;
 * - backend submission is flushed before framePresented(), not by random renderer classes;
 * - RenderState is a compatibility shim, not the lifecycle owner.
 */
public enum CombatantRenderSystem {
    ;
    private static final Logger LOGGER = LoggerFactory.getLogger("Combatant");
    private static final SodiumRenderBridge SODIUM = new SodiumRenderBridge();
    private static final CombatantFrameGraph FRAME_GRAPH = new CombatantFrameGraph();
    private static final CombatantUniformAllocator UNIFORMS = new CombatantUniformAllocator();
    private static final SceneSpatialRegistry SCENE_SPATIAL = new SceneSpatialRegistry();
    private static final SceneVisibilityService SCENE_VISIBILITY = new SceneVisibilityService(SCENE_SPATIAL);
    private static final SceneInstanceRegistry SCENE_INSTANCES = new SceneInstanceRegistry(SCENE_SPATIAL, SCENE_VISIBILITY);

    private static final combatant.client.render.engine.renderer.ui.UiRendererSubsystem UI =
            new combatant.client.render.engine.renderer.ui.UiRendererSubsystem();

    public static combatant.client.render.engine.renderer.ui.UiRendererSubsystem ui() {
        return UI;
    }

    private static CombatantRhi rhi;
    private static BackendKind backendKind = BackendKind.UNKNOWN;
    private static RenderFrameContext currentContext;
    private static SceneViewContext currentSceneView;
    private static long frameId;
    private static boolean initialized;
    private static boolean frameOpen;
    private static boolean submissionEnded;
    private static FrameLifecycle lifecycle = FrameLifecycle.IDLE;

    private enum BackendKind {
        UNKNOWN,
        GL,
        VULKAN
    }

    public static void init() {
        if (initialized) {
            ensureBackendMatchesDevice();
            return;
        }
        BackendKind desired = detectBackendKind();
        backendKind = desired == BackendKind.UNKNOWN ? BackendKind.GL : desired;
        rhi = createBackend(backendKind);
        initialized = true;
        DebugLog.renderThreadOnChange(
                "combatant.rhi.backend",
                backendKind,
                "[CombatantRHI] backend initialized: %s",
                backendKind
        );
        logCapabilities();
        ensureBackendMatchesDevice();
    }

    private static CombatantRhi createBackend(BackendKind kind) {
        if (kind == BackendKind.VULKAN) {
            return new CombatantVulkanBackend();
        }
        return new CombatantGlBackend();
    }

    private static void ensureBackendMatchesDevice() {
        if (!initialized || rhi == null) return;
        BackendKind desired = detectBackendKind();
        if (desired == BackendKind.UNKNOWN || desired == backendKind) return;

        if (frameOpen) {
            DebugLog.warnOnChange(
                    "combatant.rhi.backend.switch.deferred",
                    backendKind + "->" + desired + "|frameOpen",
                    "[CombatantRHI] backend switch deferred until frame end: %s -> %s",
                    backendKind,
                    desired
            );
            return;
        }

        CombatantRhi previous = rhi;
        BackendKind previousKind = backendKind;
        // Never retire the previous backend using a fence from a replacement device.
        UiDeferredScheduler.discardPending();
        UI.discardPending();
        previous.prepareForClose();
        CombatantRhi next;
        try {
            next = createBackend(desired);
        } catch (Throwable t) {
            DebugLog.error("[CombatantRHI] failed to create backend " + desired, t);
            throw new IllegalStateException("Cannot resume a quiesced backend after replacement failed", t);
        }

        rhi = next;
        backendKind = desired;
        combatant.client.render.engine.rhi.RhiDrawSupport.runAllIsolated("backend-switch",
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "SeeInvisiblesVisualDepth", SeeInvisiblesVisualDepth::releaseResources),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "EntityDepthLayer", EntityDepthLayer::releaseResources),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "PreTranslucentDepth", PreTranslucentDepth::releaseResources),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "WorldSceneDepth", WorldSceneDepth::reset),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "ItemBatchRenderer", () -> ItemBatchRenderer.releaseBackendResources(previous.resources())),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "UiClimateField", combatant.client.render.engine.renderer.ui.impl.UiClimateField::release),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "UiBlurResources", UiBlurResources::onBackendChanged),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "PostProcessManager", () -> PostProcessManager.releaseBackendResources(previous)),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "ModelGpuResidencyManager", () -> ModelGpuResidencyManager.global().releaseBackend(previous)),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "IrisRuntime", () -> IrisRuntime.releaseImportedGeometryBackend(previous)),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "RigGpuMeshCache", () -> combatant.client.render.engine.rig.gpu.RigGpuMeshCache.global().releaseBackend(previous)),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "UNIFORMS", UNIFORMS::close),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "Fonts", combatant.client.render.engine.text.Fonts::onBackendChanged),
                combatant.client.render.engine.rhi.RhiDrawSupport.step(
                        "previousRhi", () -> {
                            if (previous != null) previous.close();
                        })
        );
        DebugLog.renderThreadOnChange(
                "combatant.rhi.backend",
                backendKind,
                "[CombatantRHI] backend switched: %s -> %s",
                previousKind,
                backendKind
        );
        logCapabilities();
    }

    private static void logCapabilities() {
        try {
            RhiCapabilities caps = RhiCapabilities.current();
            if (backendKind == BackendKind.GL) {
                DebugLog.info("[CombatantRHI] GL supplemental capabilities: vendor='{}', renderer='{}', "
                                + "compute={}, ssbo={}, tessellation={}, geometry={}, multiBind={}, "
                                + "copyImage={} (auto={}), invalidate={}, nativeDSA={}",
                        caps.glVendor(), caps.glRenderer(),
                        caps.computeShaders(), caps.shaderStorageBuffers(),
                        caps.tessellationShaders(), caps.geometryShaders(), caps.multiBind(),
                        caps.copyImage(), caps.copyImageAutoSafe(),
                        caps.attachmentInvalidation(), caps.nativeDirectStateAccess());
            } else if (backendKind == BackendKind.VULKAN) {
                DebugLog.info("[CombatantRHI] Vulkan supplemental capabilities: compute={}, ssbo={}, "
                                + "tessellation={}, geometry={}",
                        caps.computeShaders(), caps.shaderStorageBuffers(),
                        caps.tessellationShaders(), caps.geometryShaders());
            }
        } catch (Throwable t) {
            DebugLog.warnOnChange(
                    "combatant.rhi.capabilities.log.failed",
                    t.getClass().getSimpleName() + "|" + t.getMessage(),
                    "[CombatantRHI] capability logging failed: %s: %s",
                    t.getClass().getSimpleName(),
                    t.getMessage()
            );
        }
    }

    private static Object detectedForDevice;
    private static BackendKind detectedKind = BackendKind.UNKNOWN;

    private static BackendKind detectBackendKind() {
        Object device;
        try {
            device = RenderSystem.tryGetDevice();
        } catch (Throwable ignored) {
            device = null;
        }
        if (device != null && device == detectedForDevice) return detectedKind;

        BackendKind kind = detectBackendKindUncached(device);
        // Only cache real devices: before the device exists the description can still change.
        if (device != null && kind != BackendKind.UNKNOWN) {
            detectedForDevice = device;
            detectedKind = kind;
        }
        return kind;
    }

    private static BackendKind detectBackendKindUncached(Object deviceObject) {
        String backendName = null;
        try {
            if (deviceObject instanceof com.mojang.renderpearl.api.device.GpuDevice device && device.getDeviceInfo() != null) {
                backendName = device.getDeviceInfo().backendName();
            }
        } catch (Throwable ignored) {
            // Fall through to RenderSystem backend description.
        }

        if (backendName == null || backendName.isBlank()) {
            try {
                backendName = RenderSystem.getBackendDescription();
            } catch (Throwable ignored) {
                backendName = null;
            }
        }

        if (backendName == null || backendName.isBlank()) return BackendKind.UNKNOWN;
        String normalized = backendName.toLowerCase(Locale.ROOT);
        if (normalized.contains("vulkan")) return BackendKind.VULKAN;
        if (normalized.contains("opengl") || normalized.contains("gl")) return BackendKind.GL;
        return BackendKind.UNKNOWN;
    }

    public static CombatantRhi rhi() {
        init();
        ensureBackendMatchesDevice();
        return rhi;
    }

    public static SodiumRenderBridge sodium() {
        return SODIUM;
    }

    public static RenderResourceManager resources() {
        return rhi().resources();
    }

    public static CombatantFrameGraph frameGraph() {
        return FRAME_GRAPH;
    }

    public static CombatantUniformAllocator uniforms() {
        return UNIFORMS;
    }

    public static RenderFrameContext currentContext() {
        return currentContext;
    }

    public static FrameLifecycle lifecycle() {
        return lifecycle;
    }

    /**
     * Opens the Combatant frame if needed, otherwise refreshes camera/viewport data without advancing frameId.
     */
    public static RenderFrameContext beginFrame(float tickDelta, Matrix4f projection, Matrix4f modelView) {
        return beginFrame(tickDelta, tickDelta, tickDelta, projection, modelView);
    }

    public static RenderFrameContext beginFrame(float tickProgress,
                                                float frameDeltaTicks,
                                                float fixedDeltaTicks,
                                                Matrix4f projection,
                                                Matrix4f modelView) {
        CombatantRhi activeRhi = rhi();
        SodiumFrameContext sodiumFrame;
        if (!frameOpen) {
            frameId++;
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
            SCENE_INSTANCES.beginWorld(minecraft != null ? minecraft.level : null);
            SCENE_INSTANCES.beginFrame(frameId);
            SCENE_VISIBILITY.beginFrame(frameId);
            activeRhi.beginFrame(frameId);
            UNIFORMS.beginFrame(frameId);
            TextRenderSystem.beginFrame();
            UI.frameCost().beginFrame(frameId);
            sodiumFrame = SODIUM.beginFrame();
            frameOpen = true;
            submissionEnded = false;
            lifecycle = FrameLifecycle.RECORDING;
        } else {
            sodiumFrame = SODIUM.currentFrameContext();
        }

        RenderPhase phase = currentContext != null ? currentContext.phase() : RenderPhase.NONE;
        RenderFrameContext ctx = new RenderFrameContext(
                frameId,
                tickProgress,
                frameDeltaTicks,
                fixedDeltaTicks,
                phase,
                CameraContext.capture(projection, modelView),
                ViewportContext.capture(),
                FramebufferContext.capture(),
                WorldSceneDepth::mainDepthView,
                VanillaWorldFogProvider.INSTANCE,
                LightPolicy.VANILLA,
                SODIUM.visibilityProvider(),
                sodiumFrame,
                CombatantWorldMatrices.snapshot()
        );
        currentSceneView = SceneViewContext.primary(ctx, activeRhi.capabilities());
        currentContext = ctx;
        RenderState.applyContext(ctx);
        return ctx;
    }

    /**
     * Refreshes only timing data for phases that do not own the world camera/projection
     * themselves, for example Fabric HUD callbacks.
     */
    public static RenderFrameContext updateFrameTiming(float tickProgress,
                                                       float frameDeltaTicks,
                                                       float fixedDeltaTicks) {
        RenderFrameContext base = ensureFrameContext();
        currentContext = base.withTiming(tickProgress, frameDeltaTicks, fixedDeltaTicks);
        RenderState.applyContext(currentContext);
        return currentContext;
    }

    public static RenderFrameContext ensureFrameContext() {
        if (currentContext != null) return currentContext;
        return beginFrame(RenderState.tickProgress, RenderState.frameDeltaTicks, RenderState.fixedDeltaTicks, new Matrix4f(), new Matrix4f(RenderSystem.getModelViewStack()));
    }

    public static RenderPhaseScope phase(RenderPhase phase) {
        RenderFrameContext before = currentContext;
        RenderFrameContext base = ensureFrameContext();
        RenderPhase next = phase == null ? RenderPhase.NONE : phase;
        currentContext = base.withWorldMatrices(CombatantWorldMatrices.snapshot()).withPhase(next);
        RenderState.applyContext(currentContext);
        return new RenderPhaseScope(next, before);
    }

    static void restorePhase(RenderFrameContext previous) {
        currentContext = previous != null ? previous.withWorldMatrices(CombatantWorldMatrices.snapshot()) : null;
        if (currentContext != null) {
            RenderState.applyContext(currentContext);
        } else {
            RenderState.clearContextBackedState();
        }
    }

    public static void endRenderSubmission() {
        if (!initialized || !frameOpen || submissionEnded) return;
        try {
            ItemBatchRenderer.finishUiItemFrame();
            rhi.endRenderSubmission();
            lifecycle = FrameLifecycle.SUBMITTED;
        } finally {
            submissionEnded = true;
        }
    }

    /**
     * Called after the window surface has been presented. Rendering submission must already
     * be closed before GpuSurface.blitFromTexture(), otherwise late Combatant draws miss the
     * presented frame and can leave stale main-target contents for the next frame.
     */
    public static void onFramePresented() {
        if (!initialized) return;
        try {
            if (!submissionEnded) {
                // Fallback for unusual renderFrame paths. Normal visible frames close in
                // GpuSurfaceMixin#combatant$beforeSurfaceBlit, before the surface copy.
                endRenderSubmission();
            }
            rhi.framePresented();
            UNIFORMS.onFramePresented();
            lifecycle = FrameLifecycle.PRESENTED;
        } finally {
            TextRenderSystem.endFrame();
            SCENE_INSTANCES.endFrame(frameId);
            currentContext = null;
            currentSceneView = null;
            CombatantWorldMatrices.reset();
            frameOpen = false;
            submissionEnded = false;
            lifecycle = FrameLifecycle.IDLE;
            RenderState.clearContextBackedState();
        }
    }

    public static RhiStatsSnapshot rhiStatsSnapshot() {
        return rhi().stats().snapshot();
    }

    public static SodiumVisibilityStatsSnapshot sodiumVisibilityStatsSnapshot() {
        return SODIUM.visibilityStatsSnapshot();
    }

    public static SodiumTerrainInteropStatsSnapshot sodiumTerrainStatsSnapshot() {
        return SODIUM.terrainInterop().statsSnapshot();
    }

    public static IrisRuntimeSnapshot irisSnapshot() {
        return IrisRuntime.snapshot();
    }

    public static ImmediatelyFastRuntimeSnapshot immediatelyFastSnapshot() {
        return ImmediatelyFastRuntime.snapshot();
    }

    public static UniformAllocatorStatsSnapshot uniformStatsSnapshot() {
        return UNIFORMS.statsSnapshot();
    }

    public static RenderResourceStatsSnapshot resourceStatsSnapshot() {
        return resources().statsSnapshot();
    }

    public static WorldRenderStatsSnapshot worldRenderStatsSnapshot() {
        return Renderer3D.worldStatsSnapshot();
    }

    public static TextCommandStatsSnapshot textStatsSnapshot() {
        return TextRenderSystem.statsSnapshot();
    }

    public static SceneSpatialRegistry sceneSpatialRegistry() {
        return SCENE_SPATIAL;
    }

    public static SceneInstanceRegistry sceneInstances() {
        return SCENE_INSTANCES;
    }

    public static SceneInstanceStatsSnapshot sceneInstanceStatsSnapshot() {
        return SCENE_INSTANCES.statsSnapshot();
    }

    public static ModelGpuResidencyStats gltfGpuResidencyStatsSnapshot() {
        return ModelGpuResidencyManager.global().statsSnapshot();
    }

    public static SceneVisibilityService sceneVisibility() {
        return SCENE_VISIBILITY;
    }

    public static SceneVisibilityStatsSnapshot sceneVisibilityStatsSnapshot() {
        return SCENE_VISIBILITY.statsSnapshot();
    }

    public static SceneSpatialStatsSnapshot sceneSpatialStatsSnapshot() {
        return SCENE_SPATIAL.statsSnapshot();
    }

    public static SceneViewContext currentSceneView() {
        return currentSceneView;
    }

    /**
     * Refreshes the stable PRIMARY scene view after CombatantWorldMatrices has been published.
     * The first beginFrame call happens before TAA jitter selection so it can supply
     * the canonical frame id; world-matrix capture follows immediately afterwards.
     */
    public static void refreshPrimarySceneView() {
        RenderFrameContext context = currentContext;
        CombatantRhi activeRhi = rhi;
        if (context == null || activeRhi == null) return;
        currentContext = context.withWorldMatrices(CombatantWorldMatrices.snapshot());
        currentSceneView = SceneViewContext.primary(currentContext, activeRhi.capabilities());
    }

    public static void releasePostProcessResources(PostProcessPass pass) {
        if (rhi != null && pass instanceof PostProcessBackendResourceOwner resourceOwner) {
            resourceOwner.releaseBackendResources(rhi);
        }
    }

    /**
     * Terminal client lifecycle boundary, before service and module cleanup can destroy
     * GPU resources. Repeated preparation is safe; no further rendering is allowed.
     * Failure leaves the backend owned and must abort destructive cleanup.
     */
    public static void prepareForShutdown() {
        if (!initialized) return;
        RenderSystem.assertOnRenderThread();
        UiDeferredScheduler.discardPending();
        UI.discardPending();
        rhi.prepareForClose();
    }

    public static void shutdown() {
        if (!initialized) return;
        prepareForShutdown();
        final CombatantRhi activeRhi = rhi;
        try {
            combatant.client.render.engine.rhi.RhiDrawSupport.runAllIsolated("shutdown",
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "PostProcessManagerShutdown", PostProcessManager::shutdownForRuntime),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "SeeInvisiblesVisualDepth", SeeInvisiblesVisualDepth::releaseResources),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "EntityDepthLayer", EntityDepthLayer::releaseResources),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "PreTranslucentDepth", PreTranslucentDepth::releaseResources),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "WorldSceneDepth", WorldSceneDepth::reset),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "ItemBatchRenderer", () -> ItemBatchRenderer.releaseBackendResources(activeRhi.resources())),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "TextRenderSystem", TextRenderSystem::releaseShapingStorage),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "UiClimateField", combatant.client.render.engine.renderer.ui.impl.UiClimateField::release),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "UiBlurResources", UiBlurResources::onBackendChanged),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "PostProcessManager", () -> PostProcessManager.releaseBackendResources(activeRhi)),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "ModelGpuResidencyManager", () -> ModelGpuResidencyManager.global().releaseBackend(activeRhi)),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "IrisRuntime", () -> IrisRuntime.releaseImportedGeometryBackend(activeRhi)),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "RigGpuMeshCache", () -> combatant.client.render.engine.rig.gpu.RigGpuMeshCache.global().releaseBackend(activeRhi)),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "UNIFORMS", UNIFORMS::close),
                    combatant.client.render.engine.rhi.RhiDrawSupport.step(
                            "rhi", () -> {
                                if (activeRhi != null) activeRhi.close();
                            })
            );
        } finally {
            initialized = false;
            currentContext = null;
            currentSceneView = null;
            CombatantWorldMatrices.reset();
            frameOpen = false;
            submissionEnded = false;
            lifecycle = FrameLifecycle.IDLE;
            rhi = null;
            backendKind = BackendKind.UNKNOWN;
            detectedForDevice = null;
            detectedKind = BackendKind.UNKNOWN;
            SCENE_INSTANCES.clear();
            SCENE_SPATIAL.clear();
            RenderState.clearContextBackedState();
        }
    }
}
