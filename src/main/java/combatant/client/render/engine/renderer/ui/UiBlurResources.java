/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.impl.UiComputeBlurBackend;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import java.util.ArrayList;
import java.util.EnumSet;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/**
 * Owns UI render targets, captured glass state and the frame-local Kawase cache.
 * These are backend resources, not part of the shape drawing facade.
 */
public final class UiBlurResources {
    static final UiBlurPlan REPLAY_BLUR_PLAN = new UiBlurPlan();
    private static final FrameBlurCacheEntry SURFACE_FRAME_CACHE = new FrameBlurCacheEntry();
    private static final FrameBlurCacheEntry CAPTURED_WORLD_FRAME_CACHE = new FrameBlurCacheEntry();
    private static final FrameBlurCacheEntry UI_UNDERLAY_FRAME_CACHE = new FrameBlurCacheEntry();
    private static final UiBlurRevisions BLUR_REVISIONS = new UiBlurRevisions();
    private static final UiComputeBlurBackend COMPUTE_BLUR = new UiComputeBlurBackend();
    private static final EnumSet<UiLayer> UI_UNDERLAY_REQUESTED =
            EnumSet.noneOf(UiLayer.class);

    private static TextureTarget effects;
    private static TextureTarget glassSource;
    private static TextureTarget uiUnderlay;
    private static TextureTarget glassOverlay;
    private static UiLayer activeUiUnderlayLayer;
    private static long activeUiUnderlayFrame = Long.MIN_VALUE;
    private static MeshBuilder compositeMesh;
    private static int compositeWidth = -1;
    private static int compositeHeight = -1;
    static final int BLUR_REGION_MESH_CACHE_LIMIT = 16;
    private static final Object BLUR_REGION_MESH_LOCK = new Object();
    private static final ArrayList<BlurRegionMeshEntry> BLUR_REGION_MESHES = new ArrayList<>();
    private static long blurRegionMeshUseCounter;
    private static final class BlurRegionMeshEntry {
        int width, height;
        int x, y, regionWidth, regionHeight;
        long lastUse;
        MeshBuilder mesh;
    }
    private static boolean worldSourceReady;
    private static volatile long retainedGeneration;
    private static final long WORLD_SOURCE_DEMAND_HOLD_FRAMES = 2;
    private static long deferredFrameSerial;
    private static long worldSourceDemandSerial = Long.MIN_VALUE / 2;
    private static boolean blurBeforeNextShapeClipRequested;
    private static boolean pendingClipBlurFullFrame;
    private static @Nullable UiRect pendingClipBlurBounds;

    private UiBlurResources() {
    }

    public static void beginDeferredFrame() {
        deferredFrameSerial++;
        resetFrameBindings();
    }

    /** Compiles the UI blur compute program before any first-frame blur request. */
    public static void prewarmCompute(CombatantRhi rhi) {
        COMPUTE_BLUR.prewarm(rhi);
    }

    /** Drops borrowed frame handles and caches after a cancelled or aborted UI frame. */
    public static void onFrameDiscarded() {
        resetFrameBindings();
    }

    private static void resetFrameBindings() {
        REPLAY_BLUR_PLAN.clear();
        blurBeforeNextShapeClipRequested = false;
        pendingClipBlurFullFrame = false;
        pendingClipBlurBounds = null;
        UI_UNDERLAY_REQUESTED.clear();
        activeUiUnderlayLayer = null;
        activeUiUnderlayFrame = Long.MIN_VALUE;
        // These handles belong to FRAME transient allocations. Drop stale references before the
        // pool is allowed to alias their physical storage to another logical resource.
        effects = null;
        glassSource = null;
        uiUnderlay = null;
        UiSceneResources.beginFrame();
        glassOverlay = null;
        worldSourceReady = false;
        UiSurfaceCompositor.discardTransientState();
        BLUR_REVISIONS.advanceAll();
        SURFACE_FRAME_CACHE.clear();
        CAPTURED_WORLD_FRAME_CACHE.clear();
        UI_UNDERLAY_FRAME_CACHE.clear();
    }

    public static void requestUiUnderlay(UiLayer layer) {
        if (layer != null) UI_UNDERLAY_REQUESTED.add(layer);
    }

    public static boolean isUiUnderlayRequested(UiLayer layer) {
        if (layer == null) return false;
        if (!isHudLayer(layer)) return UI_UNDERLAY_REQUESTED.contains(layer);
        for (UiLayer requested : UI_UNDERLAY_REQUESTED) {
            if (isHudLayer(requested)) return true;
        }
        return false;
    }

    public static @Nullable TextureTarget beginUiUnderlayLayer(
            Minecraft minecraft,
            UiLayer layer) {
        if (minecraft == null || !isUiUnderlayRequested(layer)) return null;
        TextureTarget target = ensureUiUnderlay(minecraft);
        if (target == null || target.getColorTexture() == null) return null;

        long frame = currentFrameId();
        UiLayer domain = underlayDomain(layer);
        if (activeUiUnderlayFrame != frame || activeUiUnderlayLayer != domain) {
            advanceBlurRevision(UiEffectTargets.Domain.UI_UNDERLAY);
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(
                    target.getColorTexture(), new org.joml.Vector4f(0.0f, 0.0f, 0.0f, 0.0f));
            activeUiUnderlayFrame = frame;
            activeUiUnderlayLayer = domain;
        }
        return target;
    }

    public static @Nullable TextureTarget uiUnderlayTarget(
            Minecraft minecraft,
            UiLayer layer) {
        return beginUiUnderlayLayer(minecraft, layer);
    }

    public static @Nullable GpuTextureView activeUiUnderlayView() {
        return activeUiUnderlayLayer != null && uiUnderlay != null
                ? uiUnderlay.getColorTextureView()
                : null;
    }

    /** Invalidates retained GPU layers on resource reload; safe from off-thread reload hooks. */
    public static void invalidateRetainedCaches() {
        retainedGeneration++;
        if (RenderSystem.isOnRenderThread()) UiSpatialBackdropPass.clear();
    }

    static long retainedGeneration() {
        return retainedGeneration;
    }

    private static @Nullable TextureTarget ensureUiUnderlay(Minecraft minecraft) {
        if (minecraft == null) return null;
        int width = minecraft.getWindow().getWidth();
        int height = minecraft.getWindow().getHeight();
        if (width <= 0 || height <= 0) return null;
        uiUnderlay = CombatantRenderSystem.resources().frameTransient(
                UiEffectTargets.Attachment.UI_UNDERLAY.descriptor(width, height)
        );
        return uiUnderlay;
    }

    private static boolean isHudLayer(UiLayer layer) {
        return layer != null
                && layer.ordinal() >= UiLayer.HUD_FIRST.ordinal()
                && layer.ordinal() <= UiLayer.HUD_LAST.ordinal();
    }

    private static UiLayer underlayDomain(UiLayer layer) {
        return isHudLayer(layer) ? UiLayer.HUD_FIRST : layer;
    }

    public static TextureTarget ensureEffects(Minecraft minecraft) {
        if (minecraft == null) return null;
        int width = minecraft.getWindow().getWidth();
        int height = minecraft.getWindow().getHeight();
        if (width <= 0 || height <= 0) return null;
        effects = CombatantRenderSystem.resources().frameTransient(
                UiEffectTargets.Attachment.EFFECTS.descriptor(width, height)
        );
        return effects;
    }

    public static TextureTarget ensureGlassSource(Minecraft minecraft) {
        if (minecraft == null) return null;
        int width = minecraft.getWindow().getWidth();
        int height = minecraft.getWindow().getHeight();
        if (width <= 0 || height <= 0) return null;
        glassSource = CombatantRenderSystem.resources().frameTransient(
                UiEffectTargets.Attachment.CAPTURED_SCENE.descriptor(width, height)
        );
        return glassSource;
    }

    /**
     * Transparent accumulation of *only* the glass draw calls of the current ordered batch.
     * Normal scene/HUD/text draws never enter this target. The target is cleared on the first
     * glass command of a batch with STACKED_LENSES enabled, not on every lens.
     */
    public static @Nullable TextureTarget ensureGlassOverlay(Minecraft minecraft) {
        if (minecraft == null) return null;
        int width = minecraft.getWindow().getWidth();
        int height = minecraft.getWindow().getHeight();
        if (width <= 0 || height <= 0) return null;
        glassOverlay = CombatantRenderSystem.resources().frameTransient(
                UiEffectTargets.Attachment.GLASS_OVERLAY.descriptor(width, height)
        );
        return glassOverlay;
    }

    static void invalidateSurfaceBlur() {
        advanceBlurRevision(UiEffectTargets.Domain.SURFACE);
    }

    /** The stamp changes before a source or its reusable blur storage can be overwritten. */
    static long blurRevision(@Nullable GpuTextureView sourceView) {
        return BLUR_REVISIONS.current(sourceDomain(sourceView));
    }

    static boolean permitsBlurReuse(@Nullable GpuTextureView sourceView) {
        return sourceView != null && !isUiUnderlaySource(sourceView)
                && !isCurrentTargetSnapshotSource(sourceView);
    }

    static long beginBlurWrite(@Nullable GpuTextureView sourceView) {
        return advanceBlurRevision(sourceDomain(sourceView));
    }

    static long advanceBlurRevision(UiEffectTargets.Domain domain) {
        switch (domain) {
            case CAPTURED_WORLD -> CAPTURED_WORLD_FRAME_CACHE.clear();
            case UI_UNDERLAY -> UI_UNDERLAY_FRAME_CACHE.clear();
            case SURFACE, CURRENT_TARGET -> SURFACE_FRAME_CACHE.clear();
        }
        clearBlurRegionMeshes();
        return BLUR_REVISIONS.advance(domain);
    }

    private static boolean copyMainColor(RenderTarget source, TextureTarget target) {
        if (source == null || target == null) return false;
        if (source.getColorTexture() == null || target.getColorTexture() == null) return false;

        try {
            return CombatantRenderSystem.rhi().textureBlitter().copyFast(
                    source.getColorTextureView(), target.getColorTextureView()
            );
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void requestBeforeNextShapeClip() {
        noteWorldSourceDemand();
        blurBeforeNextShapeClipRequested = true;
        pendingClipBlurFullFrame = true;
        pendingClipBlurBounds = null;
    }

    public static void requestBeforeNextShapeClip(@Nullable UiRect bounds) {
        noteWorldSourceDemand();
        blurBeforeNextShapeClipRequested = true;
        if (bounds == null) {
            pendingClipBlurFullFrame = true;
            pendingClipBlurBounds = null;
        } else if (!pendingClipBlurFullFrame) {
            pendingClipBlurBounds = union(pendingClipBlurBounds, bounds);
        }
    }

    public static void prepareBeforeShapeClipIfRequested() {
        if (!blurBeforeNextShapeClipRequested) return;
        blurBeforeNextShapeClipRequested = false;
        UiRect bounds = pendingClipBlurFullFrame ? null : pendingClipBlurBounds;
        pendingClipBlurFullFrame = false;
        pendingClipBlurBounds = null;
        UiDeferredScheduler.deferAction(() -> prepareCapturedWorldBlur(bounds));
    }

    /**
     * Records that something consumes the captured world source. Readers recorded during extraction
     * (before the capture point of the same frame) make the copy happen this frame exactly; readers
     * that only appear after the capture (immediate mode) keep the copy alive for the following frames.
     */
    public static void noteWorldSourceDemand() {
        worldSourceDemandSerial = deferredFrameSerial;
    }

    public static void captureWorldSource() {
        advanceBlurRevision(UiEffectTargets.Domain.CAPTURED_WORLD);
        worldSourceReady = false;
        if (deferredFrameSerial - worldSourceDemandSerial > WORLD_SOURCE_DEMAND_HOLD_FRAMES) {
            // No reader was recorded this frame or in the previous frames: skip the full-frame copy.
            worldSourceReady = false;
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) return;
        RenderTarget framebuffer = minecraft.gameRenderer.mainRenderTarget();
        TextureTarget source = ensureGlassSource(minecraft);
        worldSourceReady = copyMainColor(framebuffer, source);
        // Do not eagerly build a full-frame pyramid here. Real glass bounds are known later
        // during UI replay (or explicitly before a shape clip), so the blur workload can stay local.
    }

    /** Module-only replays changed the HUD backdrop without changing its texture handle. */
    public static void backdropContributionsSubmitted() {
        advanceBlurRevision(UiEffectTargets.Domain.CAPTURED_WORLD);
    }

    public static void invalidateWorldSource() {
        advanceBlurRevision(UiEffectTargets.Domain.CAPTURED_WORLD);
        worldSourceReady = false;
    }

    public static boolean isWorldSourceReady() {
        return worldSourceReady;
    }

    public static TextureTarget ensureKawaseDown(Minecraft minecraft, int level) {
        return ensureKawaseTarget(minecraft, UiEffectTargets.Domain.SURFACE, level);
    }

    public static TextureTarget ensureKawaseUp(Minecraft minecraft, int level) {
        return ensureKawaseTarget(minecraft, UiEffectTargets.Domain.SURFACE, level);
    }

    static TextureTarget ensureKawaseDown(Minecraft minecraft,
                                          int level,
                                          @Nullable GpuTextureView sourceView) {
        return ensureKawaseTarget(minecraft, sourceDomain(sourceView), level);
    }

    static TextureTarget ensureKawaseUp(Minecraft minecraft,
                                        int level,
                                        @Nullable GpuTextureView sourceView) {
        return ensureKawaseTarget(minecraft, sourceDomain(sourceView), level);
    }

    public static MeshBuilder ensureCompositeMesh(int width, int height) {
        if (width <= 0 || height <= 0) return null;
        if (compositeMesh != null && compositeWidth == width && compositeHeight == height) {
            return compositeMesh;
        }

        MeshBuilder mesh = compositeMesh;
        if (mesh == null) {
            mesh = new MeshBuilder(
                    CombatantVertexFormats.POS2_TEXTURE_COLOR,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES,
                    4,
                    6
            );
            compositeMesh = mesh;
        }
        try {
            mesh.begin();
            int i1 = mesh.vec2(0.0, 0.0).raw2(0.0, 1.0).color(255, 255, 255, 255).next();
            int i2 = mesh.vec2(0.0, height).raw2(0.0, 0.0).color(255, 255, 255, 255).next();
            int i3 = mesh.vec2(width, height).raw2(1.0, 0.0).color(255, 255, 255, 255).next();
            int i4 = mesh.vec2(width, 0.0).raw2(1.0, 1.0).color(255, 255, 255, 255).next();
            mesh.quad(i1, i2, i3, i4);
            mesh.end();
        } catch (RuntimeException | Error failure) {
            releaseCachedMeshes();
            throw failure;
        }
        compositeWidth = width;
        compositeHeight = height;
        return compositeMesh;
    }

    static MeshBuilder ensureBlurRegionMesh(int targetWidth, int targetHeight, UiBlurRegion region) {
        if (targetWidth <= 0 || targetHeight <= 0 || region == null) return null;
        return ensureBlurRegionMesh(targetWidth, targetHeight,
                region.x(), region.y(), region.width(), region.height());
    }

    static MeshBuilder ensureBlurRegionMesh(int targetWidth, int targetHeight, int[] scaledRegion) {
        if (targetWidth <= 0 || targetHeight <= 0
                || scaledRegion == null || scaledRegion.length < 4) return null;
        return ensureBlurRegionMesh(targetWidth, targetHeight,
                scaledRegion[0], scaledRegion[1], scaledRegion[2], scaledRegion[3]);
    }

    private static MeshBuilder ensureBlurRegionMesh(int targetWidth, int targetHeight,
                                                    int regionX, int regionY,
                                                    int regionWidth, int regionHeight) {
        int x0 = Math.min(Math.max(regionX, 0), targetWidth - 1);
        int y0 = Math.min(Math.max(regionY, 0), targetHeight - 1);
        long rawRight = (long) regionX + regionWidth;
        long rawTop = (long) regionY + regionHeight;
        int x1 = (int) Math.max((long) x0 + 1L, Math.min(targetWidth, rawRight));
        int y1 = (int) Math.max((long) y0 + 1L, Math.min(targetHeight, rawTop));
        synchronized (BLUR_REGION_MESH_LOCK) {
            for (int index = 0; index < BLUR_REGION_MESHES.size(); index++) {
                BlurRegionMeshEntry entry = BLUR_REGION_MESHES.get(index);
                if (entry.width == targetWidth && entry.height == targetHeight
                        && entry.x == x0 && entry.y == y0
                        && entry.regionWidth == x1 - x0 && entry.regionHeight == y1 - y0) {
                    entry.lastUse = ++blurRegionMeshUseCounter;
                    return entry.mesh;
                }
            }
            BlurRegionMeshEntry slot = null;
            if (BLUR_REGION_MESHES.size() >= BLUR_REGION_MESH_CACHE_LIMIT) {
                int oldestIndex = 0;
                long oldestUse = Long.MAX_VALUE;
                for (int index = 0; index < BLUR_REGION_MESHES.size(); index++) {
                    long use = BLUR_REGION_MESHES.get(index).lastUse;
                    if (use < oldestUse) {
                        oldestUse = use;
                        oldestIndex = index;
                    }
                }
                slot = BLUR_REGION_MESHES.remove(oldestIndex);
                MeshBuilder evicted = slot.mesh;
                slot.mesh = null;
                if (evicted != null) evicted.close();
            }

            MeshBuilder mesh = new MeshBuilder(
                    CombatantVertexFormats.POS2_TEXTURE_COLOR,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES,
                    4,
                    6
            );
            try {
                mesh.begin();
                float left = x0;
                float right = x1;
                float top = targetHeight - y1;
                float bottom = targetHeight - y0;
                float u0 = left / targetWidth;
                float u1 = right / targetWidth;
                float v0 = y0 / (float) targetHeight;
                float v1 = y1 / (float) targetHeight;
                int i1 = mesh.vec2(left, top).raw2(u0, v1).color(255, 255, 255, 255).next();
                int i2 = mesh.vec2(left, bottom).raw2(u0, v0).color(255, 255, 255, 255).next();
                int i3 = mesh.vec2(right, bottom).raw2(u1, v0).color(255, 255, 255, 255).next();
                int i4 = mesh.vec2(right, top).raw2(u1, v1).color(255, 255, 255, 255).next();
                mesh.quad(i1, i2, i3, i4);
                mesh.end();
                if (slot == null) slot = new BlurRegionMeshEntry();
                slot.width = targetWidth;
                slot.height = targetHeight;
                slot.x = x0;
                slot.y = y0;
                slot.regionWidth = x1 - x0;
                slot.regionHeight = y1 - y0;
                slot.lastUse = ++blurRegionMeshUseCounter;
                slot.mesh = mesh;
                BLUR_REGION_MESHES.add(slot);
                return mesh;
            } catch (RuntimeException | Error failure) {
                mesh.close();
                throw failure;
            }
        }
    }

    static int blurRegionMeshCacheSize() {
        synchronized (BLUR_REGION_MESH_LOCK) {
            return BLUR_REGION_MESHES.size();
        }
    }

    static UiBlurRegion blurRegion(@Nullable UiRect bounds,
                                   int framebufferWidth,
                                   int framebufferHeight,
                                   UiBlurQuality quality,
                                   float offsetPx) {
        ViewportContext viewport = ViewportContext.current();
        float logicalWidth = viewport != null ? viewport.width() : framebufferWidth;
        float logicalHeight = viewport != null ? viewport.height() : framebufferHeight;
        // The separable kernel reads up to ceil(3*sigma) pixels on either axis.
        // Reuse the one-level footprint calculation, including its bilinear/AA guard.
        float footprintOffset = quality == UiBlurQuality.FINE ? 3f * offsetPx : offsetPx;
        return UiBlurRegion.fromLogicalBounds(bounds, framebufferWidth, framebufferHeight,
                logicalWidth, logicalHeight, Math.max(1, quality.iterations), footprintOffset);
    }

    public static long currentFrameId() {
        RenderFrameContext context = CombatantRenderSystem.ensureFrameContext();
        return context != null ? context.frameId() : Long.MIN_VALUE;
    }

    public static RenderPhase currentPhase() {
        RenderFrameContext context = CombatantRenderSystem.ensureFrameContext();
        return context != null && context.phase() != null ? context.phase() : RenderPhase.NONE;
    }

    public static int scaleBits(float uiScale) {
        return Float.floatToIntBits(uiScale <= 0.0f ? 1.0f : uiScale);
    }

    public static @Nullable FrameBlurCacheEntry findReusable(
            long frameId,
            RenderPhase phase,
            @Nullable GpuTextureView sourceView,
            @Nullable GpuSampler sourceSampler,
            float screenWidth,
            float screenHeight,
            float uiScale,
            UiBlurQuality blurQuality,
            float offsetPx,
            @Nullable UiBlurRegion requestedRegion) {
        // The underlay can receive more ordinary UI draws between two glass effects in the
        // same frame. Until capture generations are explicit in the pass graph, reusing its
        // earlier blur would be stale. PASS_THROUGH never enters this cache.
        if (!permitsBlurReuse(sourceView)) return null;
        RenderPhase cachePhase = cachePhaseForSource(phase, sourceView);
        float cacheUiScale = cacheScaleForSource(sourceView, uiScale);
        FrameBlurCacheEntry cache = cacheForSource(sourceView);
        return cache.matches(
                blurRevision(sourceView), frameId,
                cachePhase,
                sourceView,
                sourceSampler,
                screenWidth,
                screenHeight,
                cacheUiScale,
                blurQuality,
                offsetPx,
                requestedRegion
        ) ? cache : null;
    }

    public static void remember(
            long frameId,
            RenderPhase phase,
            @Nullable GpuTextureView sourceView,
            @Nullable GpuSampler sourceSampler,
            @Nullable GpuTextureView blurredView,
            @Nullable GpuSampler blurredSampler,
            float screenWidth,
            float screenHeight,
            float uiScale,
            UiBlurQuality blurQuality,
            float offsetPx,
            @Nullable UiBlurRegion region) {
        if (!permitsBlurReuse(sourceView)) return;
        cacheForSource(sourceView).set(
                blurRevision(sourceView), frameId,
                cachePhaseForSource(phase, sourceView),
                sourceView,
                sourceSampler,
                blurredView,
                blurredSampler,
                screenWidth,
                screenHeight,
                cacheScaleForSource(sourceView, uiScale),
                blurQuality,
                offsetPx,
                region
        );
    }

    private static void prepareCapturedWorldBlur(@Nullable UiRect bounds) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || !worldSourceReady) return;

        TextureTarget sourceBuffer = ensureGlassSource(minecraft);
        GpuSampler sourceSampler = PostProcessManager.getSampler();
        if (sourceBuffer == null || sourceSampler == null) return;

        GpuTextureView sourceView = sourceBuffer.getColorTextureView();
        if (sourceView == null) return;

        float uiScale = ViewportContext.getUiScale();
        if (uiScale <= 0.0f) uiScale = 1.0f;
        OrderedUiBatcher.prewarmLiquidGlassBlur(
                minecraft,
                sourceView,
                sourceSampler,
                minecraft.getWindow().getWidth(),
                minecraft.getWindow().getHeight(),
                uiScale,
                bounds
        );
    }

    private static TextureTarget ensureKawaseTarget(Minecraft minecraft,
                                                    UiEffectTargets.Domain sourceDomain,
                                                    int level) {
        if (minecraft == null || level < 0 || level >= UiBlurQuality.ULTRA.iterations) return null;
        // The up pass reuses down[level] after its last read. Only level zero remains
        // live for frame-cache consumers.
        return CombatantRenderSystem.resources().frameTransient(sourceDomain.descriptor(
                minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight(), level));
    }

    /** Obtains the full-resolution pass target in the same revision domain as its source. */
    static TextureTarget ensureFineBlur(int width, int height, GpuTextureView sourceView, boolean vertical) {
        return CombatantRenderSystem.resources().frameTransient(sourceDomain(sourceView)
                .fineDescriptor(width, height, vertical));
    }

    private static RenderPhase cachePhaseForSource(RenderPhase phase, @Nullable GpuTextureView sourceView) {
        if (isUiUnderlaySource(sourceView)) return RenderPhase.HUD_EFFECTS;
        if (isCapturedWorldSource(sourceView)) return RenderPhase.HUD_CAPTURE;
        return phase != null ? phase : RenderPhase.NONE;
    }

    private static float cacheScaleForSource(@Nullable GpuTextureView sourceView, float uiScale) {
        return isCapturedWorldSource(sourceView) || isUiUnderlaySource(sourceView) ? 1.0f : uiScale;
    }

    static boolean isCapturedWorldSource(@Nullable GpuTextureView sourceView) {
        return glassSource != null
                && UiSceneResources.sharesTexture(sourceView, glassSource.getColorTextureView());
    }

    static boolean isUiUnderlaySource(@Nullable GpuTextureView sourceView) {
        return uiUnderlay != null
                && UiSceneResources.sharesTexture(sourceView, uiUnderlay.getColorTextureView());
    }

    static boolean isCurrentTargetSnapshotSource(@Nullable GpuTextureView sourceView) {
        return sourceView != null
                && UiSceneResources.isCurrentTargetSnapshot(sourceView);
    }

    private static UiEffectTargets.Domain sourceDomain(@Nullable GpuTextureView sourceView) {
        if (isUiUnderlaySource(sourceView)) return UiEffectTargets.Domain.UI_UNDERLAY;
        if (isCurrentTargetSnapshotSource(sourceView)) return UiEffectTargets.Domain.CURRENT_TARGET;
        if (isCapturedWorldSource(sourceView)) return UiEffectTargets.Domain.CAPTURED_WORLD;
        return UiEffectTargets.Domain.SURFACE;
    }

    static String blurSourceDomain(@Nullable GpuTextureView sourceView) {
        return sourceDomain(sourceView).key;
    }

    static @Nullable UiComputeBlurBackend.Result tryComputeBlur(
            @Nullable GpuTextureView sourceView,
            @Nullable GpuSampler sourceSampler,
            int screenWidth,
            int screenHeight,
            int iterations,
            float offsetPx,
            UiBlurRegion region) {
        if (sourceView == null || sourceSampler == null || region == null) return null;
        RhiResourceBarrier.Stage producerStage =
                isCapturedWorldSource(sourceView) || isCurrentTargetSnapshotSource(sourceView)
                        ? RhiResourceBarrier.Stage.TRANSFER
                        : RhiResourceBarrier.Stage.GRAPHICS;
        return COMPUTE_BLUR.tryBlur(
                CombatantRenderSystem.rhi(),
                blurSourceDomain(sourceView),
                sourceView, sourceSampler, producerStage,
                Math.max(1, screenWidth), Math.max(1, screenHeight),
                Math.max(1, iterations), offsetPx, region);
    }

    /**
     * Drops every backend-owned/static UI blur handle at an RHI generation boundary.
     * Physical TextureTargets remain owned by the old RenderResourceManager and are destroyed
     * there; this method only prevents stale GL/Vulkan views from crossing into the new backend.
     */
    public static void onBackendChanged() {
        UiSpatialBackdropPass.clear();
        UiPbrTextureSets.close();
        COMPUTE_BLUR.close();
        releaseCachedMeshes();
        effects = null;
        glassSource = null;
        uiUnderlay = null;
        UiSceneResources.beginFrame();
        glassOverlay = null;
        activeUiUnderlayLayer = null;
        activeUiUnderlayFrame = Long.MIN_VALUE;
        worldSourceReady = false;
        blurBeforeNextShapeClipRequested = false;
        pendingClipBlurFullFrame = false;
        pendingClipBlurBounds = null;
        UI_UNDERLAY_REQUESTED.clear();
        UiSurfaceCompositor.discardTransientState();
        BLUR_REVISIONS.advanceAll();
        SURFACE_FRAME_CACHE.clear();
        CAPTURED_WORLD_FRAME_CACHE.clear();
        UI_UNDERLAY_FRAME_CACHE.clear();
    }

    static void releaseCachedMeshes() {
        MeshBuilder composite = compositeMesh;
        compositeMesh = null;
        compositeWidth = -1;
        compositeHeight = -1;
        try {
            if (composite != null) composite.close();
        } finally {
            clearBlurRegionMeshes();
        }
    }

    private static void clearBlurRegionMeshes() {
        synchronized (BLUR_REGION_MESH_LOCK) {
            if (BLUR_REGION_MESHES.isEmpty()) return;
            var builders = new ArrayList<MeshBuilder>(BLUR_REGION_MESHES.size());
            for (BlurRegionMeshEntry entry : BLUR_REGION_MESHES) {
                if (entry.mesh != null) builders.add(entry.mesh);
            }
            BLUR_REGION_MESHES.clear();
            RuntimeException failure = null;
            for (MeshBuilder builder : builders) {
                try {
                    builder.close();
                } catch (RuntimeException closeFailure) {
                    if (failure == null) failure = closeFailure;
                    else failure.addSuppressed(closeFailure);
                }
            }
            if (failure != null) throw failure;
        }
    }

    private static @Nullable UiRect union(@Nullable UiRect a, @Nullable UiRect b) {
        if (a == null) return b;
        if (b == null) return a;
        float left = Math.min(a.x(), b.x());
        float top = Math.min(a.y(), b.y());
        float right = Math.max(a.x() + a.width(), b.x() + b.width());
        float bottom = Math.max(a.y() + a.height(), b.y() + b.height());
        return new UiRect(left, top, right - left, bottom - top);
    }

    private static FrameBlurCacheEntry cacheForSource(@Nullable GpuTextureView sourceView) {
        if (isUiUnderlaySource(sourceView)) return UI_UNDERLAY_FRAME_CACHE;
        return isCapturedWorldSource(sourceView) ? CAPTURED_WORLD_FRAME_CACHE : SURFACE_FRAME_CACHE;
    }
}
