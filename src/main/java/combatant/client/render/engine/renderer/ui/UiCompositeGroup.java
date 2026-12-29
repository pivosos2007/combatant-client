/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import combatant.client.render.helpers.ClipFunction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Detached native lowering input for an isolated group with ordered direct runs and child groups.
 * The retained owner supplies already resolved logical parameters and immutable local clip snapshots.
 * This value neither retains a live retained node nor owns GPU attachments. Recorders are trusted
 * native code and must capture detached CPU inputs, not live layout, borrowed views or mesh handles.
 * Publication and generation validation remain the retained owner's responsibility.
 *
 * <p>Child light demand is propagated at construction, before any target acquisition. The existing
 * compositor allocates the parent's independent energy plane only when a child can emit light.
 * Adjacent direct entries are coalesced without reordering; a nonidentity child is a painter-order
 * boundary. Once a child has written light, later direct runs use an isolated source-over child so
 * their coverage attenuates the previously accumulated energy. There is no independent scheduler.</p>
 */
public final class UiCompositeGroup {
    /** A source-independent direct recording or an explicitly isolated child boundary. */
    public sealed interface Entry permits Direct, Child {}

    /**
     * A native source-independent CPU recording. It is invoked synchronously on the render thread
     * with the borrowed isolated batcher. It must restore any local scope changes before returning.
     * The callback must obey the detached ingress restrictions
     * of {@link UiCompositeSubmission#direct}; it may be coalesced with adjacent direct recorders.
     * @param recorder ordered geometry/text recording, without flush or root facade calls
     */
    public record Direct(Consumer<OrderedUiBatcher> recorder) implements Entry {
        public Direct { Objects.requireNonNull(recorder, "recorder"); }
    }

    /**
     * A complete isolated child and its local output clip. The snapshots are relative to the
     * containing isolated group, in the same execution viewport, and must exclude the enclosing
     * group's final clip. The child applies them once after filtering; they do not crop its input.
     * A child with an empty logical clip must be culled by the preparing owner.
     * @param group detached child lowering input
     * @param clip local analytic clip snapshot, or {@link UiClipSnapshot#NONE}
     * @param scissor optional positive framebuffer rectangle, in the native scissor convention
     */
    public record Child(UiCompositeGroup group, UiClipSnapshot clip,
                        @Nullable GlobalScissorState.Snapshot scissor) implements Entry {
        public Child {
            Objects.requireNonNull(group, "group");
            Objects.requireNonNull(clip, "clip");
            if (scissor != null && (scissor.x() < 0 || scissor.y() < 0
                    || scissor.width() <= 0 || scissor.height() <= 0))
                throw new IllegalArgumentException("Invalid isolated child scissor");
        }

        public Child(UiCompositeGroup group) { this(group, UiClipSnapshot.NONE, null); }

        /** Installs only the child-local boundary and restores the containing source on exit. */
        private void renderInto(UiSurfaceCompositor.Destination destination) {
            applyLocalScope(() -> group.renderInto(destination));
        }

        /** Detached scope hook used by the renderer and composition contract tests. */
        void applyLocalScope(Runnable action) {
            Objects.requireNonNull(action, "action");
            UiSpatialClip.unclipped(() -> {
                if (scissor != null) GlobalScissorState.push(scissor.x(), scissor.y(),
                        scissor.width(), scissor.height());
                ClipFunction.withCapturedSnapshot(clip, action);
            });
        }
    }

    private final UiCompositeSpec spec;
    private final List<Entry> entries;
    private final List<UiSpatialEffect> spatial;
    private final @Nullable UiBloom bloom;
    private final @Nullable UiContentBlur contentBlur;
    /** Whether incoming child energy needs its own source attachment. */
    private final boolean transportSource;
    /** Whether this group may produce independent light, including inherited child light. */
    private final boolean emits;

    /**
     * Normalizes an immutable native group without invoking any recorder or GPU resolver.
     * Identity children are omitted and adjacent direct recordings are folded into one run.
     * Empty groups are identity operations even if local spatial filters were requested.
     * @param spec final group blend and opacity, applied once to completed content
     * @param entries direct recordings and isolated child boundaries in painter order
     * @param spatial local shadow/glow layers, in authoring order, in render logical units
     * @param bloom optional local bloom in render logical units
     * @param contentBlur optional final color/energy blur, with fields already resolved to the shared viewport
     * @throws IllegalArgumentException if destination-only inversion would operate on a paired surface
     *         or the group would emit light through an inversion operation
     */
    public UiCompositeGroup(UiCompositeSpec spec, List<? extends Entry> entries,
                            List<UiSpatialEffect> spatial, @Nullable UiBloom bloom,
                            @Nullable UiContentBlur contentBlur) {
        Objects.requireNonNull(spec, "spec");
        List<Entry> input = List.copyOf(entries);
        this.spatial = UiSurfaceCompositor.activeSpatialLayers(spatial);
        this.bloom = bloom != null && bloom.active() ? bloom : null;
        this.contentBlur = contentBlur != null && contentBlur.active() ? contentBlur : null;
        this.entries = spec.identity() ? List.of() : normalize(input);
        this.spec = this.entries.isEmpty() ? new UiCompositeSpec(spec.operation(), 0f) : spec;
        boolean needsTransport = false;
        boolean spatialGlow = false;
        if (!this.spec.identity()) {
            for (Entry entry : this.entries) {
                if (entry instanceof Child child && child.group.emits()) {
                    needsTransport = true;
                    break;
                }
            }
            for (int index = 0; index < this.spatial.size(); index++) {
                if (this.spatial.get(index).kind() == UiSpatialEffect.Kind.GLOW) {
                    spatialGlow = true;
                    break;
                }
            }
        }
        transportSource = needsTransport;
        emits = !this.spec.identity() && (transportSource || this.bloom != null || spatialGlow);
        if (emits && this.spec.operation() instanceof UiCompositeSpec.DestinationInvert)
            throw new IllegalArgumentException("Destination inversion cannot emit or transport light");
        if (transportSource) for (Entry entry : this.entries) {
            // Pair admission is a property of the whole destination, including children before
            // the first light write. Refuse an incompatible sibling before any producer executes.
            if (entry instanceof Child child
                    && child.group.spec.operation() instanceof UiCompositeSpec.DestinationInvert)
                throw new IllegalArgumentException("Destination inversion is undefined on paired child destinations");
        }
    }

    public UiCompositeSpec spec() { return spec; }
    /** @return immutable normalized entries; adjacent direct recorders form a single run */
    public List<Entry> entries() { return entries; }
    public List<UiSpatialEffect> spatial() { return spatial; }
    public @Nullable UiBloom bloom() { return bloom; }
    public @Nullable UiContentBlur contentBlur() { return contentBlur; }
    /** @return whether the source must allocate a plane for incoming child light */
    public boolean transportSource() { return transportSource; }
    /** @return whether the completed group may carry independent energy to its parent */
    public boolean emits() { return emits; }

    /** Folds only contiguous direct records; a child boundary is never crossed. */
    private static List<Entry> normalize(List<Entry> input) {
        var result = new ArrayList<Entry>(input.size());
        var run = new ArrayList<Direct>();
        for (Entry entry : input) {
            if (entry instanceof Direct direct) run.add(direct);
            else if (entry instanceof Child child && !child.group.spec.identity() && !emptyClip(child.clip())) {
                finishRun(result, run);
                result.add(child);
            }
        }
        finishRun(result, run);
        return List.copyOf(result);
    }

    private static boolean emptyClip(UiClipSnapshot clip) {
        if (!clip.active()) return false;
        var bounds = clip.logicalBounds();
        return !(bounds.width() > 0f && bounds.height() > 0f);
    }

    private static void finishRun(List<Entry> result, ArrayList<Direct> run) {
        if (run.isEmpty()) return;
        if (run.size() == 1) result.add(run.getFirst());
        else {
            var recorders = List.copyOf(run);
            result.add(new Direct(batcher -> {
                for (Direct direct : recorders) direct.recorder.accept(batcher);
            }));
        }
        run.clear();
    }

    /** Writes the normalized sequence into the currently executing isolated source lease. */
    void renderContents(UiSurfaceCompositor.Destination source) {
        for (Entry entry : entries) {
            switch (entry) {
                case Direct direct -> UiSpatialClip.unclipped(
                        () -> UiSurfaceCompositor.appendIsolatedDirect(source, direct.recorder()));
                case Child child -> child.renderInto(source);
            }
        }
    }

    /** Executes a child synchronously through the same lowering used by the root submission. */
    private void renderInto(UiSurfaceCompositor.Destination destination) {
        if (spec.identity()) return;
        UiCompositeSubmission.compositeResolved(new UiCompositeSubmission.Destinations(destination, null),
                spec, this::renderContents, null, spatial, bloom, transportSource, contentBlur);
    }
}
