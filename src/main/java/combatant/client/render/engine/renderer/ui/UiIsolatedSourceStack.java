/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.ui.effect.UiCompositeSpec.AlphaEncoding;

import java.util.ArrayDeque;
import java.util.Objects;

/** Render-thread logical leases; physical storage and fences remain owned by the RHI pool. */
final class UiIsolatedSourceStack {
    private final ArrayDeque<Lease> active = new ArrayDeque<>();

    Lease enter() {
        var lease = new Lease(active.size());
        active.push(lease);
        return lease;
    }

    /** Only the top bound view may receive a direct source recording. */
    boolean isCurrent(GpuTextureView view) {
        Lease top = active.peek();
        return view != null && top != null && top.view == view && RhiColorReplay.isLive(view);
    }

    boolean isCurrentEmission(GpuTextureView view) {
        Lease top = active.peek();
        return view != null && top != null && RhiColorReplay.sharesTexture(view, top.emission);
    }

    /**
     * A destination may be either the current top producer source pair or, while the top
     * lease is finalizing its output, that lease's own primary/replay pair. Any other live
     * lease storage, including an ancestor source pair or an outer destination pair, is
     * occupied and cannot be retargeted by a nested composition.
     */
    void requireDestinationPair(UiSurfaceCompositor.Destination destination) {
        Lease top = active.peek();
        if (top == null) return;
        boolean matched = false;
        for (Lease lease : active) {
            boolean primaryMatch = shares(destination.view(), lease.primary);
            boolean replayMatch = shares(destination.view(), lease.replay);
            boolean sourceMatch = shares(destination.view(), lease.view);
            if (primaryMatch) {
                if (lease != top || !lease.outputPhase || !lease.matchesDestination(
                        destination, lease.primaryEncoding, lease.primaryEmission))
                    throw new IllegalArgumentException("Destination is reserved by an active isolated composition");
                matched = true;
            } else if (replayMatch) {
                if (lease != top || !lease.outputPhase || !lease.matchesDestination(
                        destination, lease.replayEncoding, lease.replayEmission))
                    throw new IllegalArgumentException("Replay destination is reserved by an active isolated composition");
                matched = true;
            } else if (shares(destination.emission(), lease.primaryEmission)
                    || shares(destination.emission(), lease.replayEmission)) {
                throw new IllegalArgumentException("Destination energy belongs to another isolated source");
            }
            if (sourceMatch) {
                if (lease != top)
                    throw new IllegalArgumentException("Nested composition cannot reuse an ancestor isolated source pair");
                if (!lease.matchesSource(destination))
                    throw new IllegalArgumentException("Isolated destination lost its color/energy contract");
                matched = true;
            } else if (shares(destination.emission(), lease.emission)) {
                throw new IllegalArgumentException("Destination energy belongs to another isolated source");
            }
        }
        if (!matched && (shares(destination.view(), top.view)
                || shares(destination.emission(), top.emission)))
            throw new IllegalArgumentException("Isolated destination lost its color/energy contract");
    }

    private static boolean shares(GpuTextureView first, GpuTextureView second) {
        return RhiColorReplay.sharesTexture(first, second);
    }

    /** Aborts render-thread logical leases at a frame, reload or backend boundary. */
    void reset() {
        for (Lease lease : active) lease.invalidate();
        active.clear();
    }

    boolean hasWrittenEmission(GpuTextureView color) {
        for (Lease lease : active) {
            if (RhiColorReplay.sharesTexture(color, lease.view)) return lease.emissionWritten;
        }
        return false;
    }

    void noteEmissionWrite(GpuTextureView destination) {
        for (Lease lease : active) {
            if (RhiColorReplay.sharesTexture(destination, lease.emission)) lease.emissionWritten = true;
        }
    }

    boolean directWritable(UiSurfaceCompositor.Destination destination) {
        Lease top = active.peek();
        return isCurrent(destination.view()) && top.emission == destination.emission() && !top.emissionWritten;
    }

    /** All live source/destination storage is protected against source-independent sampling. */
    boolean protects(GpuTextureView sample) {
        if (sample == null) return false;
        for (Lease lease : active) {
            if (RhiColorReplay.sharesTexture(sample, lease.view)
                    || RhiColorReplay.sharesTexture(sample, lease.primary)
                    || RhiColorReplay.sharesTexture(sample, lease.replay)
                    || RhiColorReplay.sharesTexture(sample, lease.emission)
                    || RhiColorReplay.sharesTexture(sample, lease.primaryEmission)
                    || RhiColorReplay.sharesTexture(sample, lease.replayEmission)) return true;
        }
        return false;
    }

    final class Lease implements AutoCloseable {
        private final int depth;
        private GpuTextureView view;
        private GpuTextureView primary;
        private GpuTextureView replay;
        private GpuTextureView emission, primaryEmission, replayEmission;
        private AlphaEncoding primaryEncoding, replayEncoding;
        private boolean emissionWritten;
        private boolean outputPhase;
        private boolean closed;

        private Lease(int depth) { this.depth = depth; }

        TransientTargetDescriptor descriptor(int width, int height) {
            requireTop();
            var root = UiEffectTargets.Attachment.COMPOSITE_SOURCE.descriptor(width, height);
            if (depth == 0) return root;
            return TransientTargetDescriptor.frame(root.logicalName() + "-" + depth,
                    width, height, false, root.owner());
        }

        void bind(GpuTextureView source, GpuTextureView primary, GpuTextureView replay) {
            requireTop();
            Objects.requireNonNull(source, "source");
            if (view != null) throw new IllegalStateException("Isolated source already bound");
            if (protects(source) || RhiColorReplay.sharesTexture(source, primary)
                    || RhiColorReplay.sharesTexture(source, replay))
                throw new IllegalArgumentException("Isolated source aliases live composition storage");
            view = source;
            this.primary = primary;
            this.replay = replay;
        }

        TransientTargetDescriptor emissionDescriptor(int width, int height) {
            requireTop();
            return new TransientTargetDescriptor("ui-isolated-emission-" + depth, width, height, false,
                    com.mojang.renderpearl.api.GpuFormat.RGBA16_FLOAT, 1,
                    TransientTargetDescriptor.Lifetime.FRAME, "UiIsolatedSourceStack");
        }

        void protectDestinations(UiSurfaceCompositor.Destination primary,
                                 UiSurfaceCompositor.Destination replay) {
            requireTop();
            this.primary = primary.view();
            this.primaryEmission = primary.emission();
            this.primaryEncoding = primary.encoding();
            if (replay != null) {
                this.replay = replay.view();
                this.replayEmission = replay.emission();
                this.replayEncoding = replay.encoding();
            }
        }

        /** The producer has finished; only now may this lease write its own destination pair. */
        void enterOutput() {
            requireTop();
            if (view == null) throw new IllegalStateException("Isolated source is not bound");
            outputPhase = true;
        }

        private boolean matchesSource(UiSurfaceCompositor.Destination destination) {
            return destination.encoding() == AlphaEncoding.PREMULTIPLIED && emission == destination.emission();
        }

        private boolean matchesDestination(UiSurfaceCompositor.Destination destination,
                                          AlphaEncoding encoding, GpuTextureView energy) {
            return encoding == destination.encoding() && energy == destination.emission();
        }

        void bindEmission(GpuTextureView energy) {
            requireTop();
            if (view == null || emission != null || protects(energy))
                throw new IllegalArgumentException("Invalid or aliased isolated emission storage");
            UiSpatialLayers.requireEmissionLayout(view, energy);
            emission = energy;
        }

        GpuTextureView writtenEmission() {
            requireTop();
            return emissionWritten ? emission : null;
        }

        private void requireTop() {
            if (closed || active.peek() != this)
                throw new IllegalStateException("Isolated source lease is not the active scope");
        }

        private void invalidate() {
            view = null;
            primary = null;
            replay = null;
            emission = primaryEmission = replayEmission = null;
            primaryEncoding = replayEncoding = null;
            closed = true;
        }

        @Override public void close() {
            if (closed) return;
            requireTop();
            active.pop();
            view = null;
            primary = null;
            replay = null;
            emission = primaryEmission = replayEmission = null;
            primaryEncoding = replayEncoding = null;
            closed = true;
        }
    }
}
