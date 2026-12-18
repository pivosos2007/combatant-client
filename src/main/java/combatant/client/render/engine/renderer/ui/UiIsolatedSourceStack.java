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

    /** A paired source must be used with its exact energy plane. */
    void requireDestinationPair(UiSurfaceCompositor.Destination destination) {
        for (Lease lease : active) {
            if (RhiColorReplay.sharesTexture(destination.view(), lease.view)) {
                if (lease.emission != destination.emission()
                        || destination.encoding() != combatant.client.render.engine.ui.effect.UiCompositeSpec.AlphaEncoding.PREMULTIPLIED)
                    throw new IllegalArgumentException("Isolated destination lost its color/energy contract");
                return;
            }
            if (RhiColorReplay.sharesTexture(destination.emission(), lease.emission))
                throw new IllegalArgumentException("Destination energy belongs to another isolated source");
        }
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
        private boolean emissionWritten;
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
            primaryEmission = primary.emission();
            replayEmission = replay == null ? null : replay.emission();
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

        @Override public void close() {
            if (closed) return;
            requireTop();
            active.pop();
            view = null;
            primary = null;
            replay = null;
            emission = primaryEmission = replayEmission = null;
            closed = true;
        }
    }
}
