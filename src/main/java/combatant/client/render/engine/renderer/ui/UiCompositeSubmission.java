/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * One ordered, isolated composition group. The specification is detached CPU state;
 * targets are resolved only at execution, after preceding UI writes. No source texture
 * or mesh handle is retained by the submission itself.
 *
 * <p>Callbacks are trusted native lowering code. They may capture immutable authoring
 * data, not borrowed GPU views or unsubmitted mesh handles. Asset acquisition and pins
 * remain the producer's responsibility under the existing frame ownership contract.
 * The producer must submit all source draws synchronously into the supplied target,
 * with premultiplied source-over storage and its own local clipping. The enclosing clip
 * is detached and applied once to the finished group. It must
 * not enqueue ordinary facade draws (which still resolve the normal framebuffer), or
 * defer work past the source lease. Nested groups use the synchronous compositor scope.</p>
 *
 * @param spec operation on the complete group
 * @param destinations resolves the primary and optional independent replay at execution
 * @param producer synchronous source lowering callback
 * @param coverage optional coverage-only filter and tint; mutually exclusive with spatial layers
 * @param spatial immutable active paints to apply to the original isolated group
 * @param bloom optional bright-pass and RGB energy filter
 * @param transportSource whether nested producers need their own independent energy plane
 */
public record UiCompositeSubmission(UiCompositeSpec spec, DestinationResolver destinations,
                                    Consumer<UiSurfaceCompositor.Destination> producer, @Nullable Coverage coverage,
                                    List<UiSpatialEffect> spatial, @Nullable UiBloom bloom, boolean transportSource)
        implements UiBatchPlan.Work {
    static final String PASS_LABEL = "Ui.IsolatedSurface";

    public UiCompositeSubmission {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(destinations, "destinations");
        Objects.requireNonNull(producer, "producer");
        spatial = List.copyOf(spatial).stream().filter(UiSpatialEffect::active).toList();
        if (bloom != null && !bloom.active()) bloom = null;
        if (coverage != null && (!spatial.isEmpty() || bloom != null || transportSource))
            throw new IllegalArgumentException("Coverage-only output cannot contain spatial layers, bloom or transported light");
        // Keep identity visible to the existing renderer ingress before it splits a batch.
        if (coverage != null && (coverage.argb() >>> 24) == 0)
            spec = new UiCompositeSpec(spec.operation(), 0f);
    }

    public UiCompositeSubmission(UiCompositeSpec spec, DestinationResolver destinations,
                                 Consumer<UiSurfaceCompositor.Destination> producer) {
        this(spec, destinations, producer, null, List.of(), null, false);
    }

    /** Immutable filter and paint for coverage-only composition; no GPU handle escapes. */
    public record Coverage(UiCoverageFilter filter, int argb) {
        public Coverage { Objects.requireNonNull(filter, "filter"); }
    }

    /**
     * Records source-independent UI into a detached batcher during ordered execution.
     * The recorder must use only that batcher's geometry/text ingress and frame pins;
     * it must not flush, use the normal facade, retain the batcher, or issue GPU draws.
     * Capture-dependent, additive, item, custom shader and world routes are rejected.
     *
     * @param spec operation on the complete group
     * @param destinations execution-time destination resolver
     * @param recorder synchronous detached CPU recording
     * @return an ordered composition submission
     */
    public static UiCompositeSubmission direct(UiCompositeSpec spec, DestinationResolver destinations,
                                               Consumer<OrderedUiBatcher> recorder) {
        Objects.requireNonNull(recorder, "recorder");
        return new UiCompositeSubmission(spec, destinations,
                source -> CombatantRenderSystem.ui().drawIsolatedDirect(source, recorder));
    }

    /**
     * Ordered coverage-only output from the same admitted direct recorder as an isolated group.
     * Zero paint alpha elides the entire operation before the renderer splits the batch.
     *
     * @param spec blend and opacity of the filtered mask
     * @param destinations execution-time destination resolver
     * @param recorder synchronous detached CPU recording
     * @param filter logical radius and spread
     * @param argb straight display-space paint color and alpha
     * @return an ordered coverage-only submission
     */
    public static UiCompositeSubmission coverage(UiCompositeSpec spec, DestinationResolver destinations,
                                                 Consumer<OrderedUiBatcher> recorder, UiCoverageFilter filter,
                                                 int argb) {
        Objects.requireNonNull(recorder, "recorder");
        return new UiCompositeSubmission(spec, destinations,
                source -> CombatantRenderSystem.ui().drawIsolatedDirect(source, recorder), new Coverage(filter, argb), List.of(), null, false);
    }

    /** Ordered original group plus spatial paints, recorded once. Outer shadows are back-to-front;
     * inner shadows preserve source coverage.
     * Light energy accumulates independently and resolves after the group blend. Group opacity
     * scales coverage and energy once; outer light requires opaque or paired destinations.
     */
    public static UiCompositeSubmission spatial(UiCompositeSpec spec, DestinationResolver destinations,
                                                Consumer<OrderedUiBatcher> recorder, List<UiSpatialEffect> layers) {
        Objects.requireNonNull(recorder, "recorder");
        return new UiCompositeSubmission(spec, destinations,
                source -> CombatantRenderSystem.ui().drawIsolatedDirect(source, recorder), null, layers, null, false);
    }

    /** Optional bloom is evaluated from the same isolated source and independent glow energy. */
    public static UiCompositeSubmission spatial(UiCompositeSpec spec, DestinationResolver destinations,
                                                Consumer<OrderedUiBatcher> recorder, List<UiSpatialEffect> layers,
                                                UiBloom bloom) {
        Objects.requireNonNull(recorder, "recorder");
        return new UiCompositeSubmission(spec, destinations,
                source -> CombatantRenderSystem.ui().drawIsolatedDirect(source, recorder), null, layers, bloom, false);
    }

    /** Ordered nested source writer with an explicitly requested independent light plane.
     * Children compose synchronously into the supplied pair; no GPU handles are retained here.
     */
    public static UiCompositeSubmission transported(UiCompositeSpec spec, DestinationResolver destinations,
                                                     Consumer<UiSurfaceCompositor.Destination> producer,
                                                     List<UiSpatialEffect> layers, @Nullable UiBloom bloom) {
        return new UiCompositeSubmission(spec, destinations, producer, null, layers, bloom, true);
    }

    /** Resolves live targets and their storage encodings within the executing frame. */
    @FunctionalInterface
    public interface DestinationResolver {
        Destinations resolve(RenderFrameContext context, CombatantRhi rhi);
    }

    /** Borrowed destinations used only for the duration of this pass. */
    public record Destinations(UiSurfaceCompositor.Destination primary,
                               @Nullable UiSurfaceCompositor.Destination replay) {
        public Destinations {
            Objects.requireNonNull(primary, "primary");
        }
    }

    /**
     * Enqueues one non-coalescible callback pass in the existing UI compiler.
     * Source and destination scratch are acquired on demand by the compositor,
     * not eagerly during planning. An identity group creates no pass.
     */
    void enqueue(UiPassCompiler compiler) {
        if (!spec.identity()) compiler.enqueue(PASS_LABEL, 1, this);
    }

    /** Resolves the destinations and lowers the whole group at its painter-order boundary. */
    @Override public void execute(RenderFrameContext context, CombatantRhi rhi) {
        if (spec.identity()) return;
        var targets = Objects.requireNonNull(destinations.resolve(context, rhi), "resolved destinations");
        if (transportSource) UiSurfaceCompositor.compositeTransportScope(
                targets.primary(), targets.replay(), spec, producer, spatial, bloom);
        else if (!spatial.isEmpty() || bloom != null) UiSurfaceCompositor.compositeSpatialScope(
                targets.primary(), targets.replay(), spec, producer, spatial, bloom);
        else if (coverage == null) UiSurfaceCompositor.compositeScope(targets.primary(), targets.replay(), spec, producer);
        else UiSurfaceCompositor.compositeCoverageScope(targets.primary(), targets.replay(), spec, producer,
                coverage.filter(), coverage.argb());
    }
}
