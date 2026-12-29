/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.pipeline.ui.UiCompositePipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectPipelines;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import combatant.client.render.engine.ui.effect.UiCompositeSpec.AlphaEncoding;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Render-thread execution of isolated UI composition. A prepared source can contain any
 * geometry, glyphs, images or other content with an explicit alpha contract. Destination
 * captures are ordered through the existing draw stream, never sampled from the write attachment.
 * This execution API does not record authoring scopes or move draws between deferred UI layers.
 */
public final class UiSurfaceCompositor {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIComposite");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    private static final UiIsolatedSourceStack SOURCES = new UiIsolatedSourceStack();
    private static final int EMISSION_PRESENT = 1 << 4;
    private static final double MAX_GROUP_LIGHT_ENERGY = 256.0;
    /** Source-over operation used for ordinary runs that must attenuate previously emitted light. */
    private static final UiCompositeSpec DIRECT_GROUP_BLEND = new UiCompositeSpec(
            new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);
    private static final Vector4f CLEAR_COLOR = new Vector4f(0f, 0f, 0f, 0f);
    private static final ThreadLocal<ScratchPool> SCRATCH = ThreadLocal.withInitial(ScratchPool::new);

    private UiSurfaceCompositor() {}

    /** Borrowed display-color attachment and optional independent linear RGB16F energy plane.
     * The owner initializes both planes, keeps them frame-live, and writes them only through
     * ordered paired composition after energy is present. The energy plane has zero alpha.
     * A paired destination defers display resolve even if its color is opaque.
     */
    public record Destination(GpuTextureView view, AlphaEncoding encoding, @Nullable GpuTextureView emission) {
        public Destination(GpuTextureView view, AlphaEncoding encoding) { this(view, encoding, null); }

        public Destination {
            Objects.requireNonNull(view, "view");
            Objects.requireNonNull(encoding, "encoding");
            if (emission != null) UiSpatialLayers.requireEmissionLayout(view, emission);
        }

        boolean carriesExteriorLight() { return emission != null || encoding == AlphaEncoding.OPAQUE; }
    }

    /** Resolves or transports an owner-prepared color/energy pair, once at a painter-order boundary.
     * Both planes are borrowed; the source must not be an active isolated lease or borrowed scene.
     * Unpaired outputs must be opaque. This is a display resolve, not a world HDR scene write.
     */
    public static void compositeTransported(Destination source, Destination primary,
                                            @Nullable Destination replay, UiCompositeSpec spec) {
        requireExecution();
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(source, "source");
        replay = validateDestinations(primary, replay);
        if (spec.identity()) return;
        if (source.emission() == null) throw new IllegalArgumentException("Expected a paired source");
        if (UiSpatialClip.capture().active())
            throw new IllegalArgumentException("Clipped transported sources require a composition scope");
        requireIndependentSample(source.view());
        requireIndependentSample(source.emission());
        requireExteriorDestinations(primary, replay, spec);
        try (var stream = UiCaptureDrawStream.open(0)) {
            compositePrepared(stream, source.view(), source.encoding(), primary, replay, spec, source.emission());
        }
    }

    /**
     * Composites a prepared source onto the primary and, if distinct, replay destination.
     * The caller executes at a painter-order boundary after earlier producers have submitted.
     * Source coverage must already include intended object clipping and masks. No handles are
     * retained after return. All views must be live, single-sample, equal-size RGBA8 base mips.
     * Replaying uses the same source but captures each destination separately. Unsupported
     * contracts fail before writes; a backend failure after submission may leave partial output.
     *
     * @param source prepared surface, not an active capture slot or either destination
     * @param sourceEncoding actual source storage encoding
     * @param primary destination and its actual storage encoding
     * @param replay optional independent destination of the same extent; a compatible alias is skipped
     * @param spec operation and source opacity
     */
    public static void compositePrepared(GpuTextureView source, AlphaEncoding sourceEncoding,
                                         Destination primary, @Nullable Destination replay, UiCompositeSpec spec) {
        requireExecution();
        requireIndependentSample(source);
        if (SOURCES.hasWrittenEmission(source))
            throw new IllegalArgumentException("A paired source cannot be composited as color only");
        try (var stream = UiCaptureDrawStream.open(0)) {
            compositePrepared(stream, source, sourceEncoding, primary, replay, spec);
        }
    }

    /** Drops logical isolated leases at a frame, reload or backend boundary; GPU storage is pool-owned. */
    static void discardTransientState() {
        SOURCES.reset();
    }

    static UiIsolatedSourceStack activeSourceStack() {
        return SOURCES;
    }

    /**
     * Isolates an already encoded, source-independent ordinary draw range and composites it once.
     * Only declared, unmodified straight/premultiplied source-over UI pipelines are admitted.
     * Commands must target the primary, share its viewport and current scissor, and have no
     * destination reads, clears, depth or replay flags. The transparent source target is reused
     * from the frame pool, so the complete range has premultiplied storage. The replay receives
     * the same source coverage, not a copy of the primary's composited pixels.
     *
     * <p>Called at an execution boundary, not during extraction. The caller transfers the draw
     * handles at entry; skipped or rejected ranges are closed here, and submitted ranges are
     * owned by the RHI from drawMeshes entry. A failed operation is not replayable.</p>
     */
    public static void compositeDraws(List<RhiDrawCommand> draws, Destination primary,
                                      @Nullable Destination replay, UiCompositeSpec spec) {
        Objects.requireNonNull(draws, "draws");
        boolean submitted = false;
        try (var stream = UiCaptureDrawStream.open(0)) {
            requireExecution();
            Objects.requireNonNull(spec, "spec");
            replay = validateDestinations(primary, replay);
            if (draws.isEmpty() || spec.identity()) return;
            requireUnclippedPreparedPair(primary, replay);
            requirePairedOperation(primary, replay, spec);
            for (RhiDrawCommand draw : draws) {
                validateDraw(draw, primary.view(), replay != null ? replay.view() : null);
                for (var binding : draw.samplers) {
                    if (RhiColorReplay.sharesTexture(binding.view(), primary.emission())
                            || replay != null && RhiColorReplay.sharesTexture(binding.view(), replay.emission()))
                        throw new IllegalArgumentException("Isolated draw samples destination energy");
                }
            }

            try (var lease = SOURCES.enter()) {
                var target = CombatantRenderSystem.resources().frameTransient(lease.descriptor(
                        primary.view().getWidth(0), primary.view().getHeight(0)));
                var source = target.getColorTextureView();
                validateSource(source, primary, replay);
                lease.bind(source, primary.view(), replay != null ? replay.view() : null);
                lease.protectDestinations(primary, replay);
                // Retarget all commands before clearing; this also checks read/write aliases.
                var isolated = new ArrayList<RhiDrawCommand>(draws.size());
                for (RhiDrawCommand draw : draws) isolated.add(draw.retargetColor(" / isolated source", source));
                stream.flush();
                clearSource(source);
                submitted = true;
                CombatantRenderSystem.rhi().drawMeshes(isolated);
                lease.enterOutput();
                compositePrepared(stream, source, AlphaEncoding.PREMULTIPLIED, primary, replay, spec);
            }
        } finally {
            if (!submitted) for (RhiDrawCommand draw : draws) {
                if (draw != null && draw.mesh() != null) draw.mesh().close();
            }
        }
    }

    /**
     * Executes a synchronous isolated source producer against a borrowed transparent target.
     * Nested producers may use that destination as their primary target. Each live nesting
     * level owns distinct pool storage; siblings reuse the same logical slot after return.
     * The producer must submit all draws (including clipping and source coverage) before
     * returning, must use premultiplied source-over storage, and must not retain the view,
     * change the frame/backend, or schedule deferred work. Parent clipping is detached during
     * production and applied to the completed group; the producer records only its own local
     * clips and must not restore the captured parent clip. Identity operations skip it entirely.
     * Earlier destination producers must already be submitted. A throwing producer is not
     * composited, and no active source lease survives the failure.
     *
     * @param primary destination at the ordered execution boundary
     * @param replay optional independent destination
     * @param spec operation on the complete isolated source
     * @param producer synchronous render-thread source writer
     */
    public static void compositeScope(Destination primary, @Nullable Destination replay,
                                      UiCompositeSpec spec, Consumer<Destination> producer) {
        compositeScope(primary, replay, spec, producer, null, 0, List.of(), null, false, null);
    }

    /**
     * Composites only a filtered, tinted coverage image of the isolated producer, not its RGB.
     * This is the common mask path for later Shadow/Glow placement; it is not itself a shadow.
     * Enclosing clipping is applied to the filtered result, not to the filter support.
     *
     * @param primary destination at the ordered execution boundary
     * @param replay optional independent destination
     * @param spec operation on the filtered coverage
     * @param producer synchronous render-thread source writer
     * @param filter logical coverage support
     * @param argb straight display-space paint color and alpha
     */
    public static void compositeCoverageScope(Destination primary, @Nullable Destination replay,
                                             UiCompositeSpec spec, Consumer<Destination> producer,
                                             UiCoverageFilter filter, int argb) {
        Objects.requireNonNull(filter, "filter");
        Objects.requireNonNull(spec, "spec");
        if ((argb >>> 24) == 0 || spec.identity()) return;
        compositeScope(primary, replay, spec, producer, filter, argb, List.of(), null, false, null);
    }

    /** Composites one isolated source with shadow layers and independent linear light.
     * Light is resolved into display RGB after the ordinary blend; it never increases alpha.
     * Outer light requires opaque or paired primary/replay targets. Destination-only
     * inversion cannot carry emission. Parent clipping is applied once to the finished group.
     * Inactive layers preserve the ordinary group path.
     */
    public static void compositeSpatialScope(Destination primary, @Nullable Destination replay,
                                             UiCompositeSpec spec, Consumer<Destination> producer,
                                             List<UiSpatialEffect> layers) {
        compositeSpatialScope(primary, replay, spec, producer, layers, null);
    }

    /** Optional bloom shares the isolated producer and resolves through independent emission. */
    public static void compositeSpatialScope(Destination primary, @Nullable Destination replay,
                                             UiCompositeSpec spec, Consumer<Destination> producer,
                                             List<UiSpatialEffect> layers, @Nullable UiBloom bloom) {
        requireSpatialInput(layers);
        compositeScope(primary, replay, spec, producer, null, 0, layers,
                bloom != null && bloom.active() ? bloom : null, false, null);
    }

    /** Opt-in nested transport scope. The producer receives a paired source and may compose
     * children into it synchronously. Direct recording is allowed before the first incoming
     * emission; subsequent geometry must use ordered group composition to attenuate old light.
     * Raw target writes after emission bypass the contract and are forbidden. Descendant energy
     * joins local glow before bloom; the parent opacity is applied exactly once at output.
     */
    public static void compositeTransportScope(Destination primary, @Nullable Destination replay,
                                               UiCompositeSpec spec, Consumer<Destination> producer,
                                               List<UiSpatialEffect> layers, @Nullable UiBloom bloom) {
        requireSpatialInput(layers);
        compositeScope(primary, replay, spec, producer, null, 0, layers,
                bloom != null && bloom.active() ? bloom : null, true, null);
    }

    /**
     * Filters only the isolated producer's premultiplied color before group composition.
     * Closing blur may animate the radius and strength independently of group opacity.
     * Local source clipping is part of the input; enclosing clipping is applied once to output.
     * No scene capture is sampled by the filter, and the producer cannot transport light into
     * the unpaired source. Inactive blur preserves ordinary group composition.
     * @param primary destination at the painter-order boundary
     * @param replay optional independent destination
     * @param spec final group blend and opacity
     * @param producer synchronous isolated source writer
     * @param blur content filter parameters
     */
    public static void compositeContentBlurScope(Destination primary, @Nullable Destination replay,
                                                 UiCompositeSpec spec, Consumer<Destination> producer,
                                                 UiContentBlur blur) {
        Objects.requireNonNull(blur, "blur");
        compositeContentBlurScope(primary, replay, spec, producer, blur, List.of(), null, false);
    }

    /**
     * Composites a group after local spatial layers, inherited energy and bloom have been
     * evaluated, then filters its final color and, if present, independent energy with the
     * same radius and strength fields. The parent clip and group opacity apply only after
     * filtering. When transport is requested, the producer receives a paired source and
     * must observe the ordered write contract of {@link #compositeTransportScope}.
     * @param primary destination at the ordered boundary
     * @param replay optional independent destination
     * @param spec final group blend and opacity
     * @param producer synchronous isolated source writer
     * @param blur shared filter for the completed group
     * @param layers local shadow and glow layers in authoring order
     * @param bloom optional local bloom
     * @param transportSource whether to allocate an independent plane for incoming child light
     * @throws IllegalArgumentException if the light or destination layout is not admitted
     */
    public static void compositeContentBlurScope(Destination primary, @Nullable Destination replay,
                                                 UiCompositeSpec spec, Consumer<Destination> producer,
                                                 UiContentBlur blur, List<UiSpatialEffect> layers,
                                                 @Nullable UiBloom bloom, boolean transportSource) {
        Objects.requireNonNull(blur, "blur");
        requireSpatialInput(layers);
        compositeScope(primary, replay, spec, producer, null, 0, layers,
                bloom != null && bloom.active() ? bloom : null, transportSource, blur.active() ? blur : null);
    }

    private static void requireSpatialInput(List<UiSpatialEffect> layers) {
        Objects.requireNonNull(layers, "layers");
        for (int index = 0; index < layers.size(); index++) Objects.requireNonNull(layers.get(index), "layer");
    }

    private static boolean hasActiveSpatial(List<UiSpatialEffect> layers) {
        for (int index = 0; index < layers.size(); index++) {
            if (layers.get(index).active()) return true;
        }
        return false;
    }

    static List<UiSpatialEffect> activeSpatialLayers(List<UiSpatialEffect> layers) {
        Objects.requireNonNull(layers, "layers");
        int size = layers.size();
        if (size == 0) return List.of();
        ArrayList<UiSpatialEffect> active = null;
        for (int index = 0; index < size; index++) {
            UiSpatialEffect effect = Objects.requireNonNull(layers.get(index), "layer");
            if (effect.active()) {
                if (active != null) active.add(effect);
            } else if (active == null) {
                active = new ArrayList<>(size);
                for (int prefix = 0; prefix < index; prefix++) active.add(layers.get(prefix));
            }
        }
        if (active == null) return List.copyOf(layers);
        return active.isEmpty() ? List.of() : List.copyOf(active);
    }

    private static void compositeScope(Destination primary, @Nullable Destination replay,
                                       UiCompositeSpec spec, Consumer<Destination> producer,
                                       @Nullable UiCoverageFilter filter, int argb, List<UiSpatialEffect> spatial,
                                       @Nullable UiBloom bloom, boolean transportSource, @Nullable UiContentBlur contentBlur) {
        requireExecution();
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(producer, "producer");
        replay = validateDestinations(primary, replay);
        if (spec.identity()) return;
        // An empty enclosing hard clip cannot produce coverage; skip before source/filter resources.
        if (emptyParentClip()) return;
        var parentClip = UiSpatialClip.capture();
        if (parentClip.active()) parentClip.requireViewport(requireCoverageViewport(primary.view()));
        Destination distinctReplay = replay;
        parentClip.withUnclipped(() -> compositeScopeUnclipped(primary, distinctReplay, spec,
                producer, filter, argb, spatial, bloom, transportSource, parentClip, contentBlur));
    }

    private static boolean emptyParentClip() {
        var shape = ClipFunction.currentSnapshot();
        if (shape != null && shape.active()) {
            var bounds = shape.logicalBounds();
            if (!(bounds.width() > 0f && bounds.height() > 0f)) return true;
        }
        var scissor = GlobalScissorState.snapshot();
        return scissor != null && (scissor.width() <= 0 || scissor.height() <= 0);
    }

    private static void compositeScopeUnclipped(Destination primary, @Nullable Destination replay,
                                                UiCompositeSpec spec, Consumer<Destination> producer,
                                                @Nullable UiCoverageFilter filter, int argb, List<UiSpatialEffect> spatial,
                                                @Nullable UiBloom bloom, boolean transportSource, UiSpatialClip parentClip,
                                                @Nullable UiContentBlur contentBlur) {
        requirePairedOperation(primary, replay, spec);
        if (transportSource) requireExteriorDestinations(primary, replay, spec);
        boolean exterior = primary.carriesExteriorLight() && (replay == null || replay.carriesExteriorLight());
        int spatialWidth = 0;
        int spatialHeight = 0;
        ViewportContext spatialViewport = null;
        try (var stream = UiCaptureDrawStream.open(0); var lease = SOURCES.enter(); var targets = acquireScratch()) {
            UiSpatialLayerPlan layers = targets.spatialLayers;
            if (spatial.isEmpty() || !hasActiveSpatial(spatial)) {
                layers.clear();
            } else {
                GpuTextureView view = primary.view();
                spatialWidth = view.getWidth(0);
                spatialHeight = view.getHeight(0);
                spatialViewport = requireCoverageViewport(view);
                layers.resolve(spatialWidth, spatialHeight, spatialViewport, spatial);
            }
            validateEmissionContract(layers, exterior, spec);
            validateBloomContract(bloom, exterior, spec);
            UiCoverageFilter.PixelSupport bloomSupport = resolveBloom(primary.view(), bloom);
            UiContentBlur.Resolved contentSupport = resolveContentBlur(primary.view(), contentBlur);
            UiCoverageFilter.PixelSupport support = null;
            if (filter != null) {
                var viewport = requireCoverageViewport(primary.view());
                support = filter.resolve(primary.view().getWidth(0), primary.view().getHeight(0),
                        viewport.width(), viewport.height());
            }
            var target = CombatantRenderSystem.resources().frameTransient(lease.descriptor(
                    primary.view().getWidth(0), primary.view().getHeight(0)));
            var source = target.getColorTextureView();
            validateSource(source, primary, replay);
            lease.bind(source, primary.view(), replay != null ? replay.view() : null);
            lease.protectDestinations(primary, replay);
            GpuTextureView sourceEnergy = null;
            if (transportSource) {
                sourceEnergy = effectTarget(primary, replay, lease.emissionDescriptor(source.getWidth(0), source.getHeight(0)));
                lease.bindEmission(sourceEnergy);
            }
            clearSource(source);
            if (sourceEnergy != null) clearSource(sourceEnergy);
            var sourceDestination = new Destination(source, AlphaEncoding.PREMULTIPLIED, sourceEnergy);
            // Producer-local clip changes must not affect the subsequent fullscreen filtering.
            UiSpatialClip.unclipped(() -> producer.accept(sourceDestination));
            if (transportSource) requireExteriorDestinations(primary, replay, spec);
            var original = source;
            var inherited = lease.writtenEmission();
            GpuTextureView emission = null;
            if (support != null) {
                var viewport = requireCoverageViewport(primary.view());
                int width = source.getWidth(0), height = source.getHeight(0);
                if (!support.equals(filter.resolve(width, height, viewport.width(), viewport.height())))
                    throw new IllegalStateException("Coverage viewport changed during isolated recording");
                var first = coverageTarget(primary, replay, width, height, false);
                var second = support.identity() ? null : coverageTarget(primary, replay, width, height, true);
                source = UiCoverageMask.render(source, first, second, support, argb);
            } else if (!layers.isEmpty()) {
                ViewportContext currentViewport = requireCoverageViewport(primary.view());
                GpuTextureView currentView = primary.view();
                if (currentViewport.width() != spatialViewport.width()
                        || currentViewport.height() != spatialViewport.height()
                        || currentView.getWidth(0) != spatialWidth
                        || currentView.getHeight(0) != spatialHeight) {
                    if (!layers.matchesResolution(currentView.getWidth(0), currentView.getHeight(0), currentViewport))
                        throw new IllegalStateException("Spatial viewport changed during isolated recording");
                }
                int width = source.getWidth(0), height = source.getHeight(0);
                boolean filtered = false;
                for (int index = 0; index < layers.size(); index++) {
                    if (!layers.supportIdentity(index)) {
                        filtered = true;
                        break;
                    }
                }
                var maskA = filtered ? coverageTarget(primary, replay, width, height, false) : null;
                var maskB = filtered ? coverageTarget(primary, replay, width, height, true) : null;
                var scratch = targets.spatial;
                scratch.clear();
                int count = UiSpatialLayers.scratchCount(layers);
                for (int slot = 0; slot < count; slot++) scratch.add(effectTarget(primary, replay,
                        UiSpatialLayers.descriptor(width, height, slot)));
                var energy = targets.energy;
                energy.clear();
                int energyCount = UiSpatialLayers.emissionScratchCount(layers);
                for (int slot = 0; slot < energyCount; slot++) energy.add(effectTarget(primary, replay,
                        UiSpatialLayers.emissionDescriptor(width, height, slot)));
                var result = UiSpatialLayers.render(source, maskA, maskB, scratch, energy, layers);
                source = result.color();
                emission = result.emission();
            }
            if (inherited != null) {
                if (emission == null) emission = inherited;
                else {
                    var merge = effectTarget(primary, replay,
                            UiEmissionTransport.descriptor(original.getWidth(0), original.getHeight(0), true));
                    emission = UiEmissionTransport.merge(original, inherited, emission, merge);
                }
            }
            if (bloomSupport != null) {
                if (!bloomSupport.equals(resolveBloom(primary.view(), bloom)))
                    throw new IllegalStateException("Bloom viewport changed during isolated recording");
                int width = original.getWidth(0), height = original.getHeight(0);
                var first = effectTarget(primary, replay, UiBloomPass.descriptor(width, height, 0));
                var second = effectTarget(primary, replay, UiBloomPass.descriptor(width, height, 1));
                emission = UiBloomPass.render(original, source, emission, first, second, bloom, bloomSupport);
            }
            if (contentSupport != null) {
                if (!contentSupport.equals(resolveContentBlur(primary.view(), contentBlur)))
                    throw new IllegalStateException("Content blur viewport changed during isolated recording");
                // Acquire both sets before filtering either plane. Distinct format-specific keys
                // keep the filtered color live while the same kernel is applied to linear energy.
                var colorScratch = targets.colorBlur;
                colorScratch.clear();
                fillContentBlurTargets(primary, replay, source, contentBlur, colorScratch);
                List<GpuTextureView> energyScratch;
                if (emission == null) {
                    energyScratch = List.of();
                } else {
                    energyScratch = targets.energyBlur;
                    energyScratch.clear();
                    fillContentBlurTargets(primary, replay, emission, contentBlur, energyScratch);
                }
                if (emission != null) {
                    UiSpatialLayers.requireEmissionLayout(source, emission);
                    for (var colorTarget : colorScratch) {
                        if (!RhiColorReplay.canSample(colorTarget, emission))
                            throw new IllegalArgumentException("Color blur scratch aliases energy");
                        for (var energyTarget : energyScratch)
                            if (!RhiColorReplay.canSample(colorTarget, energyTarget))
                                throw new IllegalArgumentException("Color and energy blur scratch alias");
                    }
                    for (var energyTarget : energyScratch)
                        if (!RhiColorReplay.canSample(energyTarget, source))
                            throw new IllegalArgumentException("Energy blur scratch aliases color");
                }
                source = UiContentBlurPass.render(source, colorScratch, contentBlur, contentSupport);
                if (emission != null)
                    emission = UiContentBlurPass.render(emission, energyScratch, contentBlur, contentSupport);
            }
            GpuTextureView clipMask = null;
            if (parentClip.active()) {
                var viewport = requireCoverageViewport(primary.view());
                parentClip.requireViewport(viewport);
                clipMask = effectTarget(primary, replay, UiSpatialClip.descriptor(source.getWidth(0), source.getHeight(0)));
                if (!RhiColorReplay.canSample(source, clipMask))
                    throw new IllegalArgumentException("Final clip aliases composed source");
                clearSource(clipMask);
                parentClip.render(clipMask, viewport);
            }
            lease.enterOutput();
            compositePrepared(stream, source, AlphaEncoding.PREMULTIPLIED, primary, replay, spec, emission, clipMask);
        }
    }

    /** Validate before calling the producer. Bound the local layer energy; deeper transport
     * additionally saturates to the finite RGB16F range at each energy write.
     */
    static void validateEmissionContract(List<UiSpatialEffect.Resolved> layers, boolean exterior,
                                         UiCompositeSpec spec) {
        double strength = 0.0;
        for (var layer : layers) {
            var effect = layer.effect();
            if (effect.kind() != UiSpatialEffect.Kind.GLOW || !effect.active()) continue;
            if (spec.operation() instanceof UiCompositeSpec.DestinationInvert)
                throw new IllegalArgumentException("Destination-only inversion cannot carry light emission");
            if (effect.placement() == UiSpatialEffect.Placement.OUTER
                    && !exterior)
                throw new IllegalArgumentException("Outer light requires opaque destinations or an independent emission attachment");
            strength += effect.intensity() * ((effect.argb() >>> 24) / 255.0);
        }
        if (strength > MAX_GROUP_LIGHT_ENERGY) throw new IllegalArgumentException("Combined light energy exceeds supported accumulation range");
    }

    static void validateEmissionContract(UiSpatialLayerPlan layers, boolean exterior,
                                         UiCompositeSpec spec) {
        double strength = 0.0;
        for (int index = 0; index < layers.size(); index++) {
            var effect = layers.effect(index);
            if (effect.kind() != UiSpatialEffect.Kind.GLOW || !effect.active()) continue;
            if (spec.operation() instanceof UiCompositeSpec.DestinationInvert)
                throw new IllegalArgumentException("Destination-only inversion cannot carry light emission");
            if (effect.placement() == UiSpatialEffect.Placement.OUTER
                    && !exterior)
                throw new IllegalArgumentException("Outer light requires opaque destinations or an independent emission attachment");
            strength += effect.intensity() * ((effect.argb() >>> 24) / 255.0);
        }
        if (strength > MAX_GROUP_LIGHT_ENERGY) throw new IllegalArgumentException("Combined light energy exceeds supported accumulation range");
    }

    /** Bloom spreads beyond coverage, so unpaired transparent targets cannot encode it. */
    static void validateBloomContract(@Nullable UiBloom bloom, boolean exterior, UiCompositeSpec spec) {
        if (bloom == null || !bloom.active() || spec.identity()) return;
        if (spec.operation() instanceof UiCompositeSpec.DestinationInvert
                || !exterior)
            throw new IllegalArgumentException("Bloom requires opaque or paired color-blend destinations");
    }

    private static void requirePairedOperation(Destination primary, @Nullable Destination replay, UiCompositeSpec spec) {
        if (primary.emission() == null && (replay == null || replay.emission() == null)) return;
        if (spec.operation() instanceof UiCompositeSpec.DestinationInvert)
            throw new IllegalArgumentException("Destination inversion on paired light is not defined");
        requireCoverageViewport(primary.view());
    }

    private static void requireExteriorDestinations(Destination primary, @Nullable Destination replay, UiCompositeSpec spec) {
        if (spec.operation() instanceof UiCompositeSpec.DestinationInvert
                || !primary.carriesExteriorLight() || replay != null && !replay.carriesExteriorLight())
            throw new IllegalArgumentException("Transported light requires opaque or paired color-blend destinations");
        requireCoverageViewport(primary.view());
    }

    /** Resolves the logical field and physical support before allocating or recording a source. */
    private static @Nullable UiContentBlur.Resolved resolveContentBlur(GpuTextureView destination,
                                                                      @Nullable UiContentBlur blur) {
        if (blur == null || !blur.active()) return null;
        var viewport = requireCoverageViewport(destination);
        return blur.resolve(destination.getWidth(0), destination.getHeight(0), viewport.width(), viewport.height());
    }

    private static @Nullable UiCoverageFilter.PixelSupport resolveBloom(GpuTextureView destination,
                                                                        @Nullable UiBloom bloom) {
        if (bloom == null || !bloom.active()) return null;
        var viewport = requireCoverageViewport(destination);
        return bloom.resolve(destination.getWidth(0), destination.getHeight(0), viewport.width(), viewport.height());
    }

    static List<UiSpatialEffect.Resolved> resolveSpatialLayers(int width, int height,
                                                              ViewportContext viewport,
                                                              List<UiSpatialEffect> layers) {
        if (layers.isEmpty()) return List.of();
        int count = layers.size();
        UiSpatialEffect.Resolved[] resolved = new UiSpatialEffect.Resolved[count];
        float logicalWidth = viewport.width();
        float logicalHeight = viewport.height();
        for (int index = 0; index < count; index++) {
            resolved[index] = layers.get(index).resolve(width, height, logicalWidth, logicalHeight);
        }
        return List.of(resolved);
    }

    private static ViewportContext requireCoverageViewport(GpuTextureView destination) {
        var viewport = UiDrawTransport.compatibleViewport();
        if (viewport == null || !UiDrawTransport.compatibleTarget(destination, viewport, null))
            throw new IllegalArgumentException("Filtered coverage requires a compatible screen destination");
        return viewport;
    }

    /** Acquires frame-owned slots for one plane; no energy slots exist for a color-only group. */
    private static void fillContentBlurTargets(Destination primary, @Nullable Destination replay,
                                               GpuTextureView plane, UiContentBlur blur,
                                               List<GpuTextureView> out) {
        int count = UiContentBlurPass.scratchCount(blur);
        int width = plane.getWidth(0);
        int height = plane.getHeight(0);
        var format = plane.texture().getFormat();
        for (int slot = 0; slot < count; slot++) {
            out.add(effectTarget(primary, replay, UiContentBlurPass.descriptor(width, height, slot, format)));
        }
    }

    static TextureScratch acquireScratch() {
        return SCRATCH.get().enter();
    }

    static final class TextureScratch implements AutoCloseable {
        final ArrayList<GpuTextureView> spatial = new ArrayList<>(3);
        final ArrayList<GpuTextureView> energy = new ArrayList<>(2);
        final ArrayList<GpuTextureView> colorBlur = new ArrayList<>(5);
        final ArrayList<GpuTextureView> energyBlur = new ArrayList<>(5);
        final UiSpatialLayerPlan spatialLayers = new UiSpatialLayerPlan();
        private boolean closed;

        @Override
        public void close() {
            if (closed) return;
            SCRATCH.get().release(this);
            closed = true;
            spatial.clear();
            energy.clear();
            colorBlur.clear();
            energyBlur.clear();
            spatialLayers.clear();
        }
    }

    private static final class ScratchPool {
        private final ArrayList<TextureScratch> slots = new ArrayList<>(4);
        private int depth;

        TextureScratch enter() {
            TextureScratch slot;
            if (depth == slots.size()) {
                slot = new TextureScratch();
                slots.add(slot);
            } else {
                slot = slots.get(depth);
            }
            slot.closed = false;
            depth++;
            return slot;
        }

        void release(TextureScratch slot) {
            if (depth <= 0 || slots.get(depth - 1) != slot) {
                throw new IllegalStateException("UI scratch scopes must close in nesting order");
            }
            depth--;
        }
    }

    private static GpuTextureView coverageTarget(Destination primary, @Nullable Destination replay,
                                                  int width, int height, boolean second) {
        return effectTarget(primary, replay, UiCoverageMask.descriptor(width, height, second));
    }

    private static GpuTextureView effectTarget(Destination primary, @Nullable Destination replay,
                                               TransientTargetDescriptor descriptor) {
        var target = CombatantRenderSystem.resources().frameTransient(descriptor);
        if (target == null) throw new IllegalStateException("Spatial effect scratch unavailable");
        var view = target.getColorTextureView();
        if (descriptor.colorFormat() == GpuFormat.RGBA16_FLOAT) {
            // No HDR fallback here: an RGBA8 allocation cannot carry the linear energy contract.
            validateEmissionSource(view, primary, replay);
        } else validateSource(view, primary, replay);
        if (SOURCES.protects(view)) throw new IllegalArgumentException("Effect scratch aliases live composition storage");
        return view;
    }

    private static void clearSource(GpuTextureView source) {
        UiPassExecutor.invalidateCapturedWrite(source);
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(source.texture(), CLEAR_COLOR);
    }

    /** Uses an existing ordered stream; pending writes and readers are submitted at the capture barrier. */
    static void compositePrepared(UiCaptureDrawStream stream, GpuTextureView source, AlphaEncoding sourceEncoding,
                                  Destination primary, @Nullable Destination replay, UiCompositeSpec spec) {
        compositePrepared(stream, source, sourceEncoding, primary, replay, spec, null);
    }

    private static void compositePrepared(UiCaptureDrawStream stream, GpuTextureView source, AlphaEncoding sourceEncoding,
                                          Destination primary, @Nullable Destination replay, UiCompositeSpec spec,
                                          @Nullable GpuTextureView emission) {
        compositePrepared(stream, source, sourceEncoding, primary, replay, spec, emission, null);
    }

    private static void requireUnclippedPreparedPair(Destination primary, @Nullable Destination replay) {
        // Pre-encoded input has no detached parent-clip boundary; do not silently double-clip it.
        if ((primary.emission() != null || replay != null && replay.emission() != null)
                && (GlobalScissorState.logicalSnapshot() != null || ScissorFunction.currentSnapshot().active()
                || ClipFunction.currentSnapshot().active()))
            throw new IllegalArgumentException("Clipped paired sources require a composition scope");
    }

    private static void compositePrepared(UiCaptureDrawStream stream, GpuTextureView source, AlphaEncoding sourceEncoding,
                                          Destination primary, @Nullable Destination replay, UiCompositeSpec spec,
                                          @Nullable GpuTextureView emission, @Nullable GpuTextureView clipMask) {
        Objects.requireNonNull(stream, "stream");
        Objects.requireNonNull(sourceEncoding, "sourceEncoding");
        Objects.requireNonNull(spec, "spec");
        replay = validateDestinations(primary, replay);
        validateSource(source, primary, replay);
        if (spec.identity()) return;
        if (clipMask == null) requireUnclippedPreparedPair(primary, replay);
        requirePairedOperation(primary, replay, spec);
        if (emission != null) {
            validateEmissionSource(emission, primary, replay);
            UiSpatialLayers.requireEmissionLayout(source, emission);
        }
        if (clipMask != null) {
            validateSource(clipMask, primary, replay);
            if (!RhiColorReplay.canSample(source, clipMask))
                throw new IllegalArgumentException("Composite mask aliases source");
        }
        GpuTextureView transport = null;
        if (primary.emission() != null || replay != null && replay.emission() != null) {
            transport = effectTarget(primary, replay, UiEmissionTransport.descriptor(source.getWidth(0), source.getHeight(0), false));
            if (primary.emission() != null) {
                UiEmissionTransport.validate(source, emission, primary.emission(), transport);
                UiEmissionTransport.validateClip(source, primary.emission(), transport, clipMask);
            }
            if (replay != null && replay.emission() != null) {
                UiEmissionTransport.validate(source, emission, replay.emission(), transport);
                UiEmissionTransport.validateClip(source, replay.emission(), transport, clipMask);
            }
        }
        compositeOne(stream, source, sourceEncoding, primary, spec, emission, transport, clipMask);
        if (replay != null) compositeOne(stream, source, sourceEncoding, replay, spec, emission, transport, clipMask);
    }

    /**
     * Appends an ordered source-independent run to the current source lease. Before incoming
     * light, the run writes directly into the source. Afterwards a normal isolated child
     * attenuates the existing energy by its actual coverage through the paired compositor.
     * No recorder is invoked twice, and the original source is never sampled by its draws.
     * @param destination exact current borrowed premultiplied source pair
     * @param recorder synchronous detached CPU recording
     * @throws IllegalArgumentException if the destination is not the active source contract
     */
    static void appendIsolatedDirect(Destination destination, Consumer<OrderedUiBatcher> recorder) {
        requireExecution();
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(recorder, "recorder");
        if (destination.encoding() != AlphaEncoding.PREMULTIPLIED || !SOURCES.isCurrent(destination.view()))
            throw new IllegalArgumentException("Expected current isolated source");
        SOURCES.requireDestinationPair(destination);
        if (SOURCES.directWritable(destination)) {
            CombatantRenderSystem.ui().drawIsolatedDirect(destination, recorder);
        } else {
            compositeScope(destination, null, DIRECT_GROUP_BLEND,
                    source -> CombatantRenderSystem.ui().drawIsolatedDirect(source, recorder));
        }
    }

    static void requireActiveSource(Destination destination) {
        requireExecution();
        Objects.requireNonNull(destination, "destination");
        if (destination.encoding() != AlphaEncoding.PREMULTIPLIED || !SOURCES.directWritable(destination))
            throw new IllegalArgumentException("Expected active isolated source before transported light; use an ordered child group otherwise");
    }

    private static void requireExecution() {
        if (UiDeferredScheduler.shouldDefer())
            throw new IllegalStateException("Surface composition requires ordered execution, not UI extraction");
    }

    /** Returns the distinct replay after checking both destination contracts. */
    static @Nullable Destination validateDestinations(Destination primary, @Nullable Destination replay) {
        Objects.requireNonNull(primary, "primary");
        requireCaptureLayout(primary.view());
        SOURCES.requireDestinationPair(primary);
        requireDestinationEmission(primary);
        if (UiSceneResources.isCurrentTargetSnapshot(primary.view()))
            throw new IllegalArgumentException("Composite destination cannot be a borrowed capture slot");
        if (replay == null) return null;
        requireCaptureLayout(replay.view());
        SOURCES.requireDestinationPair(replay);
        requireDestinationEmission(replay);
        if (UiSceneResources.isCurrentTargetSnapshot(replay.view()))
            throw new IllegalArgumentException("Composite replay cannot be a borrowed capture slot");
        if (!RhiColorReplay.compatible(primary.view(), replay.view()))
            throw new IllegalArgumentException("Incompatible composite replay extent");
        if (RhiColorReplay.sharesTexture(primary.view(), replay.view())) {
            if (primary.encoding() != replay.encoding()
                    || !sameOptionalTexture(primary.emission(), replay.emission()))
                throw new IllegalArgumentException("Aliased destinations disagree on color/energy contract");
            return null;
        }
        if (RhiColorReplay.sharesTexture(primary.emission(), replay.emission())
                || RhiColorReplay.sharesTexture(primary.view(), replay.emission())
                || RhiColorReplay.sharesTexture(replay.view(), primary.emission()))
            throw new IllegalArgumentException("Distinct destinations share color/energy storage");
        return replay;
    }

    private static void requireDestinationEmission(Destination destination) {
        var emission = destination.emission();
        if (emission == null) return;
        UiSpatialLayers.requireEmissionLayout(destination.view(), emission);
        if (UiSceneResources.isCurrentTargetSnapshot(emission) || UiBlurResources.isCapturedWorldSource(emission)
                || UiBlurResources.isUiUnderlaySource(emission))
            throw new IllegalArgumentException("Emission destination cannot use borrowed scene or capture storage");
    }

    private static boolean sameOptionalTexture(@Nullable GpuTextureView a, @Nullable GpuTextureView b) {
        return a == b || RhiColorReplay.sharesTexture(a, b);
    }

    /** Validates the input before a capture can overwrite a borrowed snapshot. */
    static void validateSource(GpuTextureView source, Destination primary, @Nullable Destination replay) {
        requireCaptureLayout(source);
        if (!RhiColorReplay.compatible(primary.view(), source)
                || !RhiColorReplay.canSample(primary.view(), source)
                || replay != null && !RhiColorReplay.canSample(replay.view(), source)
                || UiSceneResources.isCurrentTargetSnapshot(source))
            throw new IllegalArgumentException("Composite source aliases writable or capture storage, or has wrong extent");
    }

    private static void validateEmissionSource(GpuTextureView emission, Destination primary,
                                               @Nullable Destination replay) {
        UiSpatialLayers.requireEmissionLayout(primary.view(), emission);
        if (replay != null) UiSpatialLayers.requireEmissionLayout(replay.view(), emission);
        if (RhiColorReplay.sharesTexture(emission, primary.emission())
                || replay != null && RhiColorReplay.sharesTexture(emission, replay.emission()))
            throw new IllegalArgumentException("Emission source aliases destination energy");
        if (!SOURCES.isCurrentEmission(emission)) requireIndependentSample(emission);
    }

    private static void requireCaptureLayout(GpuTextureView view) {
        if (UiSceneResources.captureDescriptor(UiSceneResources.CaptureSlot.PRIMARY, view) == null)
            throw new IllegalArgumentException("Composite requires live single-sample RGBA8 base-mip storage");
    }

    /** The isolated source must have well-defined alpha accumulation and cannot depend on the target. */
    static void validateDraw(RhiDrawCommand draw, GpuTextureView target, @Nullable GpuTextureView replay) {
        if (draw == null || draw.colorAttachment != target || draw.uiUnderlayReplay
                || draw.colorAttachments.size() != 1 || draw.depthAttachment != null
                || draw.clearsAnyColorAttachment() || draw.clearDepth.isPresent())
            throw new IllegalArgumentException("Expected a primary load-only color draw");
        requireSourceOver(draw.pipeline);
        for (var binding : draw.samplers) {
            if (!RhiColorReplay.canSample(target, binding.view())
                    || replay != null && !RhiColorReplay.canSample(replay, binding.view())
                    || UiSceneResources.isCurrentTargetSnapshot(binding.view()))
                throw new IllegalArgumentException("Isolated draw samples a destination or borrowed capture");
        }
    }

    static void requireIndependentSample(GpuTextureView view) {
        if (!RhiColorReplay.isLive(view) || SOURCES.protects(view)
                || UiSceneResources.isCurrentTargetSnapshot(view)
                || UiBlurResources.isCapturedWorldSource(view) || UiBlurResources.isUiUnderlaySource(view))
            throw new IllegalArgumentException("Isolated direct source samples borrowed composition or scene storage");
    }

    static void requireSourceOver(RenderPipeline pipeline) {
        UiSurfaceEffectPipelines.requireSupported(pipeline);
        var blend = pipeline.getColorTargetStates().getFirst().blendFunction().orElse(null);
        if (!supportsSourceOver(blend))
            throw new IllegalArgumentException("Isolated source requires source-over alpha accumulation");
    }

    static boolean supportsSourceOver(@Nullable BlendFunction blend) {
        return BlendFunction.TRANSLUCENT.equals(blend)
                || BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA.equals(blend);
    }

    /** Submits the snapshot reader immediately, before the next capture can reuse its slot. */
    private static void compositeOne(UiCaptureDrawStream stream, GpuTextureView source, AlphaEncoding sourceEncoding,
                                     Destination destination, UiCompositeSpec spec, @Nullable GpuTextureView emission,
                                     @Nullable GpuTextureView transport, @Nullable GpuTextureView clipMask) {
        var displayEmission = destination.emission() == null ? emission : null;
        var snapshot = stream.captureTarget(destination.view(), false);
        if (snapshot == null || !RhiColorReplay.canSample(destination.view(), snapshot)
                || RhiColorReplay.sharesTexture(source, snapshot)
                || RhiColorReplay.sharesTexture(emission, snapshot)
                || RhiColorReplay.sharesTexture(clipMask, snapshot))
            throw new IllegalStateException("Could not acquire independent composite destination snapshot");
        var state = WRITER.vec4("uCompositeParams", spec.operation().shaderId(), spec.operation().strength(),
                spec.opacity(), AlphaEncoding.pack(sourceEncoding, destination.encoding())
                        | (displayEmission == null ? 0 : EMISSION_PRESENT)
                        | (clipMask == null ? 0 : UiSpatialClip.MASK_PRESENT)).upload(64);
        var sampler = PostProcessManager.getSampler();
        var command = FullscreenDrawCommand.builder("UI surface composite")
                .pipeline(UiCompositePipelines.COMPOSITE).colorAttachment(destination.view())
                .uniform(BLOCK.name(), state).sampler("u_CompositeSource", source, sampler)
                .sampler("u_CompositeDestination", snapshot, sampler)
                .sampler("u_CompositeEmission", displayEmission == null ? source : displayEmission, sampler)
                .sampler("u_CompositeClip", clipMask == null ? source : clipMask, sampler).build();
        // Source coverage already encodes clipping; the fullscreen backend writes the exact
        // destination outside that coverage. Invalidate before any possibly partial write.
        UiPassExecutor.invalidateCapturedWrite(destination.view());
        CombatantRenderSystem.rhi().drawFullscreen(command);
        if (destination.emission() != null) {
            // Mark before transport submission: a failed partial pass must not allow raw direct writes.
            if (emission != null) SOURCES.noteEmissionWrite(destination.emission());
            UiEmissionTransport.over(source, sourceEncoding, emission, destination.emission(),
                    Objects.requireNonNull(transport, "transport scratch"), spec.opacity(), clipMask);
        }
    }
}
