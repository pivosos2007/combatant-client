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
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.command.UiCommandStats;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.pipeline.ui.UiBlurPipelines;
import combatant.client.render.engine.pipeline.ui.UiGlassPipelines;
import combatant.client.render.engine.pipeline.ui.UiGlassVisualPipelines;
import combatant.client.render.engine.pipeline.ui.UiMaterialPipelines;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.batch.UiRenderDescriptor;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendSpec;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.draw.impl.UiGlassStackRegions;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectLowering;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectPipelines;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.renderer.ui.impl.UiClimateField;
import combatant.client.render.engine.renderer.ui.impl.UiComputeBlurBackend;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.text.GlyphFont;
import combatant.client.render.engine.text.TextCommandBuffer;
import combatant.client.render.engine.text.TextRenderSystem;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiGlassVisual;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import combatant.client.render.engine.uniform.impl.MsdfTextUniforms;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.engine.uniform.impl.UiGlassFrameUniforms;
import combatant.client.render.engine.uniform.impl.UiGlassStackUniforms;
import combatant.client.render.engine.uniform.impl.UiGlassVisualUniforms;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.Projection;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Records UI drawing operations in submission order. */
public final class OrderedUiBatcher {
    private static final OrderedUiBatcher LIQUID_GLASS_PREWARMER = new OrderedUiBatcher();
    private static final ShaderUniformBindings.Block UI_BLUR_BLOCK = ShaderUniformBindings.block("UIBlur");
    private static final ShaderUniformBindings.Block UI_BLEND_BLOCK = ShaderUniformBindings.block("UIBlend");
    private static final ShaderUniformBindings.Block UI_BACKDROP_BLOCK = ShaderUniformBindings.block("UIBackdrop");
    private static final ShaderUniformBindings.Writer UI_BLUR = UI_BLUR_BLOCK.writer();
    private static final ShaderUniformBindings.Writer UI_BLEND = UI_BLEND_BLOCK.writer();
    private static final ShaderUniformBindings.Writer UI_BACKDROP = UI_BACKDROP_BLOCK.writer();
    private static final int PREWARM_BATCHES_PER_TYPE = Math.max(1,
            Integer.getInteger("combatant.render.prewarm.uiBatchesPerType", 4));
    private static final int PREWARM_TEXT_BATCHES = Math.max(1,
            Integer.getInteger("combatant.render.prewarm.textBatches", 8));
    private static final int PREWARM_SMALL_VERTICES = Math.max(64,
            Integer.getInteger("combatant.render.prewarm.smallBatchVertices", 256));
    private static final int PREWARM_SMALL_INDICES = Math.max(96,
            Integer.getInteger("combatant.render.prewarm.smallBatchIndices", 512));
    final ObjectArrayList<Object> order = new ObjectArrayList<>(128);
    private final java.util.IdentityHashMap<UiRenderDescriptor, DrawPool> poolByDescriptor = new java.util.IdentityHashMap<>();
    private final ObjectArrayList<DrawPool> pools = new ObjectArrayList<>();

    private static final class DrawPool extends ObjectArrayList<DrawBatch> {
        int cursor;
    }

    private DrawPool poolFor(UiRenderDescriptor descriptor) {
        DrawPool pool = poolByDescriptor.get(descriptor);
        if (pool == null) {
            pool = new DrawPool();
            poolByDescriptor.put(descriptor, pool);
            pools.add(pool);
        }
        return pool;
    }
    final ObjectArrayList<ItemBatch> itemPool = new ObjectArrayList<>(32);
    private final TextCommandBuffer textCommands = new TextCommandBuffer();
    private UiBlurPlan localBlurPlan;
    private boolean localBlurPlanReady;
    final ObjectArrayList<ItemBatch> itemPreparationScratch = new ObjectArrayList<>(16);
    int itemPoolCursor;
    boolean active;
    boolean flushing;
    @Nullable GpuTextureView sharedBlurSourceView;
    private long sharedBlurRevision;
    @Nullable GpuSampler sharedBlurSourceSampler;
    @Nullable GpuTextureView sharedBlurredView;
    @Nullable GpuSampler sharedBlurredSampler;
    UiBlurQuality sharedBlurQuality = UiBlurQuality.DEFAULT;
    float sharedBlurOffsetPx = UiBlurQuality.DEFAULT_OFFSET_PX;
    @Nullable UiBlurRegion sharedBlurRegion;
    private final UiClipDecision.Probe clipDecision = new UiClipDecision.Probe();
    UiLayer replayLayer;
    boolean hudBackdropContribution;

    private boolean hasEffectBatches;
    private boolean hasTablePaintBatches;
    private final UiRendererSubsystem owner;
    private final UiBatchStats stats;
    private UiSubmissionPins submissionPins;

    private OrderedUiBatcher() {
        owner = null;
        stats = new UiBatchStats();
    }

    public OrderedUiBatcher(UiRendererSubsystem owner) {
        this.owner = java.util.Objects.requireNonNull(owner, "owner");
        this.stats = owner.batchStats();
    }

    UiBatchStats stats() {
        return stats;
    }

    public void recycleAfterDeferred() {
        owner.recycle(this);
    }

    /** Takes an independent pin for the current ordered recording, before its draw is encoded. */
    public void retainSubmissionBorrow(
            combatant.client.render.engine.rhi.resource.RenderResourceManager resources,
            AutoCloseable borrow) {
        if (!active || flushing) throw new IllegalStateException("UI borrow requires an active recording");
        if (submissionPins == null) submissionPins = new UiSubmissionPins();
        submissionPins.retain(resources, borrow);
    }

    boolean prepareSubmissionBorrows() {
        if (submissionPins == null || submissionPins.isEmpty()) return true;
        if (order.isEmpty()) {
            submissionPins.discard();
            return true;
        }
        return CombatantRenderSystem.lifecycle() == combatant.client.render.engine.core.FrameLifecycle.RECORDING
                && submissionPins.transferTo(CombatantRenderSystem.resources());
    }

    public static void prewarmLiquidGlassBlur(Minecraft mc,
                                                @Nullable GpuTextureView sourceView,
                                                @Nullable GpuSampler sourceSampler,
                                                float screenW,
                                                float screenH,
                                                float uiScale,
                                                @Nullable UiRect blurBounds) {
        if (mc == null || sourceView == null || sourceSampler == null) return;
        LIQUID_GLASS_PREWARMER.resetSharedBlur();
        LIQUID_GLASS_PREWARMER.prepareSharedBlurInternal(
                mc,
                sourceView,
                sourceSampler,
                screenW,
                screenH,
                uiScale,
                UiBlurQuality.GLASS,
                UiBlurQuality.GLASS_OFFSET_PX,
                blurBounds,
                true
        );
        LIQUID_GLASS_PREWARMER.resetSharedBlur();
    }

    public int prewarmMeshPools() {
        int warmed = 0;
        for (UiRenderDescriptor type : UiBatchDescriptors.PREWARM) {
            ObjectArrayList<DrawBatch> pool = poolFor(type);
            while (pool.size() < PREWARM_BATCHES_PER_TYPE) {
                pool.add(new DrawBatch(type));
            }
            for (int i = 0; i < PREWARM_BATCHES_PER_TYPE; i++) {
                MeshBuilder mesh = pool.get(i).mesh;
                if (i == 0) mesh.prewarmDefaultCapacity();
                else mesh.reserve(PREWARM_SMALL_VERTICES, PREWARM_SMALL_INDICES);
                warmed++;
            }
        }

        warmed += textCommands.prewarm(PREWARM_TEXT_BATCHES, UiTextPipelines.UI_TEXT_MSDF_FAST);
        while (itemPool.size() < PREWARM_TEXT_BATCHES) {
            itemPool.add(new ItemBatch());
        }
        return warmed;
    }

    public void begin() {
        resetOrder();
        resetSharedBlur();
        hudBackdropContribution = owner != null && owner.isHudBackdropContributionRecording();
        active = true;
        stats.setActive(true);
    }

    public boolean isActive() {
        return active;
    }

    public boolean isFlushing() {
        return flushing;
    }

    public boolean hasPendingWork() {
        return !order.isEmpty();
    }

    /** Early conservative cull before queue, mesh, texture, blur, capture or table admission. */
    public static boolean emptyClipAtRecording() {
        if (RenderState.rendering3D) return false;
        return UiClipDecision.emptyIntersection(ClipFunction.currentSnapshot(),
                ScissorFunction.currentSnapshot(), ViewportContext.currentOrNull());
    }

    private long emptyClipCheckId = Long.MIN_VALUE;
    private long emptyScissorCheckId = Long.MIN_VALUE;
    private ViewportContext emptyClipCheckViewport;
    private boolean emptyClipCheckResult;

    /** Instance-cached empty clip check; clip/scissor snapshots are immutable and carry unique ids. */
    public boolean culledEmptyClip() {
        if (RenderState.rendering3D) return false;
        UiClipSnapshot clip = ClipFunction.currentSnapshot();
        if (!clip.active()) return false;
        UiScissorSnapshot scissor = ScissorFunction.currentSnapshot();
        ViewportContext viewport = ViewportContext.currentOrNull();
        boolean empty;
        if (emptyClipCheckId == clip.id() && emptyScissorCheckId == scissor.id()
                && emptyClipCheckViewport == viewport) {
            empty = emptyClipCheckResult;
        } else {
            empty = UiClipDecision.emptyIntersection(clip, scissor, viewport);
            emptyClipCheckId = clip.id();
            emptyScissorCheckId = scissor.id();
            emptyClipCheckViewport = viewport;
            emptyClipCheckResult = empty;
        }
        if (!empty) return false;
        CombatantRenderSystem.ui().frameCost().recordEmptyClipSkip();
        return true;
    }

    private UiEffectChain currentEffects() {
        return owner == null ? UiEffectChain.NONE : owner.drawContext().effects().snapshot();
    }

    private UiEffectChain captureEffects(UiRenderDescriptor type, UiClipSnapshot clip) {
        UiEffectChain effects = currentEffects();
        if (effects.active()) {
            UiSurfaceEffectPipelines.requireSupported(type.pipelineFor(clip));
            hasEffectBatches = true;
        }
        return effects;
    }

    public DrawBatch getOrCreateMaterial(UiRenderDescriptor type,
            combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec.Mode mode,
            combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source source,
            combatant.client.render.engine.ui.geometry.UiRect bounds) {
        if (!active) return null;
        if (culledEmptyClip()) return null;
        UiScissorSnapshot scissor = ScissorFunction.currentSnapshot();
        UiClipSnapshot clip = ClipFunction.currentSnapshot();
        UiEffectChain effects = captureEffects(type, clip);
        if (!order.isEmpty() && order.get(order.size() - 1) instanceof DrawBatch last
                && last.effectChain == effects && last.type == type && (!type.usesMaterialTexture() || last.materialMode == mode)
                && last.materialLightingSource == source
                && java.util.Objects.equals(last.scissorSnapshot, scissor)
                && java.util.Objects.equals(last.clipSnapshot, clip)
                && (!type.requiresMaterialScene() || !overlaps(last.glassBounds, bounds))) {
            includeMaterialRasterBounds(last, bounds);
            last.includeGlassBounds(bounds);
            return last;
        }
        if (UiBatchRasterBounds.isReorderableMaterial(type) && !effects.active()
                && scissor != null && clip != null && scissor.id() == 0L && clip.id() == 0L && bounds != null) {
            float left = bounds.x();
            float top = bounds.y();
            float right = left + bounds.width();
            float bottom = top + bounds.height();
            if (UiBatchRasterBounds.valid(left, top, right, bottom)) {
                DrawBatch earlier = UiBatchRasterBounds.findMaterial(order, type, mode, source, scissor, clip,
                        effects, left, top, right, bottom, null);
                if (earlier != null) {
                    includeMaterialRasterBounds(earlier, bounds);
                    earlier.includeGlassBounds(bounds);
                    return earlier;
                }
            }
        }

        DrawBatch batch = obtain(type);
        batch.begin(null, null, scissor, clip);
        batch.effectChain = effects;
        batch.materialMode = mode;
        batch.materialLightingSource = source;
        setMaterialRasterBounds(batch, bounds);
        batch.includeGlassBounds(bounds);
        order.add(batch);
        return batch;
    }

    private static void setMaterialRasterBounds(DrawBatch batch, combatant.client.render.engine.ui.geometry.UiRect bounds) {
        if (bounds == null) {
            batch.rasterBounds.clear();
            return;
        }
        float left = bounds.x();
        float top = bounds.y();
        batch.rasterBounds.set(left, top, left + bounds.width(), top + bounds.height());
    }

    private static void includeMaterialRasterBounds(DrawBatch batch, combatant.client.render.engine.ui.geometry.UiRect bounds) {
        if (bounds == null) return;
        float left = bounds.x();
        float top = bounds.y();
        batch.rasterBounds.include(left, top, left + bounds.width(), top + bounds.height());
    }

    private static boolean overlaps(combatant.client.render.engine.ui.geometry.UiRect a,
                                    combatant.client.render.engine.ui.geometry.UiRect b) {
        return a != null && b != null && a.x() < b.x() + b.width() && b.x() < a.x() + a.width()
                && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
    }

    public DrawBatch getOrCreate(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler) {
        if (!active) return null;
        if (culledEmptyClip()) return null;
        UiScissorSnapshot scissor = ScissorFunction.currentSnapshot();
        UiClipSnapshot clip = ClipFunction.currentSnapshot();
        UiEffectChain effects = captureEffects(type, clip);
        if (!order.isEmpty()) {
            Object last = order.get(order.size() - 1);
            if (last instanceof DrawBatch drawBatch && drawBatch.effectChain == effects && drawBatch.canMerge(type, view, sampler, scissor, clip)) {
                drawBatch.rasterBounds.clear();
                return drawBatch;
            }
        }
        return beginDrawBatch(type, view, sampler, scissor, clip, effects);
    }

    /** Table gradients are ordered geometry. The immutable CPU stops survive deferred replay. */
    public DrawBatch getOrCreateGradient(combatant.client.render.engine.ui.material.UiGradientStops stops) {
        return getOrCreateGradient(stops, null);
    }

    /** Full analytic geometry keeps all payload vectors; only equal resolved domains may batch. */
    public DrawBatch getOrCreateGradient(combatant.client.render.engine.ui.material.UiGradientStops stops,
                                         combatant.client.render.engine.ui.material.UiGradient.Parameters domain) {
        return getOrCreateTablePaint(java.util.Objects.requireNonNull(stops, "gradient stops"), domain, null);
    }

    /** The immutable material and stop sequence are independent batch keys. */
    public DrawBatch getOrCreateShaderMaterial(combatant.client.render.engine.ui.material.UiShaderMaterialSpec material) {
        return getOrCreateShaderMaterial(material, null, null);
    }

    public DrawBatch getOrCreateShaderMaterial(combatant.client.render.engine.ui.material.UiShaderMaterialSpec material,
            combatant.client.render.engine.ui.material.UiGradientStops stops,
            combatant.client.render.engine.ui.material.UiGradient.Parameters domain) {
        java.util.Objects.requireNonNull(material, "shader material");
        if (!material.texturesBound()) throw new IllegalArgumentException("Unbound material texture requests");
        return getOrCreateTablePaint(stops, domain, material);
    }

    private DrawBatch getOrCreateTablePaint(combatant.client.render.engine.ui.material.UiGradientStops stops,
            combatant.client.render.engine.ui.material.UiGradient.Parameters domain,
            combatant.client.render.engine.ui.material.UiShaderMaterialSpec material) {
        if (stops == null && domain != null) throw new IllegalArgumentException("Gradient domain without stops");
        if (!active) return null;
        if (RenderState.rendering3D)
            throw new IllegalArgumentException("Table paint does not admit world rendering yet");
        if (culledEmptyClip()) return null;
        UiScissorSnapshot scissor = ScissorFunction.currentSnapshot();
        UiClipSnapshot clip = ClipFunction.currentSnapshot();
        UiEffectChain effects = captureEffects(UiBatchDescriptors.PRIMITIVE, clip);
        boolean scene = material != null && material.scene() != null;
        if (scene && material.sceneSource() == combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source.CAPTURED_SCENE)
            UiBlurResources.noteWorldSourceDemand();
        // Each scene read observes the ordered destination including preceding material draws.
        if (!scene && !order.isEmpty() && order.get(order.size() - 1) instanceof DrawBatch last
                && last.type == UiBatchDescriptors.PRIMITIVE && last.gradientStops == stops
                && combatant.client.render.engine.ui.material.UiShaderMaterialSpec.sameBatchBinding(last.shaderMaterial, material)
                && java.util.Objects.equals(last.gradientDomain, domain)
                && last.effectChain == effects && last.scissorSnapshot.id() == scissor.id()
                && last.clipSnapshot.id() == clip.id()) return last;
        DrawBatch batch = beginDrawBatch(UiBatchDescriptors.PRIMITIVE, null, null, scissor, clip, effects);
        batch.gradientStops = stops;
        batch.gradientDomain = domain;
        batch.shaderMaterial = material;
        hasTablePaintBatches = true;
        return batch;
    }

    /**
     * Records flat, source-independent geometry. Bounds must cover every emitted
     * raster vertex, including stroke and AA support, in the active UI coordinate space.
     */
    public DrawBatch getOrCreateGeometry(UiRenderDescriptor type, double left, double top,
                                         double right, double bottom) {
        if (!active) return null;
        if (culledEmptyClip()) return null;
        UiCommandStats metrics = null;
        if (owner != null) {
            owner.beginFrame(CombatantRenderSystem.currentContext());
            metrics = owner.semanticCommands().stats();
        }
        float x0 = (float) left, y0 = (float) top, x1 = (float) right, y1 = (float) bottom;
        if (currentEffects().active() || hudBackdropContribution || RenderState.rendering3D || RenderWarpStack.active()
                || !UiBatchRasterBounds.supports(type) || !UiBatchRasterBounds.valid(x0, y0, x1, y1)) {
            return geometryFallback(type, metrics);
        }
        UiScissorSnapshot scissor = ScissorFunction.currentSnapshot();
        UiClipSnapshot clip = ClipFunction.currentSnapshot();
        if (scissor.id() != 0L || clip.id() != 0L) return geometryFallback(type, metrics);
        if (!order.isEmpty()) {
            Object last = order.get(order.size() - 1);
            if (last instanceof DrawBatch batch && !batch.effectChain.active() && batch.canMerge(type, null, null, scissor, clip)) {
                batch.rasterBounds.include(x0, y0, x1, y1);
                if (metrics != null) metrics.recordGeometryAdjacent(false);
                return batch;
            }
            DrawBatch earlier = UiBatchRasterBounds.find(order, type, x0, y0, x1, y1, metrics);
            if (earlier != null) {
                earlier.rasterBounds.include(x0, y0, x1, y1);
                if (metrics != null) metrics.recordGeometryReorder();
                return earlier;
            }
        }
        DrawBatch batch = beginDrawBatch(type, null, null, scissor, clip, UiEffectChain.NONE);
        batch.rasterBounds.set(x0, y0, x1, y1);
        if (metrics != null) metrics.recordGeometryCreated(false);
        return batch;
    }

    private DrawBatch geometryFallback(UiRenderDescriptor type, UiCommandStats metrics) {
        int previousSize = order.size();
        DrawBatch batch = getOrCreate(type, null, null);
        if (batch != null && metrics != null) {
            if (order.size() == previousSize) metrics.recordGeometryAdjacent(true);
            else metrics.recordGeometryCreated(true);
        }
        return batch;
    }

    private DrawBatch beginDrawBatch(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler,
                                     UiScissorSnapshot scissor, UiClipSnapshot clip, UiEffectChain effects) {
        DrawBatch batch = obtain(type);
        batch.begin(view, sampler, scissor, clip);
        batch.effectChain = effects;
        order.add(batch);
        return batch;
    }

    public DrawBatch getOrCreateBlur(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler,
                                     UiBlurQuality quality, float offsetPx) {
        UiBackdropRequest backdropRequest = type.usesPreparedGlass()
                ? UiBackdropRequest.capturedSceneGlass(null, quality, offsetPx)
                : UiBackdropRequest.currentTargetBlur(null, quality, offsetPx);
        return getOrCreateBlur(type, view, sampler, quality, offsetPx, backdropRequest);
    }

    public DrawBatch getOrCreateBlur(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler,
                                     UiBlurQuality quality, float offsetPx,
                                     UiBackdropRequest backdropRequest) {
        return getOrCreateBlur(type, view, sampler, quality, offsetPx, backdropRequest,
                UiBackdropBlendSpec.NORMAL);
    }

    public DrawBatch getOrCreateBlur(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler,
                                     UiBlurQuality quality, float offsetPx,
                                     UiBackdropRequest backdropRequest,
                                     UiBackdropBlendSpec backdropBlend) {
        return getOrCreateBlur(type, view, sampler, quality, offsetPx, backdropRequest,
                backdropBlend, UiGlassVisual.DEFAULT);
    }

    public DrawBatch getOrCreateBlur(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler,
                                     UiBlurQuality quality, float offsetPx,
                                     UiBackdropRequest backdropRequest,
                                     UiBackdropBlendSpec backdropBlend, UiGlassVisual visual) {
        if (!active) return null;
        if (culledEmptyClip()) return null;
        if (currentEffects().active()) throw new IllegalStateException("Surface effects on blur/glass shapes require capture lowering");
        UiGlassVisual normalizedVisual = visual != null ? visual : UiGlassVisual.DEFAULT;
        if (type != UiBatchDescriptors.LIQUID_GLASS && normalizedVisual.custom()) {
            throw new IllegalArgumentException("Custom glass visuals require LIQUID_GLASS geometry");
        }
        UiBackdropRequest normalizedBackdrop = backdropRequest != null
                ? backdropRequest
                : UiBackdropRequest.NONE;
        UiBackdropBlendSpec normalizedBlend = backdropBlend != null
                ? backdropBlend
                : UiBackdropBlendSpec.NORMAL;
        if (normalizedBackdrop.requiresCapturedScene()) {
            UiBlurResources.noteWorldSourceDemand();
        }
        if (type == UiBatchDescriptors.LIQUID_GLASS
                && normalizedBackdrop.requiresUiUnderlayCapture()) {
            UiBlurResources.requestUiUnderlay(UiDeferredScheduler.layerForCurrentPhase(false));
        }
        UiScissorSnapshot scissor = ScissorFunction.currentSnapshot();
        UiClipSnapshot clip = ClipFunction.currentSnapshot();
        UiBlurQuality normalizedQuality = quality != null ? quality : UiBlurQuality.DEFAULT;
        float normalizedOffset = Float.isFinite(offsetPx) ? Math.max(0.0f, offsetPx) : UiBlurQuality.DEFAULT_OFFSET_PX;
        if (!order.isEmpty()) {
            Object last = order.get(order.size() - 1);
            if (last instanceof DrawBatch drawBatch
                    && drawBatch.glassVisual.equals(normalizedVisual)
                    && drawBatch.canMergeBlur(type, view, sampler, normalizedQuality, normalizedOffset,
                    normalizedBackdrop, normalizedBlend, scissor, clip)) {
                return drawBatch;
            }

        }
        DrawBatch batch = obtain(type);
        batch.beginBlur(view, sampler, normalizedQuality, normalizedOffset, normalizedBackdrop, normalizedBlend,
                scissor, clip);
        batch.glassVisual = normalizedVisual;
        order.add(batch);
        return batch;
    }

    public DrawBatch getOrCreateMsdf(GpuTextureView view, GpuSampler sampler, float pxRange, int atlasWidth, int atlasHeight) {
        if (!active) return null;
        if (culledEmptyClip()) return null;
        UiScissorSnapshot scissor = ScissorFunction.currentSnapshot();
        UiClipSnapshot clip = ClipFunction.currentSnapshot();
        UiEffectChain effects = captureEffects(UiBatchDescriptors.SVG_MSDF, clip);
        if (!order.isEmpty()) {
            Object last = order.get(order.size() - 1);
            if (last instanceof DrawBatch drawBatch && drawBatch.effectChain == effects && drawBatch.canMergeMsdf(view, sampler, pxRange, atlasWidth, atlasHeight, scissor, clip)) {
                return drawBatch;
            }

        }
        DrawBatch batch = obtain(UiBatchDescriptors.SVG_MSDF);
        batch.beginMsdf(view, sampler, pxRange, atlasWidth, atlasHeight, scissor, clip);
        batch.effectChain = effects;
        order.add(batch);
        return batch;
    }

    public ItemBatch getOrCreateItemBatch(@Nullable GuiGraphicsExtractor context) {
        if (!active) return null;
        if (culledEmptyClip()) return null;
        UiEffectChain effects = currentEffects();
        if (effects.active()) hasEffectBatches = true;
        ScreenRectangle scissor = context != null ? context.scissorStack.peek() : null;
        UiClipSnapshot clip = ClipFunction.currentSnapshot();
        UiScissorSnapshot recordedScissor = ScissorFunction.currentSnapshot();
        if (!order.isEmpty()) {
            Object last = order.get(order.size() - 1);
            if (last instanceof ItemBatch itemBatch && itemBatch.canMerge(context, scissor, clip, recordedScissor, effects)) {
                return itemBatch;
            }
        }
        ItemBatch batch = obtainItemBatch();
        batch.begin(context, scissor, clip, recordedScissor, effects);
        order.add(batch);
        return batch;
    }

    boolean appendTextMesh(String label, GlyphFont font, MeshBuilder source,
                           RenderPipeline pipeline, TextPlacementMode placement) {
        if (flushing || font == null || source == null || pipeline == null) return false;
        UiEffectChain effects = currentEffects();
        if (!active) {
            if (effects.active()) throw new IllegalStateException("Surface effect text requires an ordered UI recording");
            return false;
        }
        if (culledEmptyClip()) return true;
        if (source.isBuilding()) source.end();
        if (source.getIndicesCount() <= 0) return true;
        TextPlacementMode normalizedPlacement = placement != null ? placement : TextPlacementMode.UI;
        if (effects.active()) {
            if (normalizedPlacement.world()) throw new IllegalStateException("Surface effects require logical UI text placement");
            UiSurfaceEffectPipelines.requireSupported(pipeline);
            hasEffectBatches = true;
        }
        textCommands.append(order, label, font, source, pipeline, normalizedPlacement,
                ScissorFunction.currentSnapshot(), ClipFunction.currentSnapshot(), effects);
        return true;
    }

    DrawBatch obtain(UiRenderDescriptor type) {
        DrawPool pool = poolFor(type);
        int cursor = pool.cursor;
        DrawBatch batch;
        if (cursor < pool.size()) {
            batch = pool.get(cursor);
        } else {
            batch = new DrawBatch(type);
            pool.add(batch);
        }
        pool.cursor = cursor + 1;
        return batch;
    }

    ItemBatch obtainItemBatch() {
        int cursor = itemPoolCursor;
        ItemBatch batch;
        if (cursor < itemPool.size()) {
            batch = itemPool.get(cursor);
        } else {
            batch = new ItemBatch();
            itemPool.add(batch);
        }
        itemPoolCursor = cursor + 1;
        return batch;
    }

    public int pendingBatchCount() {
        return order.size();
    }

    public void flush(boolean finish) {
        if (!active) return;
        if (this == owner.batcher() && UiDeferredScheduler.shouldDefer()) {
            deferCurrent(finish);
            return;
        }
        owner.submitOrdered(this, finish);
    }

    /** Executes a compiler-owned capture-dependent ordered sequence. Never call directly from facade code. */
    void executeCaptureAware(boolean finish) {
        if (!active) return;
        flushing = true;
        UiCaptureDrawStream stream = UiCaptureDrawStream.open(order.size());
        List<RhiDrawCommand> pendingDraws = stream.ordinary();
        try {
            if (order.isEmpty()) {
                stats.noteEmpty(active, poolTotal());
                if (finish) {
                    resetSharedBlur();
                    active = false;
                    stats.setActive(false);
                }
                return;
            }

            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                stats.noteFailure("mc null");
                resetOrder();
                resetSharedBlur();
                if (finish) {
                    active = false;
                    stats.setActive(false);
                }
                return;
            }
            RenderTarget fb = mc.gameRenderer.mainRenderTarget();
            if (fb == null) {
                stats.noteFailure("framebuffer null");
                resetOrder();
                resetSharedBlur();
                if (finish) {
                    active = false;
                    stats.setActive(false);
                }
                return;
            }
            GpuTextureView mainColorView = fb.getColorTextureView();
            if (mainColorView == null) {
                stats.noteFailure("framebuffer color view null");
                resetOrder();
                resetSharedBlur();
                if (finish) {
                    active = false;
                    stats.setActive(false);
                }
                return;
            }
            UiGlassStackRegions drawnGlassRegions = new UiGlassStackRegions();
            // Only lower lenses that actually precede and intersect an opted-in stacked
            // lens need a second draw. This avoids an extra fullscreen glass overlay for
            // a lone MediaPlayer/TargetHUD, even when its Stacked switch is enabled.
            Set<DrawBatch> overlayContributors = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int upperIndex = 0; upperIndex < order.size(); upperIndex++) {
                Object upperEntry = order.get(upperIndex);
                if (!(upperEntry instanceof DrawBatch upper)
                        || captureDecision(upper).empty()
                        || !isGlassLens(upper)
                        || upper.backdropRequest.sceneSource() != UiBackdropRequest.SceneSource.STACKED_LENSES)
                    continue;
                for (int lowerIndex = 0; lowerIndex < upperIndex; lowerIndex++) {
                    Object lowerEntry = order.get(lowerIndex);
                    if (lowerEntry instanceof DrawBatch lower
                            && !captureDecision(lower).empty()
                            && isGlassLens(lower)
                            && UiGlassStackRegions.overlaps(lower.glassBounds, upper.glassBounds)) {
                        overlayContributors.add(lower);
                    }
                }
            }
            TextureTarget glassOverlay = !overlayContributors.isEmpty()
                    ? UiBlurResources.ensureGlassOverlay(mc) : null;
            GpuTextureView glassOverlayView = glassOverlay != null ? glassOverlay.getColorTextureView() : null;
            boolean glassOverlayDrawn = false;
            GpuTextureView uiUnderlayView = resolveUiUnderlayView(mc);
            GpuTextureView secondaryReplayView = hudBackdropContribution
                    ? resolveHudBackdropView(mc)
                    : uiUnderlayView;
            if (UiSceneResources.sharesTexture(glassOverlayView, mainColorView)
                    || UiSceneResources.sharesTexture(glassOverlayView, uiUnderlayView)
                    || UiSceneResources.sharesTexture(glassOverlayView, secondaryReplayView)
                    || UiBlurResources.isCapturedWorldSource(glassOverlayView)) {
                glassOverlayView = null;
            }

            // Deferred UI items are prepared once at the GuiRenderer preparation boundary.
            // Immediate batchers can still contain items (screen/addon paths), but even there
            // atlas preparation belongs at the start of the batcher -- never in the middle of
            // ordered replay between liquid-glass/clip draws.
            if (!UiDeferredScheduler.isDraining()) {
                itemPreparationScratch.clear();
                collectItemBatches(itemPreparationScratch);
                try {
                    ItemBatchRenderer.prepareUiItems(itemPreparationScratch);
                } finally {
                    itemPreparationScratch.clear();
                }
            }

            float screenW = mc.getWindow().getWidth();
            float screenH = mc.getWindow().getHeight();
            float uiScale = ViewportContext.getUiScale();
            if (uiScale <= 0.0f) uiScale = 1.0f;
            // One compute update per Combatant frame, shared by all UI climate draws.
            GpuTextureView climateFieldView = hasClimateBatches()
                    ? UiClimateField.update(screenW, screenH) : null;
            com.mojang.renderpearl.api.buffers.GpuBufferSlice uiBatch = null;
            resetSharedBlur();

            boolean hasCapturedSceneBackdrop = false;
            for (Object orderedEntry : order) {
                if (orderedEntry instanceof DrawBatch orderedBatch
                        && !captureDecision(orderedBatch).empty()
                        && (orderedBatch.requiresShaderCapturedScene() || orderedBatch.backdropRequest.requiresCapturedScene()
                        || (orderedBatch.type.requiresMaterialScene() && orderedBatch.materialLightingSource ==
                        combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source.CAPTURED_SCENE))) {
                    hasCapturedSceneBackdrop = true;
                    break;
                }
            }

            GpuTextureView liquidSourceView = null;
            GpuSampler liquidSourceSampler = null;

            int drawCalls = 0;
            int vertices = 0;
            int indices = 0;

            TextureTarget fxBuffer = null;
            GpuTextureView fxView = null;
            GpuSampler fxSampler = null;
            MeshBuilder fxCompositeMesh = null;

            if (hasCapturedSceneBackdrop) {
                UiBlurResources.noteWorldSourceDemand();
                /*
                 * The HUD/world glass source is captured before GUI extraction. Never perform a
                 * fallback copy of the active main framebuffer from inside a batch flush: doing so
                 * inserts a render-target transition in the middle of the HUD phase and can stall the
                 * frame or temporarily discard already submitted lower layers.
                 */
                TextureTarget sourceBuffer = UiBlurResources.ensureGlassSource(mc);
                GpuSampler copySampler = PostProcessManager.getSampler();
                if (UiBlurResources.isWorldSourceReady() && sourceBuffer != null && copySampler != null) {
                    GpuTextureView sourceTargetView = sourceBuffer.getColorTextureView();
                    if (sourceTargetView != null && !UiSceneResources.sharesTexture(sourceTargetView, mainColorView)) {
                        liquidSourceView = sourceTargetView;
                        liquidSourceSampler = copySampler;
                    }
                }
            }

            for (Object entry : order) {
                if (entry instanceof ItemBatch itemBatch) {
                    stream.externalBarrier();
                    if (itemBatch.isEmpty()) {
                        continue;
                    }
                    if (UiBlurResources.isCapturedWorldSource(secondaryReplayView)) {
                        UiBlurResources.backdropContributionsSubmitted();
                    }
                    drawCalls += ItemBatchRenderer.flush(itemBatch, secondaryReplayView);
                    continue;
                }
                if (entry instanceof TextBatch textBatch) {
                    UiClipDecision.View textDecision = captureDecision(textBatch);
                    if (emptyCaptureDecision(textDecision)) continue;
                    if (!textBatch.isEmpty()) {
                        vertices += textBatch.mesh.getVertexCount();
                        indices += textBatch.mesh.getIndicesCount();
                        drawCalls++;
                        if (stream.appendText(textBatch, mainColorView, secondaryReplayView)) continue;
                        int mirrorStart = pendingDraws.size();
                        boolean textScissor = textDecision.scissorOnly();
                        TextRenderSystem.appendGlyphMeshCommand(pendingDraws, textBatch.label, textBatch.font,
                                textBatch.mesh, textBatch.pipeline, textBatch.placement,
                                textScissor ? UiClipSnapshot.NONE : textBatch.clipSnapshot);
                        if (textBatch.effectChain.active()) UiSurfaceEffectLowering.apply(pendingDraws, mirrorStart, textBatch.effectChain, screenW, screenH);
                        mirrorNewDraws(pendingDraws, mirrorStart,
                                secondaryReplayView);
                        applyDrawScissor(pendingDraws, mirrorStart, textDecision,
                                mainColorView.getHeight(0));
                    }
                    continue;
                }

                DrawBatch batch = (DrawBatch) entry;
                UiClipDecision.View batchDecision = captureDecision(batch);
                if (emptyCaptureDecision(batchDecision)) continue;
                if (culledBatchBounds(batch, batchDecision)) continue;
                boolean batchScissor = simpleScissor(batch, batchDecision);
                boolean batchAnalytic = !batchDecision.empty() && !batchDecision.none() && !batchScissor;
                if (batch.mesh.isBuilding()) batch.mesh.end();
                if (batch.mesh.getIndicesCount() <= 0) continue;

                drawCalls++;
                vertices += batch.mesh.getVertexCount();
                indices += batch.mesh.getIndicesCount();

                if (batch.requiresShaderScene()) {
                    // This scratch snapshot may be overwritten by the next ordered capture.
                    // Both primary and replay must finish before the read and before reuse.
                    stream.flush();
                    boolean captured = batch.requiresShaderCapturedScene();
                    GpuTextureView scene = captured && UiBlurResources.isWorldSourceReady() ? liquidSourceView
                            : captured ? null : mainColorView;
                    GpuSampler sampler = captured ? liquidSourceSampler : PostProcessManager.getSampler();
                    if (UiSceneResources.sharesTexture(scene, mainColorView)
                            || UiSceneResources.sharesTexture(scene, secondaryReplayView)) {
                        scene = stream.captureTarget(scene, false);
                        sampler = PostProcessManager.getSampler();
                    }
                    if (scene == null || sampler == null) {
                        var source = batch.shaderMaterial.sceneSource();
                        combatant.client.util.logging.DebugLog.warnOnce("ui.shader-material.scene." + source,
                                "[UI] Required shader material scene is unavailable: {}", source);
                        throw new IllegalStateException("Required shader material scene is unavailable: " + source);
                    }
                    stream.appendSceneMaterial(batch, mainColorView, secondaryReplayView, scene, sampler);
                    stream.flush();
                    continue;
                }
                if (stream.appendBatch(batch, mainColorView, secondaryReplayView)) continue;

                if (batch.type.requiresMaterialScene()) {
                    // Ordered scene sampling: flush all earlier draws before capturing them.
                    // Rendering samples ONLY the read snapshot; its output uses a separate transient.
                    stream.flush();
                    boolean current = batch.materialLightingSource ==
                            combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source.CURRENT_TARGET;
                    GpuTextureView readView = current
                            ? stream.captureTarget(mainColorView, true)
                            : (UiBlurResources.isWorldSourceReady() ? liquidSourceView : null);
                    GpuSampler readSampler = current
                            ? PostProcessManager.getSampler() : liquidSourceSampler;
                    TextureTarget materialTarget = UiSceneResources.materialOutput(mc);
                    GpuTextureView materialWrite = materialTarget != null
                            ? materialTarget.getColorTextureView() : null;
                    GpuSampler materialSampler = PostProcessManager.getSampler();
                    // A scene-lit draw is valid only when both the offscreen pass and its
                    // later composite can be submitted. Never lose a material on a failed copy.
                    int compositeW = Math.max(1, Math.round(screenW / uiScale));
                    int compositeH = Math.max(1, Math.round(screenH / uiScale));
                    MeshBuilder materialComposite = UiBlurResources.ensureCompositeMesh(compositeW, compositeH);
                    if (readView != null && readSampler != null && materialWrite != null
                            && materialSampler != null && materialComposite != null
                            && !UiSceneResources.sharesTexture(readView, mainColorView)
                            && !UiSceneResources.sharesTexture(readView, materialWrite)
                            && !UiSceneResources.sharesTexture(materialWrite, mainColorView)
                            && !UiSceneResources.sharesTexture(materialWrite, secondaryReplayView)
                            && !UiBlurResources.isCapturedWorldSource(materialWrite)) {
                        if (uiBatch == null) {
                            UIBatchUniforms.update(screenW, screenH);
                            uiBatch = UIBatchUniforms.get();
                        }
                        UiPbrTextureSets.Binding micro = batch.type.usesMaterialTexture()
                                ? UiPbrTextureSets.resolve(batch.materialMode) : null;
                        if (materialTarget.getColorTexture() == materialWrite.texture()
                                && stream.appendSceneMaterial(batch, materialWrite, readView, readSampler)) {
                            // The native draw loads its attachment. Clear the complete transient
                            // before submission, independent of the analytic clip and draw scissor.
                            UiPassExecutor.invalidateCapturedWrite(materialWrite);
                            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(
                                    materialTarget.getColorTexture(), new org.joml.Vector4f(0.0f, 0.0f, 0.0f, 0.0f));
                            stream.flush();
                        } else {
                            MeshRenderer materialDraw = MeshRenderer.begin()
                                    .attachments(materialWrite, null)
                                    .clearColor(0x00000000)
                                    .pipeline(pipelineFor(batch, batchAnalytic))
                                    .mesh(batch.mesh)
                                    .uniform("UIBatch", uiBatch)
                                    .uniform(UiGlassFrameUniforms.BLOCK_NAME,
                                            UiGlassFrameUniforms.update(mc, screenW, screenH))
                                    .sampler("u_SceneLight", readView, readSampler);
                            if (micro != null) micro.bind(materialDraw);
                            bindAnalyticClip(materialDraw, batch, batchAnalytic);
                            UiPassExecutor.invalidateCapturedWrite(materialWrite);
                            materialDraw.end();
                        }
                        int mirrorStart = pendingDraws.size();
                        MeshRenderer.begin()
                                .attachments(mainColorView, null)
                                .pipeline(UiMaterialPipelines.UI_MATERIAL_COMPOSITE)
                                .mesh(materialComposite)
                                .sampler("u_Texture", materialWrite, materialSampler)
                                .endTo(pendingDraws);
                        mirrorNewDraws(pendingDraws, mirrorStart,
                                secondaryReplayView);
                        drawCalls++;
                    } else {
                        // Preserve the texture and all PBR controls when the scene snapshot is
                        // unavailable. Scene-lighting is optional; the material itself is not.
                        // Both fallback pipelines have the same POS2_LOCAL_COLOR_RECT_PARAMS10 layout.
                        UiRenderDescriptor fallbackType = batch.type.usesMaterialTexture()
                                ? UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE : UiBatchDescriptors.MATERIAL_PRIMITIVE;
                        UiPbrTextureSets.Binding fallbackTextures = batch.type.usesMaterialTexture()
                                ? UiPbrTextureSets.resolve(batch.materialMode) : null;
                        if (uiBatch == null) {
                            UIBatchUniforms.update(screenW, screenH);
                            uiBatch = UIBatchUniforms.get();
                        }
                        MeshRenderer fallback = MeshRenderer.begin()
                                .attachments(mainColorView, null)
                                .pipeline(fallbackType.pipelineFor(batchAnalytic))
                                .mesh(batch.mesh)
                                .uniform("UIBatch", uiBatch)
                                .uniform(UiGlassFrameUniforms.BLOCK_NAME,
                                        UiGlassFrameUniforms.update(mc, screenW, screenH));
                        if (fallbackTextures != null) fallbackTextures.bind(fallback);
                        bindAnalyticClip(fallback, batch, batchAnalytic);
                        int mirrorStart = pendingDraws.size();
                        fallback.endTo(pendingDraws);
                        mirrorNewDraws(pendingDraws, mirrorStart, secondaryReplayView);
                    }
                    continue;
                }

                if (batch.type.usesBlur()) {
                    stream.flush();
                    boolean capturedScene = batch.backdropRequest.requiresCapturedScene();
                    boolean uiUnderlayScene = batch.backdropRequest.usesUiUnderlayAsScene();
                    boolean currentTargetScene =
                            batch.backdropRequest.sceneSource() == UiBackdropRequest.SceneSource.CURRENT_TARGET;
                    GpuTextureView blurSourceView = uiUnderlayScene
                            ? uiUnderlayView
                            : capturedScene ? liquidSourceView
                            : currentTargetScene ? mainColorView
                            : batch.view;
                    GpuSampler blurSourceSampler = (uiUnderlayScene || capturedScene || currentTargetScene)
                            ? PostProcessManager.getSampler()
                            : batch.sampler;
                    int blurPassCalls;
                    GpuTextureView preparedBlur;
                    GpuSampler preparedSampler;
                    var spatial = batch.backdropRequest.spatialBackdrop();
                    if (spatial != null) {
                        if (blurSourceSampler == null) continue;
                        var prepared = UiSpatialBackdropPass.prepare(blurSourceView, mainColorView,
                                secondaryReplayView, spatial, capturedScene);
                        if (prepared == null) continue;
                        preparedBlur = prepared.view();
                        preparedSampler = blurSourceSampler;
                        blurPassCalls = prepared.draws();
                    } else {
                        UiRect blurBounds = blurBoundsFor(batch);
                        blurPassCalls = currentTargetScene
                                ? prepareOrderedTargetBlur(mc, blurSourceView, blurSourceSampler, screenW, screenH, uiScale,
                                        batch.blurQuality, batch.blurOffsetPx, blurBounds)
                                : prepareSharedBlur(mc, blurSourceView, blurSourceSampler, screenW, screenH, uiScale,
                                        batch.blurQuality, batch.blurOffsetPx, blurBounds);
                        preparedBlur = matchingSharedBlurView(blurSourceView, blurSourceSampler);
                        preparedSampler = matchingSharedBlurSampler(blurSourceView, blurSourceSampler);
                    }
                    if (preparedSampler != null && UiSceneResources.canSample(mainColorView, preparedBlur)) {
                        if (stream.appendPreparedBlur(batch, mainColorView, preparedBlur, preparedSampler)) {
                            drawCalls += blurPassCalls;
                            continue;
                        }
                        MeshRenderer builder = MeshRenderer.begin()
                                .attachments(mainColorView, null)
                                .pipeline(pipelineFor(batch, batchAnalytic))
                                .mesh(batch.mesh);

                        if (uiBatch == null) {
                            UIBatchUniforms.update(screenW, screenH);
                            uiBatch = UIBatchUniforms.get();
                        }
                        builder.uniform("UIBatch", uiBatch);
                        bindAnalyticClip(builder, batch, batchAnalytic);
                        builder.sampler("u_Texture", preparedBlur, preparedSampler);
                        int blurStart = pendingDraws.size();
                        builder.endTo(pendingDraws);
                        if (batchScissor) applyDrawScissor(pendingDraws, blurStart, batchDecision,
                                mainColorView.getHeight(0));

                        drawCalls += blurPassCalls;
                        continue;
                    }
                    // Captured-scene blur must never degrade to the accumulated HUD target.
                    if (capturedScene || uiUnderlayScene || currentTargetScene
                            || UiSceneResources.sharesTexture(blurSourceView, mainColorView)) {
                        continue;
                    }
                }

                if (batch.type.usesPreparedGlass()) {
                    stream.flush();
                    boolean capturedScene = batch.backdropRequest.requiresCapturedScene();
                    boolean uiUnderlayScene = batch.backdropRequest.usesUiUnderlayAsScene();
                    boolean currentTargetScene =
                            batch.backdropRequest.sceneSource() == UiBackdropRequest.SceneSource.CURRENT_TARGET;
                    boolean wantsStack =
                            batch.backdropRequest.sceneSource() == UiBackdropRequest.SceneSource.STACKED_LENSES;
                    List<UiRect> stackBounds = wantsStack && glassOverlayDrawn
                            ? drawnGlassRegions.overlapping(batch.glassBounds)
                            : List.of();
                    boolean stackActive = glassOverlayView != null && !stackBounds.isEmpty();
                    GpuSampler backdropSampler = PostProcessManager.getSampler();

                    // CURRENT_TARGET cannot be sampled while the glass draw writes back into that
                    // same attachment. Snapshot exactly at this ordered boundary, after all earlier
                    // map/UI draws have been submitted, and refract the immutable copy instead.
                    // CURRENT_TARGET must be captured before blur preparation because it IS the
                    // blur source. STACKED_LENSES instead blurs the original scene and captures
                    // its overlay independently after preparing that blur (preserving the cache).
                    GpuTextureView currentTargetView = currentTargetScene
                            ? stream.captureTarget(mainColorView, true) : null;
                    if (currentTargetScene) resetSharedBlur();

                    GpuTextureView sourceView = uiUnderlayScene
                            ? uiUnderlayView
                            : currentTargetScene
                            ? currentTargetView
                            : capturedScene ? liquidSourceView : batch.view;
                    GpuSampler sourceSampler = (uiUnderlayScene || currentTargetScene)
                            ? backdropSampler
                            : capturedScene ? liquidSourceSampler : batch.sampler;
                    if (sourceSampler == null || !UiSceneResources.isLive(sourceView)) continue;
                    if (batch.backdropRequest.requiresIndependentUnderlayBlur()
                            || UiSceneResources.sharesTexture(sourceView, mainColorView)) {
                        // Both blur chains may retain results until this lens is submitted.
                        // A snapshot places the scene chain in a separate scratch domain.
                        sourceView = stream.captureTarget(sourceView, false);
                        resetSharedBlur();
                        if (!UiSceneResources.canSample(mainColorView, sourceView)
                                || UiSceneResources.sharesTexture(sourceView, uiUnderlayView)) continue;
                    }
                    boolean clippedComposite = batch.clipSnapshot.active();
                    UiRect blurBounds = blurBoundsFor(batch);
                    if (!batch.backdropRequest.sceneBlur().enabled()) {
                        resetSharedBlur();
                    } else if (clippedComposite && capturedScene
                            && adoptFrameBlurCache(sourceView, sourceSampler, screenW, screenH, uiScale,
                            batch.blurQuality, batch.blurOffsetPx, blurBounds)) {
                        // Region-aware prewarm already covers this clipped glass surface.
                    } else {
                        // UI underlay/current-target snapshot content can change between two glass
                        // surfaces in the same ordered stream. Never reuse a blur only because the
                        // texture handle stayed the same.
                        if (uiUnderlayScene || currentTargetScene) resetSharedBlur();
                        drawCalls += prepareSharedBlur(mc, sourceView, sourceSampler, screenW, screenH, uiScale,
                                batch.blurQuality, batch.blurOffsetPx, blurBounds);
                    }
                    GpuTextureView liquidBlurView = matchingSharedBlurView(sourceView, sourceSampler);
                    GpuSampler liquidBlurSampler = matchingSharedBlurSampler(sourceView, sourceSampler);
                    if (liquidBlurView == null || liquidBlurSampler == null) {
                        liquidBlurView = sourceView;
                        liquidBlurSampler = sourceSampler;
                    }

                    if (stackActive && UiSceneResources.isCurrentTargetSnapshot(sourceView)) {
                        // Capturing the overlay would overwrite the scene read of this lens.
                        stackBounds = List.of();
                        stackActive = false;
                    }
                    if (stackActive) {
                        // Unlike the former mainColorView snapshot, this contains only earlier
                        // glass material draws on transparent black. Its alpha is the precise
                        // union of their SDF/analytic clip masks, not a bounding rectangle.
                        currentTargetView = stream.captureAuxiliaryTarget(glassOverlayView);
                        if (currentTargetView == null) {
                            stackBounds = List.of();
                            stackActive = false;
                        }
                    }

                    GpuTextureView glassUiUnderlayView = uiUnderlayView;
                    GpuSampler glassUiUnderlaySampler = PostProcessManager.getSampler();
                    boolean useUiUnderlay = batch.backdropRequest.uiUnderlayMode() != UiBackdropRequest.UiUnderlayMode.NONE
                            && UiSceneResources.canSample(mainColorView, glassUiUnderlayView)
                            && glassUiUnderlaySampler != null;
                    if (useUiUnderlay
                            && batch.backdropRequest.uiUnderlayMode() == UiBackdropRequest.UiUnderlayMode.BLUR) {
                        UiBackdropRequest.BlurParameters uiBlur = batch.backdropRequest.uiBlur();
                        drawCalls += prepareSharedBlur(
                                mc,
                                glassUiUnderlayView,
                                glassUiUnderlaySampler,
                                screenW,
                                screenH,
                                1.0f,
                                rendererQuality(uiBlur.quality()),
                                uiBlur.offsetPx(),
                                batch.backdropRequest.captureBounds()
                        );
                        GpuTextureView preparedUiView = matchingSharedBlurView(
                                glassUiUnderlayView, glassUiUnderlaySampler);
                        GpuSampler preparedUiSampler = matchingSharedBlurSampler(
                                glassUiUnderlayView, glassUiUnderlaySampler);
                        if (preparedUiSampler != null && UiSceneResources.canSample(mainColorView, preparedUiView)) {
                            glassUiUnderlayView = preparedUiView;
                            glassUiUnderlaySampler = preparedUiSampler;
                        }
                    }

                    if (sourceSampler == null || liquidBlurSampler == null
                            || !UiSceneResources.canSample(mainColorView, sourceView)
                            || !UiSceneResources.canSample(mainColorView, liquidBlurView)
                            || (stackActive && !UiSceneResources.canSample(mainColorView, currentTargetView))) {
                        continue;
                    }

                    if (uiBatch == null) {
                        UIBatchUniforms.update(screenW, screenH);
                        uiBatch = UIBatchUniforms.get();
                    }
                    boolean actualGlassLens = isGlassLens(batch);
                    GpuBufferSlice blendData = actualGlassLens ? uploadUiBlend(batch.backdropBlend) : null;
                    GpuBufferSlice frameData = actualGlassLens
                            ? UiGlassFrameUniforms.update(mc, screenW, screenH) : null;
                    GpuBufferSlice stackData = actualGlassLens
                            ? UiGlassStackUniforms.update(stackBounds) : null;
                    GpuBufferSlice visualData = actualGlassLens && batch.glassVisual.custom()
                            ? UiGlassVisualUniforms.update(batch.glassVisual) : null;
                    UiPbrTextureSets.Binding iceTextures = actualGlassLens && batch.glassVisual.usesIceTextures()
                            ? UiPbrTextureSets.resolve(UiSurfaceMaterialSpec.Mode.ICE) : null;
                    GpuBufferSlice backdropData = useUiUnderlay
                            ? uploadUiBackdrop(batch.backdropRequest.uiMix()) : null;
                    // Submit main draw and, only for opt-in stacking streams, a glass-only
                    // transparent draw. Both share the exact same mesh, SDF and clip pipeline.
                    // No extra blur/copy is performed for non-stacked surfaces.
                    GpuTextureView climateRead = isClimateGlass(batch) ? requireClimateField(climateFieldView) : null;
                    if ((climateRead != null && !UiSceneResources.canSample(mainColorView, climateRead))
                            || (iceTextures != null && (!UiSceneResources.canSample(mainColorView, iceTextures.view())
                            || !UiSceneResources.canSample(mainColorView, iceTextures.colorView())))) continue;
                    boolean writeOverlay = overlayContributors.contains(batch)
                            && UiSceneResources.canSample(glassOverlayView, sourceView)
                            && UiSceneResources.canSample(glassOverlayView, liquidBlurView)
                            && (!stackActive || UiSceneResources.canSample(glassOverlayView, currentTargetView))
                            && (!useUiUnderlay || UiSceneResources.canSample(glassOverlayView, glassUiUnderlayView))
                            && (climateRead == null || UiSceneResources.canSample(glassOverlayView, climateRead))
                            && (iceTextures == null || (UiSceneResources.canSample(glassOverlayView, iceTextures.view())
                            && UiSceneResources.canSample(glassOverlayView, iceTextures.colorView())));
                    if (actualGlassLens && batch.clipSnapshot.usesAnalyticPipeline()
                            && (!writeOverlay || (glassOverlay != null
                                    && glassOverlay.getColorTexture() == glassOverlayView.texture()))
                            && stream.appendPreparedGlass(batch, mainColorView,
                                    writeOverlay ? glassOverlayView : null, new UiDrawTransport.GlassInputs(
                                    sourceView, sourceSampler, liquidBlurView, liquidBlurSampler,
                                    stackActive ? currentTargetView : sourceView,
                                    stackActive ? backdropSampler : sourceSampler,
                                    useUiUnderlay ? glassUiUnderlayView : null,
                                    useUiUnderlay ? glassUiUnderlaySampler : null,
                                    blendData, frameData, stackData, backdropData,
                                    UiGlassShaderVisual.resolve(batch.glassVisual.shader()), visualData,
                                    iceTextures, climateRead, climateRead != null ? backdropSampler : null))) {
                        if (writeOverlay) {
                            // Native passes load color. Clear the entire overlay only on its first
                            // contribution, after admission and outside the scissored draw.
                            // The prepared-glass branch already flushed prior readers above.
                            if (!glassOverlayDrawn) {
                                UiPassExecutor.invalidateCapturedWrite(glassOverlayView);
                                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(
                                        glassOverlay.getColorTexture(),
                                        new org.joml.Vector4f(0.0f, 0.0f, 0.0f, 0.0f));
                            }
                            // Both commands are primary draws. Publish the pair before the next
                            // lens can snapshot the overlay or overwrite either prepared blur.
                            stream.flush();
                            glassOverlayDrawn = true;
                            for (UiRect bound : batch.glassRegions) {
                                drawnGlassRegions.add(bound);
                            }
                        }
                        continue;
                    }
                    int targets = writeOverlay ? 2 : 1;
                    for (int targetIndex = 0; targetIndex < targets; ++targetIndex) {
                        boolean overlayDraw = targetIndex == 1;
                        MeshRenderer glassBuilder = MeshRenderer.begin()
                                .attachments(overlayDraw ? glassOverlayView : mainColorView, null)
                                .pipeline(pipelineForGlass(batch, useUiUnderlay, batchAnalytic))
                                .mesh(batch.mesh);
                        if (overlayDraw && !glassOverlayDrawn) {
                            glassBuilder.clearColor(0x00000000);
                        }
                        glassBuilder.uniform("UIBatch", uiBatch);
                        if (iceTextures != null) iceTextures.bind(glassBuilder);
                        if (actualGlassLens) {
                            glassBuilder.uniform(UI_BLEND_BLOCK.name(), blendData);
                            glassBuilder.uniform(UiGlassFrameUniforms.BLOCK_NAME, frameData);
                            glassBuilder.uniform(UiGlassStackUniforms.BLOCK_NAME, stackData);
                            if (visualData != null) glassBuilder.uniform(UiGlassVisualUniforms.BLOCK_NAME, visualData);
                            if (climateRead != null) {
                                glassBuilder.sampler("u_ClimateField", climateRead, PostProcessManager.getSampler());
                            }
                            glassBuilder.sampler("u_StackTexture",
                                    stackActive ? currentTargetView : sourceView,
                                    stackActive ? backdropSampler : sourceSampler);
                        }
                        bindAnalyticClip(glassBuilder, batch, batchAnalytic);
                        glassBuilder.sampler("u_Texture", sourceView, sourceSampler);
                        glassBuilder.sampler("u_BlurTexture", liquidBlurView, liquidBlurSampler);
                        if (useUiUnderlay) {
                            glassBuilder.uniform(UI_BACKDROP_BLOCK.name(), backdropData);
                            glassBuilder.sampler("u_UiUnderlayTexture",
                                    glassUiUnderlayView, glassUiUnderlaySampler);
                        }
                        glassBuilder.endTo(pendingDraws);
                        if (overlayDraw) glassOverlayDrawn = true;
                    }
                    // Register only submitted glass. Upper lenses must never see themselves,
                    // and unrelated generic blur/text/HUD geometry is not a lower lens.
                    if (batch.type.usesPreparedGlass()) {
                        if (writeOverlay) {
                            for (UiRect bound : batch.glassRegions) {
                                drawnGlassRegions.add(bound);
                            }
                        }
                    }
                    continue;
                }

                boolean isFx = batch.type.usesBlur();
                if (isFx) {
                    if (fxBuffer == null) {
                        fxBuffer = UiBlurResources.ensureEffects(mc);
                        if (fxBuffer != null) {
                            fxView = fxBuffer.getColorTextureView();
                            fxSampler = PostProcessManager.getSampler();
                            int compW = Math.max(1, Math.round(screenW / uiScale));
                            int compH = Math.max(1, Math.round(screenH / uiScale));
                            fxCompositeMesh = UiBlurResources.ensureCompositeMesh(compW, compH);
                        }
                    }
                    if (fxBuffer != null && fxView != null && fxSampler != null && fxCompositeMesh != null) {
                        stream.flush();
                        MeshRenderer fxBuilder = MeshRenderer.begin()
                                .attachments(fxBuffer)
                                .clearColor(0x00000000)
                                .pipeline(pipelineFor(batch, false))
                                .mesh(batch.mesh);

                        if (batch.type.needsUiBatch) {
                            if (uiBatch == null) {
                                UIBatchUniforms.update(screenW, screenH);
                                uiBatch = UIBatchUniforms.get();
                            }
                            fxBuilder.uniform("UIBatch", uiBatch);
                        }
                        if (batch.type.usesSampler) {
                            boolean capturedScene = batch.type.usesPreparedGlass()
                                    && batch.backdropRequest.requiresCapturedScene();
                            GpuTextureView sourceView = capturedScene && liquidSourceView != null ? liquidSourceView : batch.view;
                            GpuSampler sourceSampler = capturedScene && liquidSourceSampler != null ? liquidSourceSampler : batch.sampler;
                            fxBuilder.sampler("u_Texture", sourceView, sourceSampler);
                        }
                        if (batch.type.usesPreparedGlass()) {
                            GpuTextureView liquidBlurView = sharedBlurredView != null ? sharedBlurredView : batch.view;
                            GpuSampler liquidBlurSampler = sharedBlurredSampler != null ? sharedBlurredSampler : batch.sampler;
                            if (liquidBlurView != null && liquidBlurSampler != null) {
                                fxBuilder.sampler("u_BlurTexture", liquidBlurView, liquidBlurSampler);
                            }
                        }

                        UiPassExecutor.invalidateCapturedWrite(fxView);
                        fxBuilder.end();

                        UiPassExecutor.invalidateCapturedWrite(mainColorView);
                        MeshRenderer.begin()
                                .attachments(mainColorView, null)
                                .pipeline(UiTexturePipelines.UI_TEXTURED)
                                .mesh(fxCompositeMesh)
                                .sampler("u_Texture", fxView, fxSampler)
                                .end();

                        drawCalls++;
                        continue;
                    }

                    // Never sample from the main color attachment while writing to it.
                    // If offscreen FX target is unavailable, skip this pass to avoid undefined behavior.
                    if (batch.type.usesSampler
                            && batch.view == mainColorView
                            && !(batch.type.usesPreparedGlass()
                            && batch.backdropRequest.requiresCapturedScene()
                            && liquidSourceView != null)) {
                        continue;
                    }
                }

                if ((batch.type.usesBlur() || batch.type.usesPreparedGlass())
                        && batch.type.usesSampler
                        && batch.view == mainColorView
                        && !(batch.type.usesPreparedGlass()
                        && batch.backdropRequest.requiresCapturedScene()
                        && liquidSourceView != null)) {
                    continue;
                }

                // Climate material overlays need the pixels ALREADY rendered under
                // them. Capture at this painter-order boundary, never sample the
                // currently bound main attachment while writing into it.
                GpuTextureView climateBackdrop = null;
                GpuSampler climateSampler = null;
                if (batch.type.usesClimate()) {
                    stream.flush();
                    GpuTextureView field = requireClimateField(climateFieldView);
                    climateSampler = PostProcessManager.getSampler();
                    if (climateSampler == null || UiSceneResources.sharesTexture(field, mainColorView)
                            || UiSceneResources.sharesTexture(field, secondaryReplayView)) {
                        throw new IllegalStateException("Climate refraction requires a non-aliased field and sampler");
                    }
                    climateBackdrop = stream.captureTarget(mainColorView, false);
                    if (climateBackdrop == null || UiSceneResources.sharesTexture(climateBackdrop, mainColorView)
                            || UiSceneResources.sharesTexture(climateBackdrop, secondaryReplayView)
                            || UiSceneResources.sharesTexture(climateBackdrop, field)) {
                        throw new IllegalStateException("Climate refraction requires a non-aliased current-target snapshot");
                    }
                    // The snapshot is borrowed until this ordered draw and its replay are submitted.
                    // Ordinary fallback uses the same inputs and the same barrier.
                    if (!batch.effectChain.active() && stream.appendClimate(batch, mainColorView, secondaryReplayView, field, climateBackdrop, climateSampler)) {
                        stream.flush();
                        continue;
                    }
                    // Existing world/glass blur cache is still valid: this is
                    // only a copy of the current UI destination.
                }
                UiPbrTextureSets.Binding materialMicro = batch.type.usesMaterialTexture()
                        ? UiPbrTextureSets.resolve(batch.materialMode) : null;
                MeshRenderer builder = MeshRenderer.begin()
                        .attachments(mainColorView, null)
                        .pipeline(pipelineFor(batch, batchAnalytic))
                        .mesh(batch.mesh);

                if (batch.type.needsUiBatch) {
                    if (uiBatch == null) {
                        UIBatchUniforms.update(screenW, screenH);
                        uiBatch = UIBatchUniforms.get();
                    }
                    builder.uniform("UIBatch", uiBatch);
                }
                if (batch.type.usesClimate()
                        || batch.type == UiBatchDescriptors.MATERIAL_PRIMITIVE
                        || batch.type == UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE) {
                    builder.uniform(UiGlassFrameUniforms.BLOCK_NAME,
                            UiGlassFrameUniforms.update(mc, screenW, screenH));
                    if (batch.type.usesClimate()) {
                        builder.sampler("u_ClimateField", requireClimateField(climateFieldView), climateSampler);
                        builder.sampler("u_ClimateBackdrop", climateBackdrop, climateSampler);
                    }
                    if (batch.type.usesMaterialTexture()) {
                        if (materialMicro != null)
                            materialMicro.bind(builder);
                    }
                }
                bindAnalyticClip(builder, batch, batchAnalytic);
                if (batch.type.usesSampler) {
                    boolean capturedScene = batch.type.usesPreparedGlass()
                            && batch.backdropRequest.requiresCapturedScene();
                    GpuTextureView sourceView = capturedScene && liquidSourceView != null ? liquidSourceView : batch.view;
                    GpuSampler sourceSampler = capturedScene && liquidSourceSampler != null ? liquidSourceSampler : batch.sampler;
                    builder.sampler("u_Texture", sourceView, sourceSampler);
                }
                if (batch.type.usesMsdf()) {
                    MsdfTextUniforms.update(batch.msdfPxRange, batch.msdfAtlasWidth, batch.msdfAtlasHeight);
                    builder.uniform("MsdfText", MsdfTextUniforms.get());
                }
                if (batch.type.usesPreparedGlass()) {
                    GpuTextureView liquidBlurView = sharedBlurredView != null ? sharedBlurredView : batch.view;
                    GpuSampler liquidBlurSampler = sharedBlurredSampler != null ? sharedBlurredSampler : batch.sampler;
                    if (liquidBlurView != null && liquidBlurSampler != null) {
                        builder.sampler("u_BlurTexture", liquidBlurView, liquidBlurSampler);
                    }
                }

                int mirrorStart = pendingDraws.size();
                builder.endTo(pendingDraws);
                if (batch.effectChain.active()) UiSurfaceEffectLowering.apply(pendingDraws, mirrorStart, batch.effectChain, screenW, screenH);
                mirrorNewDraws(pendingDraws, mirrorStart,
                        secondaryReplayView);
                if (batchScissor) applyDrawScissor(pendingDraws, mirrorStart, batchDecision,
                        mainColorView.getHeight(0));
                if (batch.type.usesClimate()) {
                    stream.flush();
                }
            }

            stream.flush();
            if (hudBackdropContribution && secondaryReplayView != null) {
                UiBlurResources.backdropContributionsSubmitted();
            }

            int batches = order.size();
            stats.update(active, batches, drawCalls, vertices, indices, poolTotal());
            stats.addFrame(batches, drawCalls, vertices, indices);

            resetOrder();
            if (finish) {
                resetSharedBlur();
                active = false;
                stats.setActive(false);
            }
        } finally {
            try {
                stream.close();
            } finally {
                flushing = false;
            }
        }
    }

    void executeCompiledMixedItems(boolean finish) {
        if (!active) return;

        flushing = true;
        UiCaptureDrawStream stream = UiCaptureDrawStream.open(order.size());
        List<RhiDrawCommand> pendingDraws = stream.ordinary();
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.gameRenderer == null) {
                stats.noteFailure("mixed item pass: mc null");
                return;
            }
            RenderTarget framebuffer = mc.gameRenderer.mainRenderTarget();
            GpuTextureView mainColorView = framebuffer != null ? framebuffer.getColorTextureView() : null;
            if (mainColorView == null) {
                stats.noteFailure("mixed item pass: framebuffer color view null");
                return;
            }

            GpuTextureView uiUnderlayView = resolveUiUnderlayView(mc);
            GpuTextureView secondaryReplayView = hudBackdropContribution
                    ? resolveHudBackdropView(mc)
                    : uiUnderlayView;

            if (!UiDeferredScheduler.isDraining()) {
                itemPreparationScratch.clear();
                collectItemBatches(itemPreparationScratch);
                try {
                    ItemBatchRenderer.prepareUiItems(itemPreparationScratch);
                } finally {
                    itemPreparationScratch.clear();
                }
            }

            float screenW = mc.getWindow().getWidth();
            float screenH = mc.getWindow().getHeight();
            // One compute update per Combatant frame, shared by all UI climate draws.
            GpuTextureView climateFieldView = hasClimateBatches()
                    ? UiClimateField.update(screenW, screenH) : null;
            com.mojang.renderpearl.api.buffers.GpuBufferSlice uiBatch = null;
            int drawCalls = 0;
            int vertices = 0;
            int indices = 0;

            for (Object entry : order) {
                if (entry instanceof ItemBatch itemBatch) {
                    stream.externalBarrier();
                    if (!itemBatch.isEmpty()) {
                        if (UiBlurResources.isCapturedWorldSource(secondaryReplayView)) {
                            UiBlurResources.backdropContributionsSubmitted();
                        }
                        drawCalls += ItemBatchRenderer.flush(itemBatch, secondaryReplayView);
                    }
                    continue;
                }

                if (entry instanceof TextBatch textBatch) {
                    UiClipDecision.View textDecision = captureDecision(textBatch);
                    if (emptyCaptureDecision(textDecision)) continue;
                    if (!textBatch.isEmpty()) {
                        vertices += textBatch.mesh.getVertexCount();
                        indices += textBatch.mesh.getIndicesCount();
                        drawCalls++;
                        if (stream.appendText(textBatch, mainColorView, secondaryReplayView)) continue;
                        int mirrorStart = pendingDraws.size();
                        boolean textScissor = textDecision.scissorOnly();
                        TextRenderSystem.appendGlyphMeshCommand(
                                pendingDraws,
                                textBatch.label,
                                textBatch.font,
                                textBatch.mesh,
                                textBatch.pipeline,
                                textBatch.placement,
                                textScissor ? UiClipSnapshot.NONE : textBatch.clipSnapshot
                        );
                        if (textBatch.effectChain.active()) UiSurfaceEffectLowering.apply(pendingDraws, mirrorStart, textBatch.effectChain, screenW, screenH);
                        mirrorNewDraws(pendingDraws, mirrorStart,
                                secondaryReplayView);
                        applyDrawScissor(pendingDraws, mirrorStart, textDecision,
                                mainColorView.getHeight(0));
                    }
                    continue;
                }

                DrawBatch batch = (DrawBatch) entry;
                if (batch.type.usesBlur()
                        || batch.type.usesPreparedGlass() || batch.type.requiresMaterialScene()
                        || batch.type.usesClimate() || batch.requiresShaderScene()) {
                    throw new IllegalStateException("Capture-dependent batch entered mixed item pass: " + batch.type);
                }
                UiClipDecision.View mixedDecision = captureDecision(batch);
                if (emptyCaptureDecision(mixedDecision)) continue;
                if (culledBatchBounds(batch, mixedDecision)) continue;
                boolean mixedScissor = simpleScissor(batch, mixedDecision);
                boolean mixedAnalytic = !mixedDecision.empty() && !mixedDecision.none() && !mixedScissor;
                if (batch.mesh.isBuilding()) batch.mesh.end();
                if (batch.mesh.getIndicesCount() <= 0) continue;

                drawCalls++;
                vertices += batch.mesh.getVertexCount();
                indices += batch.mesh.getIndicesCount();
                if (stream.appendBatch(batch, mainColorView, secondaryReplayView)) continue;
                UiPbrTextureSets.Binding materialMicro = batch.type.usesMaterialTexture()
                        ? UiPbrTextureSets.resolve(batch.materialMode) : null;
                MeshRenderer builder = MeshRenderer.begin()
                        .attachments(mainColorView, null)
                        .pipeline(pipelineFor(batch, mixedAnalytic))
                        .mesh(batch.mesh);

                if (batch.type.needsUiBatch) {
                    if (uiBatch == null) {
                        UIBatchUniforms.update(screenW, screenH);
                        uiBatch = UIBatchUniforms.get();
                    }
                    builder.uniform("UIBatch", uiBatch);
                }
                if (batch.type.usesClimate()
                        || batch.type == UiBatchDescriptors.MATERIAL_PRIMITIVE
                        || batch.type == UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE) {
                    builder.uniform(UiGlassFrameUniforms.BLOCK_NAME,
                            UiGlassFrameUniforms.update(mc, screenW, screenH));
                    if (batch.type.usesClimate()) {
                        builder.sampler("u_ClimateField", requireClimateField(climateFieldView), PostProcessManager.getSampler());
                    }
                    if (batch.type.usesMaterialTexture()) {
                        if (materialMicro != null)
                            materialMicro.bind(builder);
                    }
                }
                bindAnalyticClip(builder, batch, mixedAnalytic);
                if (batch.type.usesSampler) {
                    builder.sampler("u_Texture", batch.view, batch.sampler);
                }
                if (batch.type.usesMsdf()) {
                    MsdfTextUniforms.update(batch.msdfPxRange, batch.msdfAtlasWidth, batch.msdfAtlasHeight);
                    builder.uniform("MsdfText", MsdfTextUniforms.get());
                }
                int mirrorStart = pendingDraws.size();
                builder.endTo(pendingDraws);
                if (batch.effectChain.active()) UiSurfaceEffectLowering.apply(pendingDraws, mirrorStart, batch.effectChain, screenW, screenH);
                mirrorNewDraws(pendingDraws, mirrorStart,
                        secondaryReplayView);
                if (mixedScissor) applyDrawScissor(pendingDraws, mirrorStart, mixedDecision,
                        mainColorView.getHeight(0));
            }

            stream.flush();
            if (hudBackdropContribution && secondaryReplayView != null) {
                UiBlurResources.backdropContributionsSubmitted();
            }
            int batches = order.size();
            stats.update(active, batches, drawCalls, vertices, indices, poolTotal());
            stats.addFrame(batches, drawCalls, vertices, indices);
        } catch (RuntimeException | Error failure) {
            stats.noteFailure("compiled mixed item pass failed: "
                    + failure.getClass().getSimpleName());
            throw failure;
        } finally {
            try {
                stream.close();
            } finally {
                resetOrder();
                if (finish) {
                    resetSharedBlur();
                    active = false;
                    stats.setActive(false);
                }
                flushing = false;
            }
        }
    }

    /**
     * Executes a compiler-classified item-only submission. Item atlas preparation remains an
     * explicit pre-draw stage, while the submission itself is no longer hidden inside the generic
     * special ordered-effect replay path.
     */
    void executeCompiledItems(boolean finish) {
        if (!active) return;
        if (!isPureItemBatchOrder()) {
            throw new IllegalStateException("Item pass received a mixed ordered submission");
        }

        flushing = true;
        int drawCalls = 0;
        boolean completed = false;
        try {
            Minecraft mc = Minecraft.getInstance();
            GpuTextureView secondaryReplayView = hudBackdropContribution
                    ? resolveHudBackdropView(mc)
                    : null;
            if (!UiDeferredScheduler.isDraining()) {
                itemPreparationScratch.clear();
                collectItemBatches(itemPreparationScratch);
                try {
                    ItemBatchRenderer.prepareUiItems(itemPreparationScratch);
                } finally {
                    itemPreparationScratch.clear();
                }
            }

            for (int i = 0, size = order.size(); i < size; i++) {
                ItemBatch itemBatch = (ItemBatch) order.get(i);
                if (itemBatch != null && !itemBatch.isEmpty()) {
                    if (UiBlurResources.isCapturedWorldSource(secondaryReplayView)) {
                        UiBlurResources.backdropContributionsSubmitted();
                    }
                    drawCalls += ItemBatchRenderer.flush(itemBatch, secondaryReplayView);
                }
            }

            if (hudBackdropContribution && secondaryReplayView != null) {
                UiBlurResources.backdropContributionsSubmitted();
            }

            int batches = order.size();
            stats.update(active, batches, drawCalls, 0, 0, poolTotal());
            stats.addFrame(batches, drawCalls, 0, 0);
            completed = true;
        } finally {
            resetOrder();
            if (finish) {
                resetSharedBlur();
                active = false;
                stats.setActive(false);
            }
            if (!completed) {
                stats.noteFailure("compiled item pass failed");
            }
            flushing = false;
        }
    }

    static void flushPendingDraws(List<RhiDrawCommand> pendingDraws) {
        if (pendingDraws == null || pendingDraws.isEmpty()) return;
        try {
            invalidateCapturedWrites(pendingDraws);
            CombatantRenderSystem.rhi().drawMeshes(groupUiUnderlayReplays(pendingDraws));
        } finally {
            // Backends close every submitted range. This covers commands after an exceptional range.
            for (RhiDrawCommand command : pendingDraws) {
                if (command != null && command.mesh != null) command.mesh.close();
            }
            pendingDraws.clear();
        }
    }

    /** Invalidates before submission, which may partially write the captured backdrop and then fail. */
    static void invalidateCapturedWrites(List<RhiDrawCommand> draws) {
        UiPassExecutor.invalidateCapturedWrites(draws);
    }

    static List<RhiDrawCommand> groupUiUnderlayReplays(List<RhiDrawCommand> draws) {
        if (draws == null || draws.size() < 2) return draws;
        boolean foundReplay = false;
        boolean ordinaryAfterReplay = false;
        for (RhiDrawCommand command : draws) {
            if (command != null && command.uiUnderlayReplay) {
                foundReplay = true;
            } else if (foundReplay) {
                ordinaryAfterReplay = true;
                break;
            }
        }
        if (!ordinaryAfterReplay) return draws;

        ArrayList<RhiDrawCommand> grouped = new ArrayList<>(draws.size());
        for (RhiDrawCommand command : draws) {
            if (command == null || !command.uiUnderlayReplay) grouped.add(command);
        }
        for (RhiDrawCommand command : draws) {
            if (command != null && command.uiUnderlayReplay) grouped.add(command);
        }
        return grouped;
    }

    @Nullable GpuTextureView resolveUiUnderlayView(Minecraft minecraft) {
        UiLayer layer = replayLayer != null
                ? replayLayer
                : UiDeferredScheduler.layerForCurrentPhase(false);
        TextureTarget target = UiBlurResources.uiUnderlayTarget(minecraft, layer);
        return target != null ? target.getColorTextureView() : null;
    }

    @Nullable GpuTextureView resolveHudBackdropView(Minecraft minecraft) {
        if (!hudBackdropContribution || minecraft == null || !UiBlurResources.isWorldSourceReady()) {
            return null;
        }
        TextureTarget target = UiBlurResources.ensureGlassSource(minecraft);
        return target != null ? target.getColorTextureView() : null;
    }

    static void mirrorNewDraws(List<RhiDrawCommand> draws,
                               int start,
                               @Nullable GpuTextureView uiUnderlayView) {
        if (draws == null || uiUnderlayView == null) return;
        int end = draws.size();
        if (start < 0 || start >= end) return;
        // A failed replay must not publish a prefix or release shared mesh handles.
        try {
            for (int i = start; i < end; i++) {
                RhiDrawCommand command = draws.get(i);
                if (command == null || command.uiUnderlayReplay
                        || UiSceneResources.sharesTexture(command.colorAttachment, uiUnderlayView)) continue;
                draws.add(command.retargetColor(" [UI underlay]", uiUnderlayView));
            }
        } catch (RuntimeException | Error failure) {
            if (draws.size() > end) draws.subList(end, draws.size()).clear();
            throw failure;
        }
    }

    private UiClipDecision.View captureDecision(DrawBatch batch) {
        return UiClipDecision.chooseCurrent(clipDecision, batch.clipSnapshot, batch.scissorSnapshot,
                UiDrawTransport.compatibleViewport());
    }

    private UiClipDecision.View captureDecision(TextBatch batch) {
        return UiClipDecision.chooseCurrent(clipDecision, batch.clipSnapshot, batch.scissorSnapshot,
                UiDrawTransport.compatibleViewport());
    }

    private UiClipDecision.View captureDecision(ItemBatch batch) {
        return UiClipDecision.chooseCurrent(clipDecision, batch.clipSnapshot, batch.scissorSnapshot,
                UiDrawTransport.compatibleViewport());
    }

    private static boolean emptyCaptureDecision(UiClipDecision.View decision) {
        if (decision == null || !decision.empty()) return false;
        CombatantRenderSystem.ui().frameCost().recordEmptyClipSkip();
        return true;
    }

    private static boolean culledBatchBounds(DrawBatch batch, UiClipDecision.View decision) {
        if (batch == null || decision == null || decision.empty()
                || batch.effectChain.active() || batch.type.usesBlur() || batch.type.usesPreparedGlass()
                || batch.type.requiresMaterialScene() || batch.type.usesClimate() || batch.requiresShaderScene())
            return false;
        if (!batch.rasterBounds.outside(decision, UiDrawTransport.compatibleViewport())) return false;
        CombatantRenderSystem.ui().frameCost().recordEmptyClipSkip();
        return true;
    }

    private static boolean simpleScissor(DrawBatch batch, UiClipDecision.View decision) {
        return decision != null && decision.scissorOnly()
                && !batch.type.usesPreparedGlass() && !batch.type.requiresMaterialScene()
                && !batch.type.usesClimate() && !batch.requiresShaderScene()
                && !batch.effectChain.active();
    }

    private static void applyDrawScissor(List<RhiDrawCommand> draws, int from,
                                         UiClipDecision.View decision, int targetHeight) {
        if (draws == null || decision == null || !decision.scissorOnly()
                || !decision.hasScissor() || from >= draws.size()) return;
        var scissor = UiDrawTransport.drawScissor(decision.scissorX(), decision.scissorY(),
                decision.scissorWidth(), decision.scissorHeight(), targetHeight);
        if (scissor == null || scissor.empty()) return;
        for (int i = from; i < draws.size(); i++) {
            RhiDrawCommand command = draws.get(i);
            if (command != null) draws.set(i, command.withScissor(scissor));
        }
    }

    private static RenderPipeline pipelineFor(DrawBatch batch, boolean analyticClip) {
        if (analyticClip && !batch.type.supportsAnalyticClip()) {
            throw new IllegalStateException("UI batch " + batch.type
                    + " has no ANALYTIC_CLIP pipeline for clip snapshot " + batch.clipSnapshot.id());
        }
        return batch.type.pipelineFor(analyticClip);
    }

    private static void bindAnalyticClip(MeshRenderer builder, DrawBatch batch, boolean analyticClip) {
        if (builder != null && analyticClip) builder.analyticClip(batch.clipSnapshot);
    }

    private static RenderPipeline pipelineFor(DrawBatch batch) {
        if (batch.clipSnapshot.usesAnalyticPipeline() && !batch.type.supportsAnalyticClip()) {
            throw new IllegalStateException("UI batch " + batch.type
                    + " has no ANALYTIC_CLIP pipeline for clip snapshot " + batch.clipSnapshot.id());
        }
        return batch.type.pipelineFor(batch.clipSnapshot);
    }

    private boolean hasClimateBatches() {
        for (Object entry : order) {
            if (entry instanceof DrawBatch batch
                    && (batch.type.usesClimate() || isClimateGlass(batch))
                    && !captureDecision(batch).empty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isClimateGlass(DrawBatch batch) {
        return batch != null && batch.type.usesPreparedGlass()
                && batch.glassVisual != null && batch.glassVisual.shader() != null
                && batch.glassVisual.shader().getPath().endsWith("ui/glass/ui_glass_climate.frag");
    }

    private static GpuTextureView requireClimateField(GpuTextureView view) {
        if (view == null) throw new IllegalStateException("GPU climate field was not prepared");
        return view;
    }

    private static boolean isGlassLens(DrawBatch batch) {
        return batch != null && batch.type.usesPreparedGlass();
    }

    private static RenderPipeline pipelineForGlass(DrawBatch batch, boolean uiUnderlay, boolean analyticClip) {
        if (batch.glassVisual.custom()) {
            return UiGlassVisualPipelines.resolve(batch.glassVisual.shader(), analyticClip, uiUnderlay);
        }
        if (!uiUnderlay) return pipelineFor(batch, analyticClip);
        if (analyticClip) return UiGlassPipelines.UI_LIQUID_GLASS_BATCH_UI_UNDERLAY_ANALYTIC_CLIP;
        return UiGlassPipelines.UI_LIQUID_GLASS_BATCH_UI_UNDERLAY;
    }

    private static UiBlurQuality rendererQuality(UiBlurQuality quality) {
        return quality != null ? quality : UiBlurQuality.LOW;
    }

    private static void bindAnalyticClip(MeshRenderer builder, DrawBatch batch) {
        if (builder != null && batch.clipSnapshot.usesAnalyticPipeline()) {
            builder.analyticClip(batch.clipSnapshot);
        }
    }

    boolean isPureItemBatchOrder() {
        if (order.isEmpty()) return false;
        for (int i = 0, size = order.size(); i < size; i++) {
            if (!(order.get(i) instanceof ItemBatch)) {
                return false;
            }
        }
        return true;
    }

    void collectItemBatches(ObjectArrayList<ItemBatch> destination) {
        if (destination == null || order.isEmpty()) return;
        for (int i = 0, size = order.size(); i < size; i++) {
            Object entry = order.get(i);
            if (entry instanceof ItemBatch itemBatch && !itemBatch.isEmpty()
                    && !captureDecision(itemBatch).empty()) {
                destination.add(itemBatch);
            }
        }
    }

    void deferCurrent(boolean finish) {
        if (order.isEmpty()) {
            if (submissionPins != null) submissionPins.discard();
            stats.noteEmpty(active, poolTotal());
            if (finish) {
                resetSharedBlur();
                active = false;
                stats.setActive(false);
            }
            return;
        }

        int batches = order.size();
        int vertices = 0;
        int indices = 0;
        for (int i = 0; i < order.size(); i++) {
            Object entry = order.get(i);
            if (entry instanceof DrawBatch drawBatch) {
                if (drawBatch.mesh.isBuilding()) drawBatch.mesh.end();
                vertices += drawBatch.mesh.getVertexCount();
                indices += drawBatch.mesh.getIndicesCount();
            } else if (entry instanceof TextBatch textBatch && textBatch.mesh != null) {
                if (textBatch.mesh.isBuilding()) textBatch.mesh.end();
                vertices += textBatch.mesh.getVertexCount();
                indices += textBatch.mesh.getIndicesCount();
            }
        }

        OrderedUiBatcher submitted = this;
        submitted.replayLayer = UiDeferredScheduler.layerForCurrentPhase(isPureItemBatchOrder());
        UiDeferredScheduler.enqueue(new DeferredOrderedSubmit(
                submitted.replayLayer,
                UiDeferredScheduler.snapshotViewport(),
                ScissorFunction.currentSnapshot(),
                ClipFunction.currentSnapshot(),
                submitted
        ));

        owner.detachRecordingQueue(this, !finish);

        stats.update(active, batches, 0, vertices, indices, poolTotal());
        stats.setActive(!finish);
    }

    void prepareAsReplacement(boolean active) {
        resetOrder();
        resetSharedBlur();
        replayLayer = null;
        hudBackdropContribution = false;
        this.active = active;
    }

    public void releaseAfterDeferred() {
        try {
            resetOrder();
        } finally {
            // A failing CPU-owned pin release must not leave the recording reusable as active.
            resetSharedBlur();
            active = false;
            flushing = false;
            replayLayer = null;
            hudBackdropContribution = false;
        }
    }

    private boolean adoptFrameBlurCache(@Nullable GpuTextureView sourceView,
                                        @Nullable GpuSampler sourceSampler,
                                        float screenW,
                                        float screenH,
                                        float uiScale,
                                        UiBlurQuality quality,
                                        float offsetPx,
                                        @Nullable UiRect blurBounds) {
        if (sourceView == null || sourceSampler == null) return false;
        UiBlurQuality normalizedQuality = quality != null ? quality : UiBlurQuality.DEFAULT;
        int sourceW = Math.max(1, Math.round(screenW));
        int sourceH = Math.max(1, Math.round(screenH));
        float normalizedOffset = Float.isFinite(offsetPx) ? Math.max(0.0f, offsetPx) : UiBlurQuality.DEFAULT_OFFSET_PX;
        UiBlurRegion requestedRegion = UiBlurResources.blurRegion(blurBounds, sourceW, sourceH,
                normalizedQuality, normalizedOffset);
        FrameBlurCacheEntry cachedBlur = UiBlurResources.findReusable(
                UiBlurResources.currentFrameId(),
                UiBlurResources.currentPhase(),
                sourceView,
                sourceSampler,
                screenW,
                screenH,
                uiScale,
                normalizedQuality,
                normalizedOffset,
                requestedRegion
        );
        if (cachedBlur == null || cachedBlur.blurredView == null || cachedBlur.blurredSampler == null) {
            resetSharedBlur();
            return false;
        }
        sharedBlurSourceView = sourceView;
        sharedBlurSourceSampler = sourceSampler;
        sharedBlurredView = cachedBlur.blurredView;
        sharedBlurredSampler = cachedBlur.blurredSampler;
        sharedBlurQuality = normalizedQuality;
        sharedBlurOffsetPx = normalizedOffset;
        sharedBlurRegion = cachedBlur.region;
        sharedBlurRevision = cachedBlur.blurRevision;
        return true;
    }

    @Nullable
    GpuTextureView matchingSharedBlurView(@Nullable GpuTextureView sourceView, @Nullable GpuSampler sourceSampler) {
        if (sourceView == null || sourceSampler == null) return null;
        if (sharedBlurredView == null || sharedBlurredSampler == null) return null;
        if (sharedBlurSourceView != sourceView || sharedBlurSourceSampler != sourceSampler) return null;
        if (sharedBlurRevision != UiBlurResources.blurRevision(sourceView)
                || sharedBlurredView.isClosed() || sharedBlurredView.texture().isClosed()) return null;
        return sharedBlurredView;
    }

    @Nullable
    GpuSampler matchingSharedBlurSampler(@Nullable GpuTextureView sourceView, @Nullable GpuSampler sourceSampler) {
        if (matchingSharedBlurView(sourceView, sourceSampler) == null) return null;
        return sharedBlurredSampler;
    }

    int prepareSharedBlur(Minecraft mc,
                                  @Nullable GpuTextureView sourceView,
                                  @Nullable GpuSampler sourceSampler,
                                  float screenW,
                                  float screenH,
                                  float uiScale) {
        return prepareSharedBlur(mc, sourceView, sourceSampler, screenW, screenH, uiScale,
                UiBlurQuality.DEFAULT, UiBlurQuality.DEFAULT_OFFSET_PX, null);
    }

    int prepareSharedBlur(Minecraft mc,
                          @Nullable GpuTextureView sourceView,
                          @Nullable GpuSampler sourceSampler,
                          float screenW,
                          float screenH,
                          float uiScale,
                          UiBlurQuality blurQuality,
                          float offsetPx,
                          @Nullable UiRect blurBounds) {
        return prepareSharedBlurInternal(mc, sourceView, sourceSampler, screenW, screenH, uiScale,
                blurQuality, offsetPx, blurBounds, true);
    }

    private int prepareOrderedTargetBlur(Minecraft mc,
                                         @Nullable GpuTextureView sourceView,
                                         @Nullable GpuSampler sourceSampler,
                                         float screenW, float screenH, float uiScale,
                                         UiBlurQuality quality, float offsetPx, @Nullable UiRect bounds) {
        resetSharedBlur();
        // The first downsample writes to a separate attachment. No full-size copy is needed.
        return prepareSharedBlurInternal(mc, sourceView, sourceSampler, screenW, screenH, uiScale,
                quality, offsetPx, bounds, false);
    }

    private int prepareSharedBlurInternal(Minecraft mc,
                                          @Nullable GpuTextureView sourceView,
                                          @Nullable GpuSampler sourceSampler,
                                          float screenW,
                                          float screenH,
                                          float uiScale,
                                          UiBlurQuality blurQuality,
                                          float offsetPx,
                                          @Nullable UiRect blurBounds,
                                          boolean reusable) {
        if (sourceView == null || sourceSampler == null
                || sourceView.isClosed() || sourceView.texture().isClosed()) {
            return 0;
        }
        UiBlurQuality quality = blurQuality != null ? blurQuality : UiBlurQuality.DEFAULT;
        int iterations = Math.max(1, quality.iterations);
        boolean fine = quality == UiBlurQuality.FINE;
        float passOffset = Float.isFinite(offsetPx) ? Math.max(0.0f, offsetPx) : UiBlurQuality.DEFAULT_OFFSET_PX;
        if (fine && passOffset > UiBlurQuality.FINE_MAX_SIGMA_PX)
            throw new IllegalArgumentException("Fine blur sigma exceeds supported range");
        int fullWidth = Math.max(1, Math.round(screenW));
        int fullHeight = Math.max(1, Math.round(screenH));
        UiBlurRegion requestedRegion = UiBlurResources.blurRegion(
                blurBounds, fullWidth, fullHeight, quality, passOffset);

        reusable &= UiBlurResources.permitsBlurReuse(sourceView);
        if (reusable && matchingSharedBlurView(sourceView, sourceSampler) != null
                && sharedBlurQuality == quality
                && Float.compare(sharedBlurOffsetPx, passOffset) == 0
                && sharedBlurRegion != null
                && sharedBlurRegion.contains(requestedRegion)) {
            return 0;
        }

        long frameId = UiBlurResources.currentFrameId();
        RenderPhase phase = UiBlurResources.currentPhase();
        FrameBlurCacheEntry cachedBlur = reusable
                ? UiBlurResources.findReusable(frameId, phase, sourceView, sourceSampler,
                        screenW, screenH, uiScale, quality, passOffset, requestedRegion)
                : null;
        if (cachedBlur != null) {
            sharedBlurSourceView = sourceView;
            sharedBlurSourceSampler = sourceSampler;
            sharedBlurredView = cachedBlur.blurredView;
            sharedBlurredSampler = cachedBlur.blurredSampler;
            sharedBlurQuality = quality;
            sharedBlurOffsetPx = passOffset;
            sharedBlurRegion = cachedBlur.region;
            sharedBlurRevision = cachedBlur.blurRevision;
            return 0;
        }

        // The same target will be overwritten. Recompute the union, not just the new region,
        // so previously valid pixels retain the complete Kawase kernel support.
        if (reusable && UiBlurResources.isCapturedWorldSource(sourceView)) {
            FrameBlurCacheEntry previous = UiBlurResources.findReusable(frameId, phase, sourceView, sourceSampler,
                    screenW, screenH, uiScale, quality, passOffset, null);
            if (previous != null) requestedRegion = requestedRegion.mergeNearby(previous.region);
        }
        resetSharedBlur();

        int blurProfileLevel = (quality != null ? quality : UiBlurQuality.DEFAULT).ordinal();
        {
            GpuSampler blurSampler = PostProcessManager.getSampler();
            if (blurSampler == null) {
                return 0;
            }

            int sourceW = fullWidth;
            int sourceH = fullHeight;

            // Both implementations overwrite domain-local scratch. Invalidate previous results
            // before the first dispatch, including attempts that fail partway through.
            long writeRevision = UiBlurResources.beginBlurWrite(sourceView);
            // The compute pipeline implements only opaque Dual Kawase. FINE uses the
            // common raster backend on GL/Vulkan, with an explicit full-size intermediate.
            UiComputeBlurBackend.Result computeResult = fine ? null : UiBlurResources.tryComputeBlur(
                    sourceView, sourceSampler, sourceW, sourceH, iterations, passOffset, requestedRegion);
            if (computeResult != null && computeResult.view() != null && computeResult.sampler() != null) {
                sharedBlurSourceView = sourceView;
                sharedBlurSourceSampler = sourceSampler;
                sharedBlurredView = computeResult.view();
                sharedBlurredSampler = computeResult.sampler();
                sharedBlurQuality = quality;
                sharedBlurOffsetPx = passOffset;
                sharedBlurRegion = requestedRegion;
                sharedBlurRevision = writeRevision;
                if (reusable) {
                    UiBlurResources.remember(frameId, phase, sourceView, sourceSampler, sharedBlurredView, sharedBlurredSampler,
                            screenW, screenH, uiScale, quality, passOffset, requestedRegion);
                }
                return 0;
            }

            GpuTextureView currentView = sourceView;
            GpuSampler currentSampler = sourceSampler;
            int drawCalls = 0;

            int downPasses = fine ? 2 : iterations;
            for (int level = 0; level < downPasses; level++) {
                TextureTarget target = fine
                        ? UiBlurResources.ensureFineBlur(fullWidth, fullHeight, sourceView, level == 1)
                        : UiBlurResources.ensureKawaseDown(mc, level, sourceView);
                if (target == null) return 0;
                if (!drawBlurPass(target, currentView, currentSampler, sourceW, sourceH, passOffset, fine && level == 1,
                        requestedRegion, fullWidth, fullHeight, fine)) {
                    return 0;
                }

                currentView = target.getColorTextureView();
                currentSampler = blurSampler;
                sourceW = Math.max(1, target.width);
                sourceH = Math.max(1, target.height);
                drawCalls++;
                if (currentView == null) return 0;
            }

            for (int level = fine ? -1 : iterations - 2; level >= 0; level--) {
                TextureTarget target = UiBlurResources.ensureKawaseUp(mc, level, sourceView);
                if (target == null) return 0;
                if (!drawBlurPass(target, currentView, currentSampler, sourceW, sourceH, passOffset, true,
                        requestedRegion, fullWidth, fullHeight, false)) {
                    return 0;
                }

                currentView = target.getColorTextureView();
                currentSampler = blurSampler;
                sourceW = Math.max(1, target.width);
                sourceH = Math.max(1, target.height);
                drawCalls++;
                if (currentView == null) return 0;
            }

            if (currentView == null) {
                return 0;
            }

            sharedBlurSourceView = sourceView;
            sharedBlurSourceSampler = sourceSampler;
            sharedBlurredView = currentView;
            sharedBlurredSampler = blurSampler;
            sharedBlurQuality = quality;
            sharedBlurOffsetPx = passOffset;
            sharedBlurRegion = requestedRegion;
            sharedBlurRevision = writeRevision;
            if (reusable) {
                UiBlurResources.remember(frameId, phase, sourceView, sourceSampler, currentView, blurSampler,
                        screenW, screenH, uiScale, quality, passOffset, requestedRegion);
            }
            return drawCalls;
        }
    }

    void collectCapturedBlurDemand(UiBlurPlan plan) {
        if (hudBackdropContribution) return;
        for (Object entry : order) {
            if (!(entry instanceof DrawBatch batch) || batch.backdropRequest == null
                    || batch.clipSnapshot.active()
                    || !(batch.type.usesBlur() || batch.type.usesPreparedGlass())) continue;
            if (batch.backdropRequest.sceneSource() != UiBackdropRequest.SceneSource.CAPTURED_SCENE
                    || !batch.backdropRequest.sceneBlur().enabled()) continue;
            UiBlurQuality quality = batch.blurQuality != null
                    ? batch.blurQuality : UiBlurQuality.DEFAULT;
            plan.add(quality.id, batch.blurOffsetPx, batch.backdropRequest.captureBounds());
        }
    }

    private @Nullable UiRect blurBoundsFor(DrawBatch batch) {
        if (batch == null || batch.backdropRequest == null) return null;
        UiRect own = batch.backdropRequest.captureBounds();
        if (own == null || batch.clipSnapshot.active() || hudBackdropContribution
                || batch.backdropRequest.sceneSource() != UiBackdropRequest.SceneSource.CAPTURED_SCENE) {
            return own;
        }
        // Prefer a complete replay-group cluster. Immediate work and groups with a
        // backdrop writer can still plan within this single non-writing batcher.
        UiRect replay = UiBlurResources.REPLAY_BLUR_PLAN.bounds(batch.blurQuality.id, batch.blurOffsetPx, own);
        if (!own.equals(replay)) return replay;
        if (!localBlurPlanReady) {
            if (localBlurPlan == null) localBlurPlan = new UiBlurPlan();
            collectCapturedBlurDemand(localBlurPlan);
            localBlurPlanReady = true;
        }
        return localBlurPlan.bounds(batch.blurQuality.id, batch.blurOffsetPx, own);
    }

    private static final ThreadLocal<BlurPassScratch> BLUR_PASS_SCRATCH =
            ThreadLocal.withInitial(BlurPassScratch::new);

    static final class BlurPassScratch {
        final Matrix4f previousProjection = new Matrix4f();
        final int[] region = new int[4];
        private final Projection projection;
        private final Matrix4f ortho = new Matrix4f();

        BlurPassScratch() {
            this(new Projection());
        }

        BlurPassScratch(Projection projection) {
            this.projection = projection;
        }

        Matrix4f orthoProjection(float width, float height) {
            projection.setupOrtho(-1000.0f, 1000.0f,
                    Math.max(1.0f, width), Math.max(1.0f, height), true);
            return projection.getMatrix(ortho);
        }
    }

    private static boolean drawBlurPass(TextureTarget target,
                                        GpuTextureView sourceView,
                                        GpuSampler sourceSampler,
                                        int sourceW,
                                        int sourceH,
                                        float passOffset,
                                        boolean upOrVertical,
                                        UiBlurRegion fullRegion,
                                        int fullWidth,
                                        int fullHeight,
                                        boolean fine) {
        if (target == null || sourceSampler == null || fullRegion == null
                || !UiSceneResources.canSample(target.getColorTextureView(), sourceView)) return false;
        BlurPassScratch scratch = BLUR_PASS_SCRATCH.get();
        fullRegion.scaleInto(fullWidth, fullHeight, target.width, target.height, scratch.region);
        MeshBuilder compositeMesh = UiBlurResources.ensureBlurRegionMesh(target.width, target.height, scratch.region);
        if (compositeMesh == null) return false;

        MeshRenderer.copyProjection(scratch.previousProjection);
        // The UI caller can be inside a ScissorFunction clip (the Browser root is). Kawase
        // targets are progressively smaller than the main framebuffer, so carrying the caller's
        // framebuffer-space scissor into these offscreen passes eventually places the scissor
        // completely outside the target. Every pass then clears to transparent black and the
        // liquid-glass surface samples a black blur. Preserve the logical clip stack, but suspend
        // its applied GPU scissor for the fullscreen blur chain pass itself.
        // Deferred replay owns a GPU scissor outside ScissorFunction. Prefer suspending that
        // owner; immediate mode falls back to ScissorFunction's tracked scissor.
        boolean suspendedReplayScissor = UiDeferredScheduler.suspendReplayScissorForOffscreenPass();
        boolean suspendedLogicalScissor = !suspendedReplayScissor
                && ScissorFunction.suspendAppliedGpuScissor();
        try {
            MeshRenderer.setProjection(scratch.orthoProjection(target.width, target.height));
            GpuBufferSlice blurUniform = UI_BLUR
                    .vec4("uInputResolution", sourceW, sourceH, 0.0f, 0.0f)
                    .vec4("uSize", target.width, target.height, 0.0f, 0.0f)
                    .vec4("uLocation", 0.0f, 0.0f, 0.0f, 0.0f)
                    .vec4("uParams", passOffset, upOrVertical ? 1.0f : 0.0f, 1.0f, fine ? 2.0f : 1.0f)
                    .vec4("uColor1", 1.0f, 1.0f, 1.0f, 1.0f)
                    .upload(64);
            MeshRenderer.begin()
                    .attachments(target)
                    .clearColor(0x00000000)
                    .pipeline(UiBlurPipelines.UI_BLUR)
                    .mesh(compositeMesh)
                    .uniform(UI_BLUR_BLOCK.name(), blurUniform)
                    .sampler("u_Texture", sourceView, sourceSampler)
                    .end();
            return target.getColorTextureView() != null;
        } finally {
            if (suspendedReplayScissor) {
                UiDeferredScheduler.restoreReplayScissorAfterOffscreenPass(true);
            } else {
                ScissorFunction.restoreAppliedGpuScissor(suspendedLogicalScissor);
            }
            MeshRenderer.setProjection(scratch.previousProjection);
        }
    }

    private static GpuBufferSlice uploadUiBlend(@Nullable UiBackdropBlendSpec requested) {
        UiBackdropBlendSpec spec = requested != null ? requested : UiBackdropBlendSpec.NORMAL;
        int tone0 = spec.tone0Argb();
        int tone1 = spec.tone1Argb();
        return UI_BLEND
                .vec4("uBlendParams", spec.mode().shaderId(), spec.strength(), spec.pivot(), spec.softness())
                .vec4("uBlendTone0",
                        ((tone0 >>> 16) & 0xFF) / 255.0f,
                        ((tone0 >>> 8) & 0xFF) / 255.0f,
                        (tone0 & 0xFF) / 255.0f,
                        ((tone0 >>> 24) & 0xFF) / 255.0f)
                .vec4("uBlendTone1",
                        ((tone1 >>> 16) & 0xFF) / 255.0f,
                        ((tone1 >>> 8) & 0xFF) / 255.0f,
                        (tone1 & 0xFF) / 255.0f,
                        ((tone1 >>> 24) & 0xFF) / 255.0f)
                .upload(64);
    }

    private static GpuBufferSlice uploadUiBackdrop(float uiMix) {
        float safeUiMix = Float.isFinite(uiMix) ? Math.max(0.0f, Math.min(1.0f, uiMix)) : 0.0f;
        return UI_BACKDROP.vec4("uUiBackdrop", safeUiMix, 0.0f, 0.0f, 0.0f).upload(32);
    }

    void resetSharedBlur() {
        sharedBlurSourceView = null;
        sharedBlurRevision = 0L;
        sharedBlurSourceSampler = null;
        sharedBlurredView = null;
        sharedBlurredSampler = null;
        sharedBlurQuality = UiBlurQuality.DEFAULT;
        sharedBlurOffsetPx = UiBlurQuality.DEFAULT_OFFSET_PX;
        sharedBlurRegion = null;
    }

    void resetOrder() {
        if (localBlurPlan != null) localBlurPlan.clear();
        localBlurPlanReady = false;
        if (hasEffectBatches || hasTablePaintBatches) {
            for (int i = 0; i < order.size(); i++) {
                if (order.get(i) instanceof DrawBatch batch) {
                    batch.effectChain = UiEffectChain.NONE;
                    batch.gradientStops = null;
                    batch.gradientDomain = null;
                    batch.shaderMaterial = null;
                } else if (order.get(i) instanceof ItemBatch item) item.effectChain = UiEffectChain.NONE;
            }
            hasEffectBatches = false;
            hasTablePaintBatches = false;
        }
        order.clear();
        for (int i = 0; i < pools.size(); i++) pools.get(i).cursor = 0;
        itemPoolCursor = 0;
        try {
            textCommands.reset();
        } finally {
            if (submissionPins != null) submissionPins.discard();
        }
    }

    public void closeRetainedBuffers() {
        resetOrder();
        resetSharedBlur();
        active = false;
        flushing = false;

        for (ObjectArrayList<DrawBatch> pool : pools) {
            for (int i = 0, size = pool.size(); i < size; i++) {
                DrawBatch batch = pool.get(i);
                if (batch != null && batch.mesh != null) {
                    batch.mesh.close();
                }
            }
        }

        textCommands.close();

        for (int i = 0, size = itemPool.size(); i < size; i++) {
            ItemBatch batch = itemPool.get(i);
            if (batch != null) {
                batch.commands.clear();
                batch.context = null;
                batch.scissor = null;
            }
        }
    }

    int poolTotal() {
        int total = 0;
        for (ObjectArrayList<DrawBatch> pool : pools) {
            total += pool.size();
        }
        return total + itemPool.size() + textCommands.capacity();
    }
}
